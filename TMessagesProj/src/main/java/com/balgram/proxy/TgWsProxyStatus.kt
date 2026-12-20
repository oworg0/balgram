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
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }
    }
}
