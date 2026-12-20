package com.balgram.proxy

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.utils.proxy.ProxySettings
import java.security.SecureRandom

/**
 * Persistent configuration for the built-in TgWsProxy daemon.
 *
 * Designed to support future settings sections (connection tuning,
 * separate Wi-Fi / mobile routing profiles, Cloudflare domain lists,
 * and Cloudflare Worker URLs) without changing the daemon protocol.
 */
data class TgWsProxyConfig(
    val enabled: Boolean = false,
    val listenIp: String = DEFAULT_LISTEN_IP,
    val port: Int = DEFAULT_PORT,
    val secret: String = "",
    val wsPoolSize: Int = DEFAULT_WS_POOL_SIZE,
    val routeMode: String = MODE_AUTO,
    val wifiRouteOrder: List<String> = DEFAULT_WIFI_ROUTES,
    val mobileRouteOrder: List<String> = DEFAULT_MOBILE_ROUTES,
    val cfDomains: List<String> = emptyList(),
    val cfAutoDomains: List<String> = emptyList(),
    val cfAutoDomainsUpdatedAtMs: Long = 0L,
    val cfWorkerUrl: String = "",
    val tcpFallback: Boolean = true,
    val dialTimeoutMs: Int = DEFAULT_DIAL_TIMEOUT_MS,
    val statsIntervalMs: Int = DEFAULT_STATS_INTERVAL_MS,
) {
    fun clientConnectIp(): String {
        val ip = listenIp.trim()
        return when {
            ip.isEmpty() || ip == "0.0.0.0" -> DEFAULT_LISTEN_IP
            ip == "::" -> "::1"
            else -> ip
        }
    }

    fun customCloudflareDisplay(): String {
        if (cfWorkerUrl.isNotBlank()) return cfWorkerUrl
        return cfDomains.joinToString(", ")
    }

    fun toProxySettings(boundPort: Int): ProxySettings =
        ProxySettings.builder()
            .setType(ProxySettings.Type.MTPROTO)
            .setAddress(clientConnectIp())
            .setPort(boundPort)
            .setSecret(secret)
            .build()

    fun toDaemonJson(activeProfile: String): String {
        val obj = JSONObject()
        obj.put("listen_ip", listenIp.ifBlank { DEFAULT_LISTEN_IP })
        obj.put("listen_port", port.coerceIn(0, 65535))
        obj.put("secret", secret)
        obj.put("ws_pool_size", wsPoolSize.coerceIn(0, MAX_WS_POOL_SIZE))
        obj.put("profile", if (activeProfile == PROFILE_MOBILE) PROFILE_MOBILE else PROFILE_WIFI)
        obj.put("route_mode", normalizeRouteMode(routeMode))
        obj.put("wifi_routes", JSONArray(wifiRouteOrder.ifEmpty { DEFAULT_WIFI_ROUTES }))
        obj.put("mobile_routes", JSONArray(mobileRouteOrder.ifEmpty { DEFAULT_MOBILE_ROUTES }))
        obj.put("cf_domains", JSONArray(cfDomains))
        obj.put("cf_auto_domains", JSONArray(cfAutoDomains))
        obj.put("cf_worker_url", cfWorkerUrl.trim())
        obj.put("tcp_fallback", tcpFallback)
        obj.put("dial_timeout_ms", dialTimeoutMs.coerceAtLeast(1000))
        obj.put("stats_interval_ms", statsIntervalMs.coerceAtLeast(500))
        obj.put("stdin_watchdog", true)
        return obj.toString()
    }

    companion object {
        const val PREFS_NAME = "balgram_tgwsproxy"
        const val DEFAULT_LISTEN_IP = "127.0.0.1"
        const val DEFAULT_PORT = 1443
        const val DEFAULT_WS_POOL_SIZE = 2
        const val MAX_WS_POOL_SIZE = 16
        const val DEFAULT_DIAL_TIMEOUT_MS = 7000
        const val DEFAULT_STATS_INTERVAL_MS = 2000

        const val PROFILE_WIFI = "wifi"
        const val PROFILE_MOBILE = "mobile"

        const val MODE_AUTO = "auto"
        const val MODE_CLOUDFLARE = "cloudflare"
        const val MODE_DIRECT_WSS = "direct_wss"

        const val ROUTE_WSS = "wss"
        const val ROUTE_WS80 = "ws80"
        const val ROUTE_CF_PROXY = "cf_proxy"
        const val ROUTE_CF_WORKER = "cf_worker"
        const val ROUTE_TCP = "tcp"

        val DEFAULT_WIFI_ROUTES = listOf(ROUTE_CF_WORKER, ROUTE_WSS, ROUTE_CF_PROXY, ROUTE_WS80, ROUTE_TCP)
        val DEFAULT_MOBILE_ROUTES = listOf(ROUTE_CF_WORKER, ROUTE_WSS, ROUTE_CF_PROXY, ROUTE_WS80, ROUTE_TCP)

        private const val KEY_ENABLED = "enabled"
        private const val KEY_LISTEN_IP = "listen_ip"
        private const val KEY_PORT = "port"
        private const val KEY_SECRET = "secret"
        private const val KEY_WS_POOL_SIZE = "ws_pool_size"
        private const val KEY_ROUTE_MODE = "route_mode"
        private const val KEY_WIFI_ROUTES = "wifi_routes"
        private const val KEY_MOBILE_ROUTES = "mobile_routes"
        private const val KEY_CF_DOMAINS = "cf_domains"
        private const val KEY_CF_AUTO_DOMAINS = "cf_auto_domains"
        private const val KEY_CF_AUTO_UPDATED_AT = "cf_auto_updated_at"
        private const val KEY_CF_WORKER_URL = "cf_worker_url"
        private const val KEY_TCP_FALLBACK = "tcp_fallback"
        private const val KEY_DIAL_TIMEOUT_MS = "dial_timeout_ms"
        private const val KEY_STATS_INTERVAL_MS = "stats_interval_ms"

        private val random = SecureRandom()

        fun normalizeRouteMode(mode: String?): String = when (mode?.trim()?.lowercase()) {
            MODE_CLOUDFLARE -> MODE_CLOUDFLARE
            MODE_DIRECT_WSS -> MODE_DIRECT_WSS
            else -> MODE_AUTO
        }

        fun load(context: Context): TgWsProxyConfig {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            var secret = prefs.getString(KEY_SECRET, "") ?: ""
            if (!isValidSecret(secret)) {
                secret = generateSecret()
                prefs.edit().putString(KEY_SECRET, secret).apply()
            }
            return TgWsProxyConfig(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                listenIp = (prefs.getString(KEY_LISTEN_IP, DEFAULT_LISTEN_IP) ?: DEFAULT_LISTEN_IP)
                    .trim()
                    .ifEmpty { DEFAULT_LISTEN_IP },
                port = prefs.getInt(KEY_PORT, DEFAULT_PORT).coerceIn(0, 65535),
                secret = secret,
                wsPoolSize = prefs.getInt(KEY_WS_POOL_SIZE, DEFAULT_WS_POOL_SIZE).coerceIn(0, MAX_WS_POOL_SIZE),
                routeMode = normalizeRouteMode(prefs.getString(KEY_ROUTE_MODE, MODE_AUTO)),
                wifiRouteOrder = readStringList(prefs, KEY_WIFI_ROUTES).ifEmpty { DEFAULT_WIFI_ROUTES },
                mobileRouteOrder = readStringList(prefs, KEY_MOBILE_ROUTES).ifEmpty { DEFAULT_MOBILE_ROUTES },
                cfDomains = readStringList(prefs, KEY_CF_DOMAINS),
                cfAutoDomains = readStringList(prefs, KEY_CF_AUTO_DOMAINS),
                cfAutoDomainsUpdatedAtMs = prefs.getLong(KEY_CF_AUTO_UPDATED_AT, 0L),
                cfWorkerUrl = (prefs.getString(KEY_CF_WORKER_URL, "") ?: "").trim(),
                tcpFallback = prefs.getBoolean(KEY_TCP_FALLBACK, true),
                dialTimeoutMs = prefs.getInt(KEY_DIAL_TIMEOUT_MS, DEFAULT_DIAL_TIMEOUT_MS).coerceAtLeast(1000),
                statsIntervalMs = prefs.getInt(KEY_STATS_INTERVAL_MS, DEFAULT_STATS_INTERVAL_MS).coerceAtLeast(500),
            )
        }

        fun save(context: Context, config: TgWsProxyConfig) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val safeSecret = if (isValidSecret(config.secret)) config.secret else generateSecret()
            prefs.edit()
                .putBoolean(KEY_ENABLED, config.enabled)
                .putString(KEY_LISTEN_IP, config.listenIp.trim().ifEmpty { DEFAULT_LISTEN_IP })
                .putInt(KEY_PORT, config.port.coerceIn(0, 65535))
                .putString(KEY_SECRET, safeSecret)
                .putInt(KEY_WS_POOL_SIZE, config.wsPoolSize.coerceIn(0, MAX_WS_POOL_SIZE))
                .putString(KEY_ROUTE_MODE, normalizeRouteMode(config.routeMode))
                .putString(KEY_WIFI_ROUTES, JSONArray(config.wifiRouteOrder.ifEmpty { DEFAULT_WIFI_ROUTES }).toString())
                .putString(KEY_MOBILE_ROUTES, JSONArray(config.mobileRouteOrder.ifEmpty { DEFAULT_MOBILE_ROUTES }).toString())
                .putString(KEY_CF_DOMAINS, JSONArray(config.cfDomains.map { it.trim() }.filter { it.isNotEmpty() }).toString())
                .putString(KEY_CF_AUTO_DOMAINS, JSONArray(config.cfAutoDomains.map { it.trim() }.filter { it.isNotEmpty() }).toString())
                .putLong(KEY_CF_AUTO_UPDATED_AT, config.cfAutoDomainsUpdatedAtMs)
                .putString(KEY_CF_WORKER_URL, config.cfWorkerUrl.trim())
                .putBoolean(KEY_TCP_FALLBACK, config.tcpFallback)
                .putInt(KEY_DIAL_TIMEOUT_MS, config.dialTimeoutMs.coerceAtLeast(1000))
                .putInt(KEY_STATS_INTERVAL_MS, config.statsIntervalMs.coerceAtLeast(500))
                .apply()
        }

        fun generateSecret(): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            val sb = StringBuilder(34)
            sb.append("dd")
            for (b in bytes) {
                sb.append(String.format("%02x", b))
            }
            return sb.toString()
        }

        private fun isValidSecret(value: String): Boolean {
            val s = value.trim().lowercase()
            val hex = when {
                s.length == 34 && s.startsWith("dd") -> s.substring(2)
                s.length == 32 -> s
                else -> return false
            }
            return hex.all { it in '0'..'9' || it in 'a'..'f' }
        }

        private fun readStringList(prefs: SharedPreferences, key: String): List<String> {
            val raw = prefs.getString(key, null) ?: return emptyList()
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i, "").trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }
}
