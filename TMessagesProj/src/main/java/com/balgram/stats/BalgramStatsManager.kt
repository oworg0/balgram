package com.balgram.stats

import android.content.Context
import android.content.SharedPreferences
import com.balgram.preferences.BalgramHeaderCell
import org.json.JSONObject
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildVars
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Anonymous Zero-ID active user counter (DAU/MAU).
 *
 * Sends at most one daily POST request containing strictly 3 fields:
 *   {"ver":"<balGram version>","flavor":"full"|"lite","newMonth":true|false}
 * No user IDs, phone numbers, tokens, device models, or accounts are ever included.
 *
 * Replace [PING_URL] with your deployed Cloudflare Worker /ping endpoint.
 */
object BalgramStatsManager {

    const val PING_URL = "https://balgram-stats.oworg00.workers.dev/ping"

    private const val PREFS_NAME = "balgram_stats"
    private const val KEY_ENABLED = "balgram_stats_enabled"
    private const val KEY_LAST_DAY = "balgram_stats_last_day"
    private const val KEY_LAST_MONTH = "balgram_stats_last_month"

    private const val STARTUP_DELAY_MS = 7_000L
    private const val TIMEOUT_MS = 5_000

    @Volatile
    private var loaded = false

    @Volatile
    private var _enabled = true

    private val lock = Any()
    private val scheduled = AtomicBoolean(false)

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramStats").apply { isDaemon = true }
    }

    private fun prefs(): SharedPreferences? {
        return try {
            ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val p = prefs() ?: return
            _enabled = p.getBoolean(KEY_ENABLED, true)
            loaded = true
        }
    }

    @JvmStatic
    var enabled: Boolean
        get() {
            if (!loaded) ensureLoaded()
            return _enabled
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_enabled == value) return
                _enabled = value
                prefs()?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
            }
        }

    /**
     * Schedules a single background ping after a short startup delay.
     * Safe to call from ApplicationLoader.onCreate(); never throws or blocks UI.
     */
    @JvmStatic
    fun init() {
        if (!scheduled.compareAndSet(false, true)) return
        try {
            executor.execute {
                try {
                    Thread.sleep(STARTUP_DELAY_MS)
                    sendPingIfNeeded()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun sendPingIfNeeded() {
        if (!enabled) return
        val urlStr = PING_URL.trim()
        if (urlStr.isEmpty() || !urlStr.startsWith("https://")) return

        val p = prefs() ?: return
        val now = Date()
        val utc = TimeZone.getTimeZone("UTC")
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = utc }
        val currentDay = dayFormat.format(now)
        val currentMonth = monthFormat.format(now)

        val lastDay = p.getString(KEY_LAST_DAY, null)
        if (currentDay == lastDay) {
            return
        }

        val lastMonth = p.getString(KEY_LAST_MONTH, null)
        val newMonth = currentMonth != lastMonth

        val payload = JSONObject().apply {
            put("ver", BalgramHeaderCell.BALGRAM_VERSION_NAME)
            put("flavor", if (BuildVars.IS_LITE_VERSION) "lite" else "full")
            put("newMonth", newMonth)
        }.toString().toByteArray(Charsets.UTF_8)

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setFixedLengthStreamingMode(payload.size)
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "balGram")
            }

            BufferedOutputStream(conn.outputStream).use { out ->
                out.write(payload)
                out.flush()
            }

            val code = conn.responseCode
            if (code in 200..299) {
                p.edit()
                    .putString(KEY_LAST_DAY, currentDay)
                    .putString(KEY_LAST_MONTH, currentMonth)
                    .apply()
            }
        } catch (_: Throwable) {
            // Silently ignore any network or server failure.
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
