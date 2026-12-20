package com.balgram.proxy

import java.util.Locale

data class TgWsProxyStatus(
    val state: State = State.STOPPED,
    val boundIp: String = "",
    val boundPort: Int = 0,
    val route: String = "",
    val networkProfile: String = TgWsProxyConfig.PROFILE_WIFI,
    val txBytes: Long = 0L,
    val rxBytes: Long = 0L,
    val activeConnections: Long = 0L,
    val startedAtMs: Long = 0L,
    val lastError: String = "",
    val restartAttempt: Int = 0,
) {
    enum class State {
        STOPPED,
        STARTING,
        RUNNING,
        PAUSED,
        ERROR,
        UNAVAILABLE,
    }

    fun endpoint(): String =
        if (boundPort > 0) "${boundIp.ifEmpty { TgWsProxyConfig.DEFAULT_LISTEN_IP }}:$boundPort" else ""

    fun isActive(): Boolean = state == State.RUNNING || state == State.STARTING

    companion object {
        fun formatBytes(bytes: Long, useCommaDecimal: Boolean = false): String {
            if (bytes < 1024L) return "$bytes B"
            val locale = if (useCommaDecimal) Locale("ru", "RU") else Locale.US
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(locale, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(locale, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(locale, "%.2f GB", gb)
        }

        fun friendlyRouteName(rawRoute: String, russian: Boolean): String {
            val r = rawRoute.trim().lowercase(Locale.ROOT)
            return when {
                r.isEmpty() -> ""
                r.startsWith("cf_worker") -> "Cloudflare Worker"
                r.startsWith("cf_proxy") || r.startsWith("cf_ws80") -> "Cloudflare"
                r.startsWith("wss:") || r == "wss" -> if (russian) "Прямой WSS" else "Direct WSS"
                r.startsWith("ws80:") || r == "ws80" -> if (russian) "Прямой WS (80)" else "Direct WS (80)"
                r.startsWith("tcp:") || r == "tcp" -> "TCP"
                else -> rawRoute
            }
        }

        fun networkProfileLabel(profile: String, russian: Boolean): String =
            if (profile == TgWsProxyConfig.PROFILE_MOBILE) {
                if (russian) "Мобильная сеть" else "Mobile data"
            } else {
                "Wi-Fi"
            }
    }
}
