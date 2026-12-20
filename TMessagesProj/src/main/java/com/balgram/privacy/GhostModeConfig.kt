package com.balgram.privacy

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import java.util.concurrent.CopyOnWriteArraySet

object GhostModeConfig {

    interface Listener {
        fun onGhostModeChanged()
    }

    private const val PREFS_NAME = "balgram_privacy"

    private const val KEY_BLOCK_READ_MESSAGES = "ghost_block_read_messages"
    private const val KEY_BLOCK_READ_STORIES = "ghost_block_read_stories"
    private const val KEY_HIDE_ONLINE = "ghost_hide_online"
    private const val KEY_BLOCK_TYPING = "ghost_block_typing"
    private const val KEY_AUTO_OFFLINE = "ghost_auto_offline"

    private const val KEY_ASK_BEFORE_STORY = "ghost_ask_before_story"
    private const val KEY_MARK_READ_AFTER_INTERACTION = "ghost_mark_read_after_interaction"
    private const val KEY_SEND_WITHOUT_SOUND = "ghost_send_without_sound"
    private const val KEY_SEND_SCHEDULED = "ghost_send_scheduled"
    private const val KEY_SHOW_SHORTCUTS = "ghost_show_shortcuts"
    private const val KEY_SHOW_INDICATOR = "ghost_show_indicator"
    private const val KEY_LAST_OFFLINE_TS = "ghost_last_offline_ts"

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _blockReadMessages = false
    @Volatile private var _blockReadStories = false
    @Volatile private var _hideOnline = false
    @Volatile private var _blockTyping = false
    @Volatile private var _autoOffline = false

    @Volatile private var _askBeforeOpeningStory = false
    @Volatile private var _markReadAfterInteraction = false
    @Volatile private var _sendWithoutSound = false
    @Volatile private var _sendScheduled = false
    @Volatile private var _showGhostShortcuts = false
    @Volatile private var _showGhostIndicator = true
    @Volatile private var _lastOfflineTimestamp = 0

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
            _blockReadMessages = p.getBoolean(KEY_BLOCK_READ_MESSAGES, false)
            _blockReadStories = p.getBoolean(KEY_BLOCK_READ_STORIES, false)
            _hideOnline = p.getBoolean(KEY_HIDE_ONLINE, false)
            _blockTyping = p.getBoolean(KEY_BLOCK_TYPING, false)
            _autoOffline = p.getBoolean(KEY_AUTO_OFFLINE, false)

            _askBeforeOpeningStory = p.getBoolean(KEY_ASK_BEFORE_STORY, false)
            _markReadAfterInteraction = p.getBoolean(KEY_MARK_READ_AFTER_INTERACTION, false)
            _sendWithoutSound = p.getBoolean(KEY_SEND_WITHOUT_SOUND, false)
            _sendScheduled = p.getBoolean(KEY_SEND_SCHEDULED, false)
            _showGhostShortcuts = p.getBoolean(KEY_SHOW_SHORTCUTS, false)
            _showGhostIndicator = p.getBoolean(KEY_SHOW_INDICATOR, true)
            _lastOfflineTimestamp = p.getInt(KEY_LAST_OFFLINE_TS, 0)
            loaded = true
        }
    }

    private fun putBoolean(key: String, value: Boolean) {
        prefs()?.edit()?.putBoolean(key, value)?.apply()
    }

    @JvmStatic
    var blockReadMessages: Boolean
        get() {
            ensureLoaded()
            return _blockReadMessages
        }
        set(value) {
            ensureLoaded()
            if (_blockReadMessages == value) return
            _blockReadMessages = value
            putBoolean(KEY_BLOCK_READ_MESSAGES, value)
            notifyChanged()
        }

    @JvmStatic
    var blockReadStories: Boolean
        get() {
            ensureLoaded()
            return _blockReadStories
        }
        set(value) {
            ensureLoaded()
            if (_blockReadStories == value) return
            _blockReadStories = value
            putBoolean(KEY_BLOCK_READ_STORIES, value)
            notifyChanged()
        }

    @JvmStatic
    var hideOnline: Boolean
        get() {
            ensureLoaded()
            return _hideOnline
        }
        set(value) {
            ensureLoaded()
            if (_hideOnline == value) return
            _hideOnline = value
            putBoolean(KEY_HIDE_ONLINE, value)
            if (value) {
                GhostModeController.recordOfflineTimestampNow(org.telegram.messenger.UserConfig.selectedAccount)
                GhostModeController.sendOfflineForAllAccounts()
            } else {
                lastOfflineTimestamp = 0
            }
            notifyChanged()
        }

    @JvmStatic
    var blockTyping: Boolean
        get() {
            ensureLoaded()
            return _blockTyping
        }
        set(value) {
            ensureLoaded()
            if (_blockTyping == value) return
            _blockTyping = value
            putBoolean(KEY_BLOCK_TYPING, value)
            notifyChanged()
        }

    @JvmStatic
    var autoOffline: Boolean
        get() {
            ensureLoaded()
            return _autoOffline
        }
        set(value) {
            ensureLoaded()
            if (_autoOffline == value) return
            _autoOffline = value
            putBoolean(KEY_AUTO_OFFLINE, value)
            if (value) {
                GhostModeController.sendOfflineForAllAccounts()
            }
            notifyChanged()
        }

    @JvmStatic
    var askBeforeOpeningStory: Boolean
        get() {
            ensureLoaded()
            return _askBeforeOpeningStory
        }
        set(value) {
            ensureLoaded()
            if (_askBeforeOpeningStory == value) return
            _askBeforeOpeningStory = value
            putBoolean(KEY_ASK_BEFORE_STORY, value)
            notifyChanged()
        }

    @JvmStatic
    var markReadAfterInteraction: Boolean
        get() {
            ensureLoaded()
            return _markReadAfterInteraction
        }
        set(value) {
            ensureLoaded()
            if (_markReadAfterInteraction == value) return
            _markReadAfterInteraction = value
            putBoolean(KEY_MARK_READ_AFTER_INTERACTION, value)
            notifyChanged()
        }

    @JvmStatic
    var sendWithoutSound: Boolean
        get() {
            ensureLoaded()
            return _sendWithoutSound
        }
        set(value) {
            ensureLoaded()
            if (_sendWithoutSound == value) return
            _sendWithoutSound = value
            putBoolean(KEY_SEND_WITHOUT_SOUND, value)
            notifyChanged()
        }

    @JvmStatic
    var sendScheduled: Boolean
        get() {
            ensureLoaded()
            return _sendScheduled
        }
        set(value) {
            ensureLoaded()
            if (_sendScheduled == value) return
            _sendScheduled = value
            putBoolean(KEY_SEND_SCHEDULED, value)
            notifyChanged()
        }

    @JvmStatic
    var showGhostShortcuts: Boolean
        get() {
            ensureLoaded()
            return _showGhostShortcuts
        }
        set(value) {
            ensureLoaded()
            if (_showGhostShortcuts == value) return
            _showGhostShortcuts = value
            putBoolean(KEY_SHOW_SHORTCUTS, value)
            notifyChanged()
        }

    @JvmStatic
    var showGhostIndicator: Boolean
        get() {
            ensureLoaded()
            return _showGhostIndicator
        }
        set(value) {
            ensureLoaded()
            if (_showGhostIndicator == value) return
            _showGhostIndicator = value
            putBoolean(KEY_SHOW_INDICATOR, value)
            notifyChanged()
        }

    @JvmStatic
    var lastOfflineTimestamp: Int
        get() {
            ensureLoaded()
            return _lastOfflineTimestamp
        }
        set(value) {
            ensureLoaded()
            if (_lastOfflineTimestamp == value) return
            _lastOfflineTimestamp = value
            prefs()?.edit()?.putInt(KEY_LAST_OFFLINE_TS, value)?.apply()
        }

    @JvmStatic
    fun enabledCount(): Int {
        ensureLoaded()
        var count = 0
        if (_blockReadMessages) count++
        if (_blockReadStories) count++
        if (_hideOnline) count++
        if (_blockTyping) count++
        if (_autoOffline) count++
        return count
    }

    @JvmStatic
    fun isActive(): Boolean = enabledCount() > 0

    @JvmStatic
    fun setAllGhostOptions(enabled: Boolean) {
        ensureLoaded()
        val wasHideOnline = _hideOnline
        val wasAutoOffline = _autoOffline
        _blockReadMessages = enabled
        _blockReadStories = enabled
        _hideOnline = enabled
        _blockTyping = enabled
        _autoOffline = enabled
        prefs()?.edit()
            ?.putBoolean(KEY_BLOCK_READ_MESSAGES, enabled)
            ?.putBoolean(KEY_BLOCK_READ_STORIES, enabled)
            ?.putBoolean(KEY_HIDE_ONLINE, enabled)
            ?.putBoolean(KEY_BLOCK_TYPING, enabled)
            ?.putBoolean(KEY_AUTO_OFFLINE, enabled)
            ?.apply()
        if (enabled && (!wasHideOnline || !wasAutoOffline)) {
            if (!wasHideOnline) {
                GhostModeController.recordOfflineTimestampNow(org.telegram.messenger.UserConfig.selectedAccount)
            }
            GhostModeController.sendOfflineForAllAccounts()
        } else if (!enabled && wasHideOnline) {
            lastOfflineTimestamp = 0
        }
        notifyChanged()
    }

    @JvmStatic
    fun disableAll() {
        ensureLoaded()
        _blockReadMessages = false
        _blockReadStories = false
        _hideOnline = false
        _blockTyping = false
        _autoOffline = false
        _askBeforeOpeningStory = false
        _markReadAfterInteraction = false
        _sendWithoutSound = false
        _sendScheduled = false
        _showGhostShortcuts = false
        _showGhostIndicator = false
        _lastOfflineTimestamp = 0
        prefs()?.edit()
            ?.putBoolean(KEY_BLOCK_READ_MESSAGES, false)
            ?.putBoolean(KEY_BLOCK_READ_STORIES, false)
            ?.putBoolean(KEY_HIDE_ONLINE, false)
            ?.putBoolean(KEY_BLOCK_TYPING, false)
            ?.putBoolean(KEY_AUTO_OFFLINE, false)
            ?.putBoolean(KEY_ASK_BEFORE_STORY, false)
            ?.putBoolean(KEY_MARK_READ_AFTER_INTERACTION, false)
            ?.putBoolean(KEY_SEND_WITHOUT_SOUND, false)
            ?.putBoolean(KEY_SEND_SCHEDULED, false)
            ?.putBoolean(KEY_SHOW_SHORTCUTS, false)
            ?.putBoolean(KEY_SHOW_INDICATOR, false)
            ?.putInt(KEY_LAST_OFFLINE_TS, 0)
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
                listener.onGhostModeChanged()
            }
        }
    }
}
