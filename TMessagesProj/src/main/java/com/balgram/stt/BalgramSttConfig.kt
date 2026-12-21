package com.balgram.stt

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import java.util.concurrent.CopyOnWriteArraySet

object BalgramSttConfig {

    interface Listener {
        fun onSttConfigChanged()
    }

    const val PROVIDER_GROQ_WHISPER = "groq_whisper"

    const val LANG_AUTO = "auto"
    const val LANG_RU = "ru"
    const val LANG_EN = "en"

    private const val PREFS_NAME = "balgram_stt"
    private const val KEY_ENABLED = "stt_enabled"
    private const val KEY_PROVIDER_ID = "stt_provider_id"
    private const val KEY_GROQ_API_KEY = "stt_groq_api_key"
    private const val KEY_LANGUAGE = "stt_language"

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _enabled = false
    @Volatile private var _providerId = PROVIDER_GROQ_WHISPER
    @Volatile private var _groqApiKey = ""
    @Volatile private var _language = LANG_AUTO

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
            _enabled = p.getBoolean(KEY_ENABLED, false)
            _providerId = p.getString(KEY_PROVIDER_ID, PROVIDER_GROQ_WHISPER)
                ?.takeIf { it.isNotBlank() } ?: PROVIDER_GROQ_WHISPER
            _groqApiKey = p.getString(KEY_GROQ_API_KEY, "") ?: ""
            _language = sanitizeLanguage(p.getString(KEY_LANGUAGE, LANG_AUTO))
            loaded = true
        }
    }

    private fun sanitizeLanguage(value: String?): String = when (value?.trim()?.lowercase()) {
        LANG_RU -> LANG_RU
        LANG_EN -> LANG_EN
        else -> LANG_AUTO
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
            notifyChanged()
        }

    @JvmStatic
    var providerId: String
        get() {
            if (!loaded) ensureLoaded()
            return _providerId
        }
        set(value) {
            ensureLoaded()
            val clean = value.trim().ifEmpty { PROVIDER_GROQ_WHISPER }
            synchronized(lock) {
                if (_providerId == clean) return
                _providerId = clean
                prefs()?.edit()?.putString(KEY_PROVIDER_ID, clean)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var groqApiKey: String
        get() {
            if (!loaded) ensureLoaded()
            return _groqApiKey
        }
        set(value) {
            ensureLoaded()
            val clean = value.trim()
            synchronized(lock) {
                if (_groqApiKey == clean) return
                _groqApiKey = clean
                prefs()?.edit()?.putString(KEY_GROQ_API_KEY, clean)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var language: String
        get() {
            if (!loaded) ensureLoaded()
            return _language
        }
        set(value) {
            ensureLoaded()
            val clean = sanitizeLanguage(value)
            synchronized(lock) {
                if (_language == clean) return
                _language = clean
                prefs()?.edit()?.putString(KEY_LANGUAGE, clean)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    fun getMaskedApiKey(): String {
        val key = groqApiKey
        if (key.isEmpty()) return ""
        return if (key.length <= 8) {
            "••••" + key.takeLast(2)
        } else {
            key.take(4) + "••••••" + key.takeLast(4)
        }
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
    fun notifyChanged() {
        AndroidUtilities.runOnUIThread {
            for (listener in listeners) {
                try {
                    listener.onSttConfigChanged()
                } catch (_: Throwable) {
                }
            }
        }
    }
}
