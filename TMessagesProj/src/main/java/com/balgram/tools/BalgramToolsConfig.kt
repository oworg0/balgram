package com.balgram.tools

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import java.util.concurrent.CopyOnWriteArraySet

object BalgramToolsConfig {

    interface Listener {
        fun onToolsConfigChanged()
    }

    const val POST_FILTER_MODE_HIDE = 0
    const val POST_FILTER_MODE_COLLAPSE = 1

    const val TTS_SPEED_075 = 0.75f
    const val TTS_SPEED_100 = 1.0f
    const val TTS_SPEED_125 = 1.25f
    const val TTS_SPEED_150 = 1.5f

    private const val PREFS_NAME = "balgram_tools"

    private const val KEY_UNLIMITED_LOCAL_PINS = "unlimited_local_pins"
    private const val KEY_EXTENDED_SELECTION = "extended_message_selection"

    const val DEFAULT_MAX_SELECTED_MESSAGES = 100
    const val EXTENDED_MAX_SELECTED_MESSAGES = 1000

    private const val KEY_TTS_ENABLED = "tts_enabled"
    private const val KEY_TTS_SPEED = "tts_speed"

    private const val KEY_CONFIRM_CALLS = "confirm_calls"
    private const val KEY_CONFIRM_STICKERS = "confirm_stickers"
    private const val KEY_CONFIRM_GIFS = "confirm_gifs"
    private const val KEY_CONFIRM_VOICE = "confirm_voice"
    private const val KEY_CONFIRM_ROUND = "confirm_round"

    private const val KEY_POST_FILTER_ENABLED = "post_filter_enabled"
    private const val KEY_POST_FILTER_MODE = "post_filter_mode"
    private const val KEY_POST_FILTER_WORDS = "post_filter_words"

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _unlimitedLocalPins = false
    @Volatile private var _extendedMessageSelection = false
    @Volatile private var _ttsEnabled = false
    @Volatile private var _ttsSpeed = TTS_SPEED_100

    @Volatile private var _confirmCalls = false
    @Volatile private var _confirmStickers = false
    @Volatile private var _confirmGifs = false
    @Volatile private var _confirmVoice = false
    @Volatile private var _confirmRound = false

    @Volatile private var _postFilterEnabled = false
    @Volatile private var _postFilterMode = POST_FILTER_MODE_COLLAPSE
    @Volatile private var _stopWords: List<String> = emptyList()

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
            _unlimitedLocalPins = p.getBoolean(KEY_UNLIMITED_LOCAL_PINS, false)
            _extendedMessageSelection = p.getBoolean(KEY_EXTENDED_SELECTION, false)
            _ttsEnabled = p.getBoolean(KEY_TTS_ENABLED, false)
            _ttsSpeed = sanitizeSpeed(p.getFloat(KEY_TTS_SPEED, TTS_SPEED_100))

            _confirmCalls = p.getBoolean(KEY_CONFIRM_CALLS, false)
            _confirmStickers = p.getBoolean(KEY_CONFIRM_STICKERS, false)
            _confirmGifs = p.getBoolean(KEY_CONFIRM_GIFS, false)
            _confirmVoice = p.getBoolean(KEY_CONFIRM_VOICE, false)
            _confirmRound = p.getBoolean(KEY_CONFIRM_ROUND, false)

            _postFilterEnabled = p.getBoolean(KEY_POST_FILTER_ENABLED, false)
            _postFilterMode = p.getInt(KEY_POST_FILTER_MODE, POST_FILTER_MODE_COLLAPSE)
                .takeIf { it == POST_FILTER_MODE_HIDE || it == POST_FILTER_MODE_COLLAPSE }
                ?: POST_FILTER_MODE_COLLAPSE
            _stopWords = decodeStopWords(p.getString(KEY_POST_FILTER_WORDS, "[]"))
            loaded = true
        }
    }

    private fun sanitizeSpeed(value: Float): Float = when {
        value <= 0.85f -> TTS_SPEED_075
        value <= 1.12f -> TTS_SPEED_100
        value <= 1.38f -> TTS_SPEED_125
        else -> TTS_SPEED_150
    }

    private fun decodeStopWords(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<String>(arr.length())
            val seen = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty() && seen.add(item.lowercase())) {
                    result.add(item)
                }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun encodeStopWords(words: List<String>): String {
        val arr = JSONArray()
        for (w in words) arr.put(w)
        return arr.toString()
    }

    private fun putBoolean(key: String, value: Boolean) {
        prefs()?.edit()?.putBoolean(key, value)?.apply()
    }

    private fun notifyChanged() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) {
                try {
                    l.onToolsConfigChanged()
                } catch (_: Throwable) {
                }
            }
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
    var unlimitedLocalPins: Boolean
        get() {
            ensureLoaded()
            return _unlimitedLocalPins
        }
        set(value) {
            ensureLoaded()
            if (_unlimitedLocalPins == value) return
            _unlimitedLocalPins = value
            putBoolean(KEY_UNLIMITED_LOCAL_PINS, value)
            notifyChanged()
            BalgramLocalPins.refreshAllAccounts()
        }

    @JvmStatic
    var extendedMessageSelection: Boolean
        get() {
            ensureLoaded()
            return _extendedMessageSelection
        }
        set(value) {
            ensureLoaded()
            if (_extendedMessageSelection == value) return
            _extendedMessageSelection = value
            putBoolean(KEY_EXTENDED_SELECTION, value)
            notifyChanged()
        }

    @JvmStatic
    fun getMaxSelectedMessages(): Int {
        return if (extendedMessageSelection) EXTENDED_MAX_SELECTED_MESSAGES else DEFAULT_MAX_SELECTED_MESSAGES
    }

    @JvmStatic
    var ttsEnabled: Boolean
        get() {
            ensureLoaded()
            return _ttsEnabled
        }
        set(value) {
            ensureLoaded()
            if (_ttsEnabled == value) return
            _ttsEnabled = value
            putBoolean(KEY_TTS_ENABLED, value)
            if (!value) {
                BalgramTtsController.stop()
            }
            notifyChanged()
        }

    @JvmStatic
    var ttsSpeed: Float
        get() {
            ensureLoaded()
            return _ttsSpeed
        }
        set(value) {
            ensureLoaded()
            val clean = sanitizeSpeed(value)
            if (_ttsSpeed == clean) return
            _ttsSpeed = clean
            prefs()?.edit()?.putFloat(KEY_TTS_SPEED, clean)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var confirmCalls: Boolean
        get() {
            ensureLoaded()
            return _confirmCalls
        }
        set(value) {
            ensureLoaded()
            if (_confirmCalls == value) return
            _confirmCalls = value
            putBoolean(KEY_CONFIRM_CALLS, value)
            notifyChanged()
        }

    @JvmStatic
    var confirmStickers: Boolean
        get() {
            ensureLoaded()
            return _confirmStickers
        }
        set(value) {
            ensureLoaded()
            if (_confirmStickers == value) return
            _confirmStickers = value
            putBoolean(KEY_CONFIRM_STICKERS, value)
            notifyChanged()
        }

    @JvmStatic
    var confirmGifs: Boolean
        get() {
            ensureLoaded()
            return _confirmGifs
        }
        set(value) {
            ensureLoaded()
            if (_confirmGifs == value) return
            _confirmGifs = value
            putBoolean(KEY_CONFIRM_GIFS, value)
            notifyChanged()
        }

    @JvmStatic
    var confirmVoice: Boolean
        get() {
            ensureLoaded()
            return _confirmVoice
        }
        set(value) {
            ensureLoaded()
            if (_confirmVoice == value) return
            _confirmVoice = value
            putBoolean(KEY_CONFIRM_VOICE, value)
            notifyChanged()
        }

    @JvmStatic
    var confirmRound: Boolean
        get() {
            ensureLoaded()
            return _confirmRound
        }
        set(value) {
            ensureLoaded()
            if (_confirmRound == value) return
            _confirmRound = value
            putBoolean(KEY_CONFIRM_ROUND, value)
            notifyChanged()
        }

    @JvmStatic
    var postFilterEnabled: Boolean
        get() {
            ensureLoaded()
            return _postFilterEnabled
        }
        set(value) {
            ensureLoaded()
            if (_postFilterEnabled == value) return
            _postFilterEnabled = value
            putBoolean(KEY_POST_FILTER_ENABLED, value)
            BalgramPostFilter.clearExpanded()
            notifyChanged()
        }

    @JvmStatic
    var postFilterMode: Int
        get() {
            ensureLoaded()
            return _postFilterMode
        }
        set(value) {
            ensureLoaded()
            val clean = if (value == POST_FILTER_MODE_HIDE) POST_FILTER_MODE_HIDE else POST_FILTER_MODE_COLLAPSE
            if (_postFilterMode == clean) return
            _postFilterMode = clean
            prefs()?.edit()?.putInt(KEY_POST_FILTER_MODE, clean)?.apply()
            notifyChanged()
        }

    @JvmStatic
    fun getStopWords(): List<String> {
        ensureLoaded()
        return _stopWords
    }

    @JvmStatic
    fun setStopWords(words: List<String>) {
        ensureLoaded()
        val seen = LinkedHashSet<String>()
        val cleaned = ArrayList<String>(words.size)
        for (raw in words) {
            val w = raw.trim()
            if (w.isNotEmpty() && seen.add(w.lowercase())) {
                cleaned.add(w)
            }
        }
        _stopWords = cleaned
        prefs()?.edit()?.putString(KEY_POST_FILTER_WORDS, encodeStopWords(cleaned))?.apply()
        BalgramPostFilter.clearExpanded()
        notifyChanged()
    }

    @JvmStatic
    fun confirmEnabledCount(): Int {
        ensureLoaded()
        var c = 0
        if (_confirmCalls) c++
        if (_confirmStickers) c++
        if (_confirmGifs) c++
        if (_confirmVoice) c++
        if (_confirmRound) c++
        return c
    }

    @JvmStatic
    fun ttsSpeedLabel(speed: Float): String = when {
        speed <= 0.85f -> "0.75x"
        speed <= 1.12f -> "1.0x"
        speed <= 1.38f -> "1.25x"
        else -> "1.5x"
    }
}
