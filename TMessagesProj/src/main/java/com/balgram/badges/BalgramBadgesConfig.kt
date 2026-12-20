package com.balgram.badges

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader

/**
 * Persistent preferences for the balGram badges subsystem.
 */
object BalgramBadgesConfig {

    private const val PREFS_NAME = "balgram_badges"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ETAG = "etag"
    private const val KEY_LAST_FETCH_MS = "last_fetch_ms"

    @Volatile
    private var loaded = false

    private val lock = Any()

    @Volatile
    private var _enabled = true

    @Volatile
    private var _etag: String? = null

    @Volatile
    private var _lastFetchMs = 0L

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
            _etag = p.getString(KEY_ETAG, null)
            _lastFetchMs = p.getLong(KEY_LAST_FETCH_MS, 0L)
            loaded = true
        }
    }

    @JvmStatic
    var enabled: Boolean
        get() {
            ensureLoaded()
            return _enabled
        }
        set(value) {
            ensureLoaded()
            if (_enabled == value) return
            _enabled = value
            prefs()?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
        }

    @JvmStatic
    var etag: String?
        get() {
            ensureLoaded()
            return _etag
        }
        set(value) {
            ensureLoaded()
            _etag = value
            prefs()?.edit()?.apply {
                if (value.isNullOrBlank()) remove(KEY_ETAG) else putString(KEY_ETAG, value)
            }?.apply()
        }

    @JvmStatic
    var lastFetchMs: Long
        get() {
            ensureLoaded()
            return _lastFetchMs
        }
        set(value) {
            ensureLoaded()
            _lastFetchMs = value
            prefs()?.edit()?.putLong(KEY_LAST_FETCH_MS, value)?.apply()
        }

    @JvmStatic
    fun resetFetchMeta() {
        ensureLoaded()
        _etag = null
        _lastFetchMs = 0L
        prefs()?.edit()
            ?.remove(KEY_ETAG)
            ?.putLong(KEY_LAST_FETCH_MS, 0L)
            ?.apply()
    }
}
