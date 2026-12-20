package com.balgram.proxy

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fetches and decodes Flowseal/tg-ws-proxy's public Cloudflare proxy domain list.
 * Cached in SharedPreferences via TgWsProxyConfig.
 */
object TgWsProxyDomainUpdater {

    const val CF_PROXY_DOMAINS_URL =
        "https://raw.githubusercontent.com/Flowseal/tg-ws-proxy/main/.github/cfproxy-domains.txt"

    private const val MIN_VALID_DOMAINS = 3
    private const val REFRESH_TTL_MS = 60L * 60L * 1000L

    private val fetching = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-tgws-domains").apply { isDaemon = true }
    }

    fun refreshIfStaleAsync(onLog: (String) -> Unit, onUpdated: (List<String>) -> Unit) {
        val last = TgWsProxyManager.getConfig().cfAutoDomainsUpdatedAtMs
        if (System.currentTimeMillis() - last < REFRESH_TTL_MS) {
            return
        }
        refreshNowAsync(onLog) { list ->
            if (list != null) onUpdated(list)
        }
    }

    fun refreshNowAsync(onLog: (String) -> Unit, onDone: (List<String>?) -> Unit) {
        if (!fetching.compareAndSet(false, true)) {
            return
        }
        executor.execute {
            var result: List<String>? = null
            try {
                val nonce = UUID.randomUUID().toString().take(8)
                val url = URL("$CF_PROXY_DOMAINS_URL?$nonce")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "tg-ws-proxy")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        onLog("Domain refresh HTTP $code")
                    } else {
                        val decoded = BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                            reader.lineSequence()
                                .map { it.trim() }
                                .filter { it.isNotEmpty() && !it.startsWith("#") }
                                .map { decodeFlowsealDomain(it) }
                                .map { it.trim().lowercase(Locale.ROOT) }
                                .filter { isValidDomain(it) }
                                .distinct()
                                .toList()
                        }
                        if (decoded.size >= MIN_VALID_DOMAINS) {
                            result = decoded
                            onLog("Fetched ${decoded.size} CF proxy domains from Flowseal")
                        } else {
                            onLog("Domain refresh ignored: only ${decoded.size} valid domains")
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (t: Throwable) {
                onLog("Domain refresh failed: ${t.message}")
            } finally {
                fetching.set(false)
                onDone(result)
            }
        }
    }

    internal fun decodeFlowsealDomain(input: String): String {
        val s = input.trim()
        if (!s.endsWith(".com")) return s
        val prefix = s.substring(0, s.length - 4)
        var letterCount = 0
        for (ch in prefix) {
            if (ch in 'a'..'z' || ch in 'A'..'Z') letterCount++
        }
        val out = StringBuilder(prefix.length + 6)
        for (ch in prefix) {
            when (ch) {
                in 'a'..'z' -> out.append((((ch - 'a') - letterCount + 2600) % 26 + 'a'.code).toChar())
                in 'A'..'Z' -> out.append((((ch - 'A') - letterCount + 2600) % 26 + 'A'.code).toChar())
                else -> out.append(ch)
            }
        }
        out.append(".co.uk")
        return out.toString()
    }

    private fun isValidDomain(domain: String): Boolean {
        if (domain.isEmpty() || domain.length > 253) return false
        if (domain.startsWith('.') || domain.endsWith('.')) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.startsWith('-') || label.endsWith('-')) return false
            if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return false
        }
        val tld = labels.last()
        return tld.length >= 2 && tld.any { it in 'a'..'z' }
    }
}
