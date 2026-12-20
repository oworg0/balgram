package com.balgram.privacy

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import java.util.concurrent.CopyOnWriteArraySet

object BalgramPrivacyConfig {

    interface Listener {
        fun onPrivacyConfigChanged()
    }

    const val BOT_ACCOUNT_CURRENT = -1
    const val BOT_ACCOUNT_ASK = -2

    private const val PREFS_NAME = "balgram_privacy"

    private const val KEY_SAVE_LAST_SEEN = "privacy_save_last_seen"
    private const val KEY_SAVE_READ_DATE = "privacy_save_read_date"
    private const val KEY_ALLOW_FORWARD_PROTECTED = "privacy_allow_forward_protected"
    private const val KEY_HIDE_PHONE_SPOILER = "privacy_hide_phone_spoiler"
    private const val KEY_BOT_ACCOUNT_MODE = "privacy_bot_account_mode"
    private const val KEY_BOT_ACCOUNT_USER_ID = "privacy_bot_account_user_id"

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _saveLastSeen = false
    @Volatile private var _saveReadDate = false
    @Volatile private var _allowForwardProtected = false
    @Volatile private var _hidePhoneSpoiler = false
    @Volatile private var _botAccountMode = BOT_ACCOUNT_CURRENT
    @Volatile private var _botAccountUserId = 0L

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
            _saveLastSeen = p.getBoolean(KEY_SAVE_LAST_SEEN, false)
            _saveReadDate = p.getBoolean(KEY_SAVE_READ_DATE, false)
            _allowForwardProtected = p.getBoolean(KEY_ALLOW_FORWARD_PROTECTED, false)
            _hidePhoneSpoiler = p.getBoolean(KEY_HIDE_PHONE_SPOILER, false)
            _botAccountMode = p.getInt(KEY_BOT_ACCOUNT_MODE, BOT_ACCOUNT_CURRENT)
            _botAccountUserId = p.getLong(KEY_BOT_ACCOUNT_USER_ID, 0L)
            loaded = true
        }
    }

    @JvmStatic
    var saveLastSeen: Boolean
        get() {
            ensureLoaded()
            return _saveLastSeen
        }
        set(value) {
            ensureLoaded()
            if (_saveLastSeen == value) return
            _saveLastSeen = value
            prefs()?.edit()?.putBoolean(KEY_SAVE_LAST_SEEN, value)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var saveReadDate: Boolean
        get() {
            ensureLoaded()
            return _saveReadDate
        }
        set(value) {
            ensureLoaded()
            if (_saveReadDate == value) return
            _saveReadDate = value
            prefs()?.edit()?.putBoolean(KEY_SAVE_READ_DATE, value)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var allowForwardProtected: Boolean
        get() {
            ensureLoaded()
            return _allowForwardProtected
        }
        set(value) {
            ensureLoaded()
            if (_allowForwardProtected == value) return
            _allowForwardProtected = value
            prefs()?.edit()?.putBoolean(KEY_ALLOW_FORWARD_PROTECTED, value)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var hidePhoneSpoiler: Boolean
        get() {
            ensureLoaded()
            return _hidePhoneSpoiler
        }
        set(value) {
            ensureLoaded()
            if (_hidePhoneSpoiler == value) return
            _hidePhoneSpoiler = value
            prefs()?.edit()?.putBoolean(KEY_HIDE_PHONE_SPOILER, value)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var botAccountMode: Int
        get() {
            ensureLoaded()
            return _botAccountMode
        }
        private set(value) {
            _botAccountMode = value
        }

    @JvmStatic
    var botAccountUserId: Long
        get() {
            ensureLoaded()
            return _botAccountUserId
        }
        private set(value) {
            _botAccountUserId = value
        }

    @JvmStatic
    fun setBotAccount(mode: Int, userId: Long) {
        ensureLoaded()
        val normalizedUserId = if (mode >= 0) userId else 0L
        if (_botAccountMode == mode && _botAccountUserId == normalizedUserId) return
        _botAccountMode = mode
        _botAccountUserId = normalizedUserId
        prefs()?.edit()
            ?.putInt(KEY_BOT_ACCOUNT_MODE, mode)
            ?.putLong(KEY_BOT_ACCOUNT_USER_ID, normalizedUserId)
            ?.apply()
        notifyChanged()
    }

    /**
     * Resolves the currently configured bot account mode to a valid account index or
     * [BOT_ACCOUNT_CURRENT] / [BOT_ACCOUNT_ASK] if the saved account is no longer logged in.
     */
    @JvmStatic
    fun resolveEffectiveBotAccountMode(): Int {
        ensureLoaded()
        val mode = _botAccountMode
        if (mode == BOT_ACCOUNT_CURRENT || mode == BOT_ACCOUNT_ASK) {
            return mode
        }
        val uid = _botAccountUserId
        if (uid != 0L) {
            for (i in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                val cfg = UserConfig.getInstance(i)
                if (cfg.isClientActivated && cfg.getClientUserId() == uid) {
                    return i
                }
            }
        }
        if (mode in 0 until UserConfig.MAX_ACCOUNT_COUNT && UserConfig.getInstance(mode).isClientActivated) {
            if (uid == 0L) {
                return mode
            }
        }
        return BOT_ACCOUNT_CURRENT
    }

    @JvmStatic
    fun disableAllPrivacy() {
        ensureLoaded()
        GhostModeConfig.disableAll()
        _saveLastSeen = false
        _saveReadDate = false
        _allowForwardProtected = false
        _hidePhoneSpoiler = false
        _botAccountMode = BOT_ACCOUNT_CURRENT
        _botAccountUserId = 0L
        prefs()?.edit()
            ?.putBoolean(KEY_SAVE_LAST_SEEN, false)
            ?.putBoolean(KEY_SAVE_READ_DATE, false)
            ?.putBoolean(KEY_ALLOW_FORWARD_PROTECTED, false)
            ?.putBoolean(KEY_HIDE_PHONE_SPOILER, false)
            ?.putInt(KEY_BOT_ACCOUNT_MODE, BOT_ACCOUNT_CURRENT)
            ?.putLong(KEY_BOT_ACCOUNT_USER_ID, 0L)
            ?.apply()
        notifyChanged()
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
                listener.onPrivacyConfigChanged()
            }
        }
    }
}
