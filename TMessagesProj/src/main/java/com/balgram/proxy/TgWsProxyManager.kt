package com.balgram.proxy

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.ProxyDisableCondition
import com.exteragram.messenger.isProxyDisabledOn
import org.json.JSONObject
import org.telegram.messenger.AccountInstance
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.ConnectionsManager
import org.telegram.utils.proxy.ProxySettings
import org.telegram.utils.proxy.WebProxyTransport
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object TgWsProxyManager {

    interface Listener {
        fun onTgWsProxyStatusChanged(status: TgWsProxyStatus)
    }

    private const val BINARY_NAME = "libtgwsproxy.so"
    private const val CONFIG_FILE_NAME = "tgwsproxy_config.json"
    private const val MAX_LOG_LINES = 200
    private const val MAX_RESTART_ATTEMPTS = 5
    private val BACKOFF_MS = longArrayOf(1000L, 2000L, 4000L, 8000L, 15000L)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-tgwsproxy").apply { isDaemon = true }
    }
    private val listeners = CopyOnWriteArraySet<Listener>()
    private val logLock = Any()
    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val initialized = AtomicBoolean(false)
    private val stateLock = Any()
    private val applyingInternally = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    @Volatile
    private var config: TgWsProxyConfig = TgWsProxyConfig()

    @Volatile
    private var status: TgWsProxyStatus = TgWsProxyStatus()

    @Volatile
    private var pausedByNetwork: Boolean = false

    @Volatile
    private var lastAppliedProfile: String = TgWsProxyConfig.PROFILE_WIFI

    @Volatile
    private var intentionalStop: Boolean = false

    @Volatile
    private var restartAttempt: Int = 0

    @Volatile
    private var process: Process? = null

    @Volatile
    private var stdinWriter: BufferedWriter? = null

    private var restartRunnable: Runnable? = null
    private var logNotifyScheduled: Boolean = false
    private val logNotifyRunnable = Runnable {
        logNotifyScheduled = false
        val current = status
        for (listener in listeners) {
            listener.onTgWsProxyStatusChanged(current)
        }
    }

    @JvmStatic
    fun init() {
        val ctx = ApplicationLoader.applicationContext ?: return
        if (!initialized.compareAndSet(false, true)) {
            return
        }
        config = TgWsProxyConfig.load(ctx)
        if (!isSupported(ctx)) {
            updateStatus(status.copy(state = TgWsProxyStatus.State.UNAVAILABLE))
            return
        }
        if (config.enabled) {
            refreshDomainsIfStale()
            if (shouldPauseForNetwork(ctx)) {
                pausedByNetwork = true
                updateStatus(status.copy(state = TgWsProxyStatus.State.PAUSED, networkProfile = detectNetworkProfile(ctx)))
            } else {
                startAsync(resetBackoff = true)
            }
        }
    }

    @JvmStatic
    fun isSupported(): Boolean {
        val ctx = ApplicationLoader.applicationContext ?: return false
        return isSupported(ctx)
    }

    private fun isSupported(context: Context): Boolean = getBinaryFile(context).exists()

    private fun getBinaryFile(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)

    @JvmStatic
    fun isEnabled(): Boolean = getConfig().enabled

    @JvmStatic
    fun isActive(): Boolean = status.isActive()

    @JvmStatic
    fun getConfig(): TgWsProxyConfig {
        val ctx = ApplicationLoader.applicationContext
        if (!initialized.get() && ctx != null) {
            config = TgWsProxyConfig.load(ctx)
        }
        return config
    }

    @JvmStatic
    fun getStatus(): TgWsProxyStatus = status

    @JvmStatic
    fun getRecentLogs(): List<String> = synchronized(logLock) {
        ArrayList(logBuffer)
    }

    @JvmStatic
    fun getRecentLogsText(maxLines: Int = 50): String = synchronized(logLock) {
        val list = ArrayList(logBuffer)
        val from = (list.size - maxLines).coerceAtLeast(0)
        list.subList(from, list.size).joinToString("\n")
    }

    @JvmStatic
    fun clearLogs() = synchronized(logLock) {
        logBuffer.clear()
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun setEnabled(enabled: Boolean) {
        val ctx = ApplicationLoader.applicationContext ?: return
        if (enabled && !isSupported(ctx)) {
            updateStatus(status.copy(state = TgWsProxyStatus.State.UNAVAILABLE, lastError = "libtgwsproxy.so missing"))
            return
        }
        val updated = getConfig().copy(enabled = enabled)
        config = updated
        TgWsProxyConfig.save(ctx, updated)
        cancelPendingRestart()

        if (enabled) {
            refreshDomainsIfStale()
            pausedByNetwork = shouldPauseForNetwork(ctx)
            if (pausedByNetwork) {
                updateStatus(
                    TgWsProxyStatus(
                        state = TgWsProxyStatus.State.PAUSED,
                        networkProfile = detectNetworkProfile(ctx),
                    )
                )
                notifyProxyChanged()
            } else {
                startAsync(resetBackoff = true)
            }
        } else {
            pausedByNetwork = false
            stopAsync(restoreUserProxy = true)
        }
    }

    @JvmStatic
    fun updateConfig(transform: (TgWsProxyConfig) -> TgWsProxyConfig) {
        val ctx = ApplicationLoader.applicationContext ?: return
        val updated = transform(getConfig())
        config = updated
        TgWsProxyConfig.save(ctx, updated)
        if (updated.enabled && !pausedByNetwork) {
            worker.execute {
                stopProcessBlocking()
                startProcessBlocking(resetBackoff = true)
            }
        }
    }

    @JvmStatic
    fun reconnect() {
        val ctx = ApplicationLoader.applicationContext ?: return
        val cfg = getConfig()
        if (!cfg.enabled) {
            return
        }
        if (!isSupported(ctx)) {
            updateStatus(status.copy(state = TgWsProxyStatus.State.UNAVAILABLE))
            return
        }
        if (shouldPauseForNetwork(ctx)) {
            pausedByNetwork = true
            stopAsync(restoreUserProxy = false)
            updateStatus(status.copy(state = TgWsProxyStatus.State.PAUSED, networkProfile = detectNetworkProfile(ctx)))
            return
        }
        pausedByNetwork = false
        cancelPendingRestart()
        appendLog("Reconnect requested")
        worker.execute {
            val activeProcess = process
            if (activeProcess != null && isAlive(activeProcess) && status.state == TgWsProxyStatus.State.RUNNING) {
                val sent = sendCommand("RECONNECT")
                if (sent) {
                    val profile = detectNetworkProfile(ctx)
                    if (profile != lastAppliedProfile) {
                        lastAppliedProfile = profile
                        sendCommand("PROFILE $profile")
                    }
                    mainHandler.post {
                        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                            ConnectionsManager.getInstance(a).checkConnection()
                        }
                    }
                    return@execute
                }
            }
            stopProcessBlocking()
            startProcessBlocking(resetBackoff = true)
        }
    }

    @JvmStatic
    fun applyIfActive(currentAccount: Int): Boolean {
        val ctx = ApplicationLoader.applicationContext ?: return false
        if (!initialized.get()) {
            config = TgWsProxyConfig.load(ctx)
        }
        if (!config.enabled || !isSupported(ctx) || shouldPauseForNetwork(ctx)) {
            return false
        }
        val st = status
        if (st.state == TgWsProxyStatus.State.RUNNING && st.boundPort > 0) {
            ConnectionsManager.native_setProxySettings(
                currentAccount,
                st.boundIp.ifEmpty { config.clientConnectIp() },
                st.boundPort,
                "",
                "",
                config.secret,
            )
            return true
        }
        if (st.state == TgWsProxyStatus.State.STOPPED || st.state == TgWsProxyStatus.State.ERROR) {
            startAsync(resetBackoff = true)
        }
        return true
    }

    @JvmStatic
    fun onProxySettingsChanged(enabled: Boolean, settings: ProxySettings?): Boolean {
        if (applyingInternally.get() == true) {
            return false
        }
        val cfg = config
        if (!cfg.enabled) {
            return false
        }
        if (enabled && settings != null && isManagedEndpoint(settings, cfg)) {
            return false
        }
        // User explicitly switched to an external proxy or disabled proxy.
        val ctx = ApplicationLoader.applicationContext
        if (ctx != null) {
            val disabled = cfg.copy(enabled = false)
            config = disabled
            TgWsProxyConfig.save(ctx, disabled)
        } else {
            config = cfg.copy(enabled = false)
        }
        pausedByNetwork = false
        cancelPendingRestart()
        appendLog(if (enabled) "Disabled: external proxy selected" else "Disabled: proxy turned off")
        stopAsync(restoreUserProxy = false)
        return false
    }

    @JvmStatic
    fun onNetworkStateChanged(): Boolean {
        val ctx = ApplicationLoader.applicationContext ?: return false
        if (!initialized.get()) {
            config = TgWsProxyConfig.load(ctx)
        }
        if (!config.enabled) {
            return false
        }
        if (!isSupported(ctx)) {
            return false
        }
        val pause = shouldPauseForNetwork(ctx)
        val profile = detectNetworkProfile(ctx)
        if (pause) {
            if (!pausedByNetwork) {
                pausedByNetwork = true
                cancelPendingRestart()
                appendLog("Paused by network condition")
                worker.execute {
                    stopProcessBlocking()
                    updateStatus(
                        status.copy(
                            state = TgWsProxyStatus.State.PAUSED,
                            boundPort = 0,
                            activeConnections = 0L,
                            networkProfile = profile,
                        )
                    )
                    applyDirectProxy()
                }
            }
            return true
        }

        if (pausedByNetwork) {
            pausedByNetwork = false
            appendLog("Resumed after network condition cleared (profile=$profile)")
            startAsync(resetBackoff = true)
            return true
        }

        if (profile != lastAppliedProfile) {
            lastAppliedProfile = profile
            worker.execute {
                val activeProcess = process
                if (activeProcess != null && isAlive(activeProcess)) {
                    sendCommand("PROFILE $profile")
                }
            }
        }
        return true
    }

    @JvmStatic
    fun setRouteMode(mode: String) {
        val norm = TgWsProxyConfig.normalizeRouteMode(mode)
        if (getConfig().routeMode == norm) return
        appendLog("Route mode -> $norm")
        updateConfig { it.copy(routeMode = norm) }
    }

    @JvmStatic
    fun setCustomCloudflareEndpoint(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            appendLog("Custom CF cleared (using Flowseal list)")
            updateConfig { it.copy(cfDomains = emptyList(), cfWorkerUrl = "") }
            return
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        val isWorker = lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("ws://") ||
            lower.startsWith("wss://") ||
            lower.contains("workers.dev") ||
            lower.contains('/')
        if (isWorker) {
            appendLog("Custom CF worker set")
            updateConfig { it.copy(cfDomains = emptyList(), cfWorkerUrl = trimmed) }
        } else {
            val domains = trimmed.split(',', ';', ' ', '\n')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct()
            appendLog("Custom CF domains set (${domains.size})")
            updateConfig { it.copy(cfDomains = domains, cfWorkerUrl = "") }
        }
    }

    @JvmStatic
    fun refreshDomains(onDone: ((Boolean, Int) -> Unit)? = null) {
        TgWsProxyDomainUpdater.refreshNowAsync(::appendLog) { list ->
            val ctx = ApplicationLoader.applicationContext
            if (list != null && ctx != null) {
                val updated = getConfig().copy(
                    cfAutoDomains = list,
                    cfAutoDomainsUpdatedAtMs = System.currentTimeMillis(),
                )
                config = updated
                TgWsProxyConfig.save(ctx, updated)
                if (updated.enabled && !pausedByNetwork) {
                    worker.execute {
                        stopProcessBlocking()
                        startProcessBlocking(resetBackoff = true)
                    }
                }
                mainHandler.post { onDone?.invoke(true, list.size) }
            } else {
                mainHandler.post { onDone?.invoke(false, getConfig().cfAutoDomains.size) }
            }
        }
    }

    @JvmStatic
    fun getRouteModeLabel(mode: String = getConfig().routeMode): String = when (TgWsProxyConfig.normalizeRouteMode(mode)) {
        TgWsProxyConfig.MODE_CLOUDFLARE -> BalgramStrings.get(R.string.TgWsProxyRouteCloudflare)
        TgWsProxyConfig.MODE_DIRECT_WSS -> BalgramStrings.get(R.string.TgWsProxyRouteDirect)
        else -> BalgramStrings.get(R.string.TgWsProxyRouteAuto)
    }

    private fun refreshDomainsIfStale() {
        TgWsProxyDomainUpdater.refreshIfStaleAsync(::appendLog) { list ->
            val ctx = ApplicationLoader.applicationContext ?: return@refreshIfStaleAsync
            val updated = getConfig().copy(
                cfAutoDomains = list,
                cfAutoDomainsUpdatedAtMs = System.currentTimeMillis(),
            )
            config = updated
            TgWsProxyConfig.save(ctx, updated)
            if (updated.enabled && !pausedByNetwork && updated.cfDomains.isEmpty()) {
                worker.execute {
                    stopProcessBlocking()
                    startProcessBlocking(resetBackoff = true)
                }
            }
        }
    }

    @JvmStatic
    fun checkLoopbackConnection(onDone: (Boolean, Long, String) -> Unit) {
        val st = status
        val cfg = getConfig()
        val host = st.boundIp.ifEmpty { cfg.clientConnectIp() }
        val port = if (st.boundPort > 0) st.boundPort else cfg.port
        val endpoint = "$host:$port"
        worker.execute {
            val t0 = System.currentTimeMillis()
            val ok = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 1500)
                    true
                }
            } catch (t: Throwable) {
                appendLog("Probe failed $endpoint: ${t.message}")
                false
            }
            val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            if (ok) {
                appendLog("Probe OK $endpoint (${elapsed}ms)")
            }
            mainHandler.post { onDone(ok, elapsed, endpoint) }
        }
    }

    @JvmStatic
    fun getShortStatus(): String {
        val st = status
        return when (st.state) {
            TgWsProxyStatus.State.RUNNING -> {
                if (st.boundPort > 0) "${BalgramStrings.get(R.string.TgWsProxyStateRunning)} :${st.boundPort}"
                else BalgramStrings.get(R.string.TgWsProxyStateRunning)
            }
            TgWsProxyStatus.State.STARTING -> BalgramStrings.get(R.string.TgWsProxyStateStarting)
            TgWsProxyStatus.State.PAUSED -> BalgramStrings.get(R.string.TgWsProxyStatePaused)
            TgWsProxyStatus.State.ERROR -> BalgramStrings.get(R.string.TgWsProxyStateError)
            TgWsProxyStatus.State.UNAVAILABLE -> BalgramStrings.get(R.string.TgWsProxyStateUnavailable)
            TgWsProxyStatus.State.STOPPED -> BalgramStrings.get(R.string.TgWsProxyStateStopped)
        }
    }

    private fun startAsync(resetBackoff: Boolean) {
        worker.execute { startProcessBlocking(resetBackoff) }
    }

    private fun stopAsync(restoreUserProxy: Boolean) {
        worker.execute {
            stopProcessBlocking()
            updateStatus(
                TgWsProxyStatus(
                    state = TgWsProxyStatus.State.STOPPED,
                    networkProfile = status.networkProfile,
                )
            )
            if (restoreUserProxy) {
                restoreMainConfigProxy()
            } else {
                notifyProxyChanged()
            }
        }
    }

    private fun startProcessBlocking(resetBackoff: Boolean) {
        val ctx = ApplicationLoader.applicationContext ?: return
        val cfg = config
        if (!cfg.enabled || pausedByNetwork) {
            return
        }
        val bin = getBinaryFile(ctx)
        if (!bin.exists()) {
            updateStatus(status.copy(state = TgWsProxyStatus.State.UNAVAILABLE, lastError = "Missing ${bin.name}"))
            return
        }
        if (resetBackoff) {
            restartAttempt = 0
        }
        synchronized(stateLock) {
            val existing = process
            if (existing != null && isAlive(existing)) {
                return
            }
            intentionalStop = false
        }

        val profile = detectNetworkProfile(ctx)
        lastAppliedProfile = profile
        updateStatus(
            status.copy(
                state = TgWsProxyStatus.State.STARTING,
                networkProfile = profile,
                lastError = "",
                restartAttempt = restartAttempt,
            )
        )
        notifyProxyChanged()

        val configFile = File(ctx.noBackupFilesDir, CONFIG_FILE_NAME)
        try {
            configFile.parentFile?.mkdirs()
            configFile.writeText(cfg.toDaemonJson(profile), StandardCharsets.UTF_8)
        } catch (t: Throwable) {
            handleStartFailure("config write failed: ${t.message}")
            return
        }

        val started: Process
        try {
            val secretHint = "${cfg.secret.take(2)}..(${cfg.secret.length})"
            appendLog(
                "Launch bin=${bin.absolutePath} exists=${bin.exists()} exec=${bin.canExecute()} " +
                    "size=${bin.length()} target=${cfg.listenIp}:${cfg.port} secret=$secretHint profile=$profile pool=${cfg.wsPoolSize}"
            )
            val pb = ProcessBuilder(bin.absolutePath, "-config", configFile.absolutePath)
            pb.directory(ctx.noBackupFilesDir)
            pb.environment()["TMPDIR"] = ctx.cacheDir.absolutePath
            pb.environment()["HOME"] = ctx.noBackupFilesDir.absolutePath
            pb.redirectErrorStream(false)
            started = pb.start()
        } catch (t: Throwable) {
            handleStartFailure("spawn failed: ${t.message}")
            return
        }

        synchronized(stateLock) {
            process = started
            stdinWriter = BufferedWriter(OutputStreamWriter(started.outputStream, StandardCharsets.UTF_8))
        }
        appendLog("Daemon process spawned")

        Thread({ readStdout(started, cfg) }, "balgram-tgwsproxy-out").apply {
            isDaemon = true
            start()
        }
        Thread({ readStderr(started) }, "balgram-tgwsproxy-err").apply {
            isDaemon = true
            start()
        }
        Thread({ watchExit(started) }, "balgram-tgwsproxy-wait").apply {
            isDaemon = true
            start()
        }
    }

    private fun readStdout(proc: Process, cfg: TgWsProxyConfig) {
        try {
            BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    handleStdoutLine(proc, cfg, line)
                }
            }
        } catch (t: Throwable) {
            if (!intentionalStop && process === proc) {
                appendLog("[out-err] ${t.message}")
            }
        }
    }

    private fun readStderr(proc: Process) {
        try {
            BufferedReader(InputStreamReader(proc.errorStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    appendLog("[err] $line")
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun handleStdoutLine(proc: Process, cfg: TgWsProxyConfig, rawLine: String) {
        val line = rawLine.trim()
        if (line.isEmpty() || process !== proc) {
            return
        }
        when {
            line.startsWith("LISTENING ") -> {
                val addr = line.removePrefix("LISTENING ").trim()
                val colon = addr.lastIndexOf(':')
                val port = if (colon > 0) addr.substring(colon + 1).toIntOrNull() ?: 0 else 0
                val connectIp = cfg.clientConnectIp()
                if (port <= 0) {
                    appendLog("Invalid LISTENING address: $addr")
                    return
                }
                val reachable = probeLoopbackPort(connectIp, port)
                if (!reachable) {
                    appendLog("Loopback probe failed on $connectIp:$port")
                }
                restartAttempt = 0
                updateStatus(
                    status.copy(
                        state = TgWsProxyStatus.State.RUNNING,
                        boundIp = connectIp,
                        boundPort = port,
                        startedAtMs = System.currentTimeMillis(),
                        lastError = "",
                        restartAttempt = 0,
                    )
                )
                appendLog("Listening on $addr (connect=$connectIp:$port)")
                applyNativeProxy(connectIp, port, cfg.secret)
            }

            line.startsWith("STATS ") -> {
                val json = line.removePrefix("STATS ").trim()
                try {
                    val obj = JSONObject(json)
                    updateStatus(
                        status.copy(
                            txBytes = obj.optLong("tx", status.txBytes),
                            rxBytes = obj.optLong("rx", status.rxBytes),
                            activeConnections = obj.optLong("active", status.activeConnections),
                            route = obj.optString("route", status.route),
                            networkProfile = obj.optString("profile", status.networkProfile),
                        )
                    )
                } catch (_: Throwable) {
                }
            }

            line.startsWith("ROUTE ") -> {
                val route = line.removePrefix("ROUTE ").trim()
                updateStatus(status.copy(route = route))
                appendLog("Route -> $route")
            }

            line.startsWith("PROFILE ") -> {
                val profile = line.removePrefix("PROFILE ").trim()
                updateStatus(status.copy(networkProfile = profile))
                appendLog("Profile -> $profile")
            }

            line.startsWith("ERROR ") -> {
                val msg = line.removePrefix("ERROR ").trim()
                appendLog("ERROR $msg")
                updateStatus(status.copy(lastError = msg))
            }

            line.startsWith("WARN ") -> {
                appendLog(line)
            }

            line.startsWith("CONN ") -> {
                appendLog(line)
            }

            else -> appendLog(line)
        }
    }

    private fun watchExit(proc: Process) {
        val exitCode = try {
            proc.waitFor()
        } catch (_: InterruptedException) {
            return
        }
        val wasCurrent: Boolean
        synchronized(stateLock) {
            wasCurrent = process === proc
            if (wasCurrent) {
                process = null
                try {
                    stdinWriter?.close()
                } catch (_: Throwable) {
                }
                stdinWriter = null
            }
        }
        if (!wasCurrent) {
            return
        }
        if (intentionalStop || !config.enabled || pausedByNetwork) {
            appendLog("Exited cleanly (code=$exitCode)")
            return
        }
        handleStartFailure("daemon exited with code $exitCode")
    }

    private fun handleStartFailure(reason: String) {
        appendLog("Failure: $reason")
        FileLog.e("TgWsProxy: $reason")
        if (!config.enabled || pausedByNetwork) {
            return
        }
        if (restartAttempt >= MAX_RESTART_ATTEMPTS) {
            updateStatus(
                status.copy(
                    state = TgWsProxyStatus.State.ERROR,
                    boundPort = 0,
                    activeConnections = 0L,
                    lastError = reason,
                    restartAttempt = restartAttempt,
                )
            )
            notifyProxyChanged()
            return
        }
        val delay = BACKOFF_MS[restartAttempt.coerceAtMost(BACKOFF_MS.lastIndex)]
        restartAttempt++
        updateStatus(
            status.copy(
                state = TgWsProxyStatus.State.STARTING,
                boundPort = 0,
                activeConnections = 0L,
                lastError = reason,
                restartAttempt = restartAttempt,
            )
        )
        notifyProxyChanged()
        scheduleRestart(delay)
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelPendingRestart()
        val runnable = Runnable {
            if (config.enabled && !pausedByNetwork) {
                startAsync(resetBackoff = false)
            }
        }
        synchronized(stateLock) {
            restartRunnable = runnable
        }
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingRestart() {
        val pending: Runnable?
        synchronized(stateLock) {
            pending = restartRunnable
            restartRunnable = null
        }
        if (pending != null) {
            mainHandler.removeCallbacks(pending)
        }
    }

    private fun stopProcessBlocking() {
        val proc: Process?
        val writer: BufferedWriter?
        synchronized(stateLock) {
            intentionalStop = true
            proc = process
            writer = stdinWriter
            process = null
            stdinWriter = null
        }
        if (writer != null) {
            try {
                writer.write("STOP\n")
                writer.flush()
            } catch (_: Throwable) {
            }
            try {
                writer.close()
            } catch (_: Throwable) {
            }
        }
        if (proc != null && isAlive(proc)) {
            proc.destroy()
            try {
                if (!proc.waitFor(1500L, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                    proc.waitFor(1000L, TimeUnit.MILLISECONDS)
                }
            } catch (_: InterruptedException) {
            }
        }
    }

    private fun sendCommand(cmd: String): Boolean {
        val writer = synchronized(stateLock) { stdinWriter } ?: return false
        return try {
            synchronized(writer) {
                writer.write(cmd)
                writer.write("\n")
                writer.flush()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isAlive(proc: Process): Boolean = try {
        proc.exitValue()
        false
    } catch (_: IllegalThreadStateException) {
        true
    }

    private fun probeLoopbackPort(host: String, port: Int): Boolean {
        val deadline = System.currentTimeMillis() + 1500L
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 250)
                    return true
                }
            } catch (_: Throwable) {
                try {
                    Thread.sleep(40L)
                } catch (_: InterruptedException) {
                    return false
                }
            }
        }
        return false
    }

    private fun applyNativeProxy(host: String, port: Int, secret: String) {
        mainHandler.post {
            applyingInternally.set(true)
            try {
                WebProxyTransport.stop()
                for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                    ConnectionsManager.native_setProxySettings(a, host, port, "", "", secret)
                    val accountInstance = AccountInstance.getInstance(a)
                    if (accountInstance.userConfig.isClientActivated) {
                        accountInstance.messagesController.checkPromoInfo(true)
                    }
                }
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)
            } finally {
                applyingInternally.set(false)
            }
        }
    }

    private fun applyDirectProxy() {
        mainHandler.post {
            applyingInternally.set(true)
            try {
                for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                    ConnectionsManager.native_setProxySettings(a, "", 1080, "", "", "")
                }
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)
            } finally {
                applyingInternally.set(false)
            }
        }
    }

    private fun restoreMainConfigProxy() {
        val ctx = ApplicationLoader.applicationContext ?: return
        mainHandler.post {
            applyingInternally.set(true)
            try {
                val prefs = ctx.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)
                val enabled = prefs.getBoolean("proxy_enabled", false)
                val settings = ProxySettings.fromSharedPreferences(prefs)
                if (enabled && settings.isValid) {
                    ConnectionsManager.setProxySettings(true, settings)
                } else {
                    ConnectionsManager.setProxySettings(false, null)
                }
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)
            } finally {
                applyingInternally.set(false)
            }
        }
    }

    private fun isManagedEndpoint(settings: ProxySettings, cfg: TgWsProxyConfig): Boolean {
        if (settings.type != ProxySettings.Type.MTPROTO) return false
        val st = status
        val expectedPort = if (st.boundPort > 0) st.boundPort else cfg.port
        return TextUtils.equals(settings.address, cfg.clientConnectIp()) &&
            settings.port == expectedPort &&
            TextUtils.equals(settings.secret, cfg.secret)
    }

    private fun shouldPauseForNetwork(context: Context): Boolean {
        return try {
            (isProxyDisabledOn(ProxyDisableCondition.VPN) && hasTransport(context, NetworkCapabilities.TRANSPORT_VPN)) ||
                (isProxyDisabledOn(ProxyDisableCondition.MOBILE_DATA) && hasTransport(context, NetworkCapabilities.TRANSPORT_CELLULAR)) ||
                (isProxyDisabledOn(ProxyDisableCondition.WIFI) && hasTransport(context, NetworkCapabilities.TRANSPORT_WIFI))
        } catch (_: Throwable) {
            false
        }
    }

    private fun detectNetworkProfile(context: Context): String {
        return if (hasTransport(context, NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !hasTransport(context, NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            TgWsProxyConfig.PROFILE_MOBILE
        } else {
            TgWsProxyConfig.PROFILE_WIFI
        }
    }

    private fun hasTransport(context: Context, transport: Int): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(transport)
        } catch (_: Throwable) {
            false
        }
    }

    private fun updateStatus(next: TgWsProxyStatus) {
        status = next
        mainHandler.post {
            for (listener in listeners) {
                listener.onTgWsProxyStatusChanged(next)
            }
        }
    }

    private fun notifyProxyChanged() {
        mainHandler.post {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)
        }
    }

    private fun appendLog(message: String) {
        val stamp = synchronized(logLock) {
            val line = "${timeFormat.format(Date())} $message"
            if (logBuffer.size >= MAX_LOG_LINES) {
                logBuffer.removeFirst()
            }
            logBuffer.addLast(line)
            line
        }
        FileLog.d("TgWsProxy: $stamp")
        scheduleLogNotify()
    }

    private fun scheduleLogNotify() {
        if (listeners.isEmpty()) return
        mainHandler.post {
            if (!logNotifyScheduled) {
                logNotifyScheduled = true
                mainHandler.postDelayed(logNotifyRunnable, 350L)
            }
        }
    }
}
