package com.balgram.ui

import android.content.Context
import android.content.SharedPreferences
import com.exteragram.messenger.config.FLOATING
import com.exteragram.messenger.config.SHOW
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import java.util.concurrent.CopyOnWriteArraySet

object BalgramUiConfig {

    interface Listener {
        fun onUiConfigChanged()
    }

    const val MAX_BOTTOM_TABS = 5

    const val LONG_PRESS_DEFAULT = 0
    const val LONG_PRESS_BALGRAM = 1
    const val LONG_PRESS_GHOST = 2
    const val LONG_PRESS_BYPASS = 3
    const val LONG_PRESS_ACCOUNT = 4

    private const val PREFS_NAME = "balgram_ui"

    private const val KEY_USE_CUSTOM_TABS = "use_custom_bottom_tabs"
    private const val KEY_CUSTOM_TABS = "custom_bottom_tabs"
    private const val KEY_PREV_VISIBLE_NAV_MODE = "prev_visible_nav_mode"
    private const val KEY_SETTINGS_LONG_PRESS = "settings_long_press_action"

    private const val KEY_MENU_BALGRAM = "dialogs_menu_balgram"
    private const val KEY_MENU_BYPASS = "dialogs_menu_bypass"
    private const val KEY_MENU_GHOST = "dialogs_menu_ghost"
    private const val KEY_MENU_ARCHIVE = "dialogs_menu_archive"
    private const val KEY_MENU_MARK_ALL_READ = "dialogs_menu_mark_all_read"

    private const val KEY_HIDE_EMPTY_GROUP_STICKERS = "hide_empty_group_stickers"
    private const val KEY_HIDE_CALL_BUTTONS = "hide_call_buttons"
    private const val KEY_HIDE_GIFT_BUTTONS = "hide_gift_buttons"
    private const val KEY_HIDE_SIMILAR_CHANNELS = "hide_similar_channels"

    private const val KEY_HIDE_AI = "hide_ai_elements"
    private const val KEY_HIDE_AI_EDITOR = "hide_ai_editor"
    private const val KEY_HIDE_AI_SUMMARIES = "hide_ai_summaries"
    private const val KEY_HIDE_AI_IV_SUMMARIES = "hide_ai_instant_view_summaries"

    private const val KEY_HIDE_EMOJI_STATUSES = "hide_emoji_statuses"
    private const val KEY_DISABLE_ANIMATED_AVATARS = "disable_animated_avatars"
    private const val KEY_HIDE_STAR_REACTION = "hide_star_reaction"
    private const val KEY_DISABLE_STICKER_EFFECTS = "disable_sticker_effects"
    private const val KEY_HIDE_BOOST_COUNTER = "hide_boost_counter"
    private const val KEY_HIDE_EXTERA_BADGES = "hide_extera_badges"
    private const val KEY_HIDE_BALGRAM_BADGES = "hide_balgram_badges"

    private const val KEY_HIDE_PREMIUM = "hide_premium_and_stars"
    private const val KEY_HIDE_SETTINGS_ASK = "hide_settings_ask_question"
    private const val KEY_HIDE_SETTINGS_FAQ = "hide_settings_faq"
    private const val KEY_HIDE_SETTINGS_FEATURES = "hide_settings_features"
    private const val KEY_HIDE_SETTINGS_POLICY = "hide_settings_privacy_policy"

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _useCustomBottomTabs = false
    @Volatile private var _customBottomTabsRaw = ""
    @Volatile private var _previousVisibleNavBarMode = SHOW
    @Volatile private var _settingsLongPressAction = LONG_PRESS_DEFAULT

    @Volatile private var _dialogsMenuBalgram = false
    @Volatile private var _dialogsMenuBypass = false
    @Volatile private var _dialogsMenuGhost = false
    @Volatile private var _dialogsMenuArchive = false
    @Volatile private var _dialogsMenuMarkAllRead = false

    @Volatile private var _hideEmptyGroupStickers = false
    @Volatile private var _hideCallButtons = false
    @Volatile private var _hideGiftButtons = false
    @Volatile private var _hideSimilarChannels = false

    @Volatile private var _hideAiEditor = false
    @Volatile private var _hideAiSummaries = false
    @Volatile private var _hideAiInstantViewSummaries = false

    @Volatile private var _hideEmojiStatuses = false
    @Volatile private var _disableAnimatedAvatars = false
    @Volatile private var _hideStarReaction = false
    @Volatile private var _disableStickerEffects = false
    @Volatile private var _hideBoostCounter = false
    @Volatile private var _hideExteraBadges = false
    @Volatile private var _hideBalgramBadges = false

    @Volatile private var _hidePremiumAndStars = false
    @Volatile private var _hideSettingsAskQuestion = false
    @Volatile private var _hideSettingsFaq = false
    @Volatile private var _hideSettingsFeatures = false
    @Volatile private var _hideSettingsPrivacyPolicy = false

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
            _useCustomBottomTabs = p.getBoolean(KEY_USE_CUSTOM_TABS, false)
            _customBottomTabsRaw = p.getString(KEY_CUSTOM_TABS, "") ?: ""
            _previousVisibleNavBarMode = p.getInt(KEY_PREV_VISIBLE_NAV_MODE, SHOW)
                .takeIf { it == SHOW || it == FLOATING } ?: SHOW
            _settingsLongPressAction = p.getInt(KEY_SETTINGS_LONG_PRESS, LONG_PRESS_DEFAULT)
                .coerceIn(LONG_PRESS_DEFAULT, LONG_PRESS_ACCOUNT)

            _dialogsMenuBalgram = p.getBoolean(KEY_MENU_BALGRAM, false)
            _dialogsMenuBypass = p.getBoolean(KEY_MENU_BYPASS, false)
            _dialogsMenuGhost = p.getBoolean(KEY_MENU_GHOST, false)
            _dialogsMenuArchive = p.getBoolean(KEY_MENU_ARCHIVE, false)
            _dialogsMenuMarkAllRead = p.getBoolean(KEY_MENU_MARK_ALL_READ, false)

            _hideEmptyGroupStickers = p.getBoolean(KEY_HIDE_EMPTY_GROUP_STICKERS, false)
            _hideCallButtons = p.getBoolean(KEY_HIDE_CALL_BUTTONS, false)
            _hideGiftButtons = p.getBoolean(KEY_HIDE_GIFT_BUTTONS, false)
            _hideSimilarChannels = p.getBoolean(KEY_HIDE_SIMILAR_CHANNELS, false)

            val legacyHideAi = p.getBoolean(KEY_HIDE_AI, false)
            _hideAiEditor = p.getBoolean(KEY_HIDE_AI_EDITOR, legacyHideAi)
            _hideAiSummaries = p.getBoolean(KEY_HIDE_AI_SUMMARIES, legacyHideAi)
            _hideAiInstantViewSummaries = p.getBoolean(KEY_HIDE_AI_IV_SUMMARIES, legacyHideAi)

            _hideEmojiStatuses = p.getBoolean(KEY_HIDE_EMOJI_STATUSES, false)
            _disableAnimatedAvatars = p.getBoolean(KEY_DISABLE_ANIMATED_AVATARS, false)
            _hideStarReaction = p.getBoolean(KEY_HIDE_STAR_REACTION, false)
            _disableStickerEffects = p.getBoolean(KEY_DISABLE_STICKER_EFFECTS, false)
            _hideBoostCounter = p.getBoolean(KEY_HIDE_BOOST_COUNTER, false)
            _hideExteraBadges = p.getBoolean(KEY_HIDE_EXTERA_BADGES, false)
            _hideBalgramBadges = p.getBoolean(KEY_HIDE_BALGRAM_BADGES, false)

            _hidePremiumAndStars = p.getBoolean(KEY_HIDE_PREMIUM, false)
            _hideSettingsAskQuestion = p.getBoolean(KEY_HIDE_SETTINGS_ASK, false)
            _hideSettingsFaq = p.getBoolean(KEY_HIDE_SETTINGS_FAQ, false)
            _hideSettingsFeatures = p.getBoolean(KEY_HIDE_SETTINGS_FEATURES, false)
            _hideSettingsPrivacyPolicy = p.getBoolean(KEY_HIDE_SETTINGS_POLICY, false)
            loaded = true
        }
    }

    private fun putBool(key: String, value: Boolean) {
        prefs()?.edit()?.putBoolean(key, value)?.apply()
    }

    @JvmStatic
    var useCustomBottomTabs: Boolean
        get() { ensureLoaded(); return _useCustomBottomTabs }
        set(value) {
            ensureLoaded()
            if (_useCustomBottomTabs == value) return
            _useCustomBottomTabs = value
            putBool(KEY_USE_CUSTOM_TABS, value)
            notifyChanged()
        }

    @JvmStatic
    var customBottomTabsRaw: String
        get() { ensureLoaded(); return _customBottomTabsRaw }
        set(value) {
            ensureLoaded()
            if (_customBottomTabsRaw == value) return
            _customBottomTabsRaw = value
            prefs()?.edit()?.putString(KEY_CUSTOM_TABS, value)?.apply()
            notifyChanged()
        }

    @JvmStatic
    fun setCustomBottomTabs(raw: String) {
        ensureLoaded()
        _useCustomBottomTabs = true
        _customBottomTabsRaw = raw
        prefs()?.edit()
            ?.putBoolean(KEY_USE_CUSTOM_TABS, true)
            ?.putString(KEY_CUSTOM_TABS, raw)
            ?.apply()
        notifyChanged()
    }

    @JvmStatic
    var previousVisibleNavBarMode: Int
        get() { ensureLoaded(); return _previousVisibleNavBarMode }
        set(value) {
            ensureLoaded()
            val normalized = if (value == FLOATING) FLOATING else SHOW
            if (_previousVisibleNavBarMode == normalized) return
            _previousVisibleNavBarMode = normalized
            prefs()?.edit()?.putInt(KEY_PREV_VISIBLE_NAV_MODE, normalized)?.apply()
        }

    @JvmStatic
    var settingsLongPressAction: Int
        get() { ensureLoaded(); return _settingsLongPressAction }
        set(value) {
            ensureLoaded()
            val normalized = value.coerceIn(LONG_PRESS_DEFAULT, LONG_PRESS_ACCOUNT)
            if (_settingsLongPressAction == normalized) return
            _settingsLongPressAction = normalized
            prefs()?.edit()?.putInt(KEY_SETTINGS_LONG_PRESS, normalized)?.apply()
            notifyChanged()
        }

    @JvmStatic
    var dialogsMenuBalgram: Boolean
        get() { ensureLoaded(); return _dialogsMenuBalgram }
        set(value) {
            ensureLoaded()
            if (_dialogsMenuBalgram == value) return
            _dialogsMenuBalgram = value
            putBool(KEY_MENU_BALGRAM, value)
            notifyChanged()
        }

    @JvmStatic
    var dialogsMenuBypass: Boolean
        get() { ensureLoaded(); return _dialogsMenuBypass }
        set(value) {
            ensureLoaded()
            if (_dialogsMenuBypass == value) return
            _dialogsMenuBypass = value
            putBool(KEY_MENU_BYPASS, value)
            notifyChanged()
        }

    @JvmStatic
    var dialogsMenuGhost: Boolean
        get() { ensureLoaded(); return _dialogsMenuGhost }
        set(value) {
            ensureLoaded()
            if (_dialogsMenuGhost == value) return
            _dialogsMenuGhost = value
            putBool(KEY_MENU_GHOST, value)
            notifyChanged()
        }

    @JvmStatic
    var dialogsMenuArchive: Boolean
        get() { ensureLoaded(); return _dialogsMenuArchive }
        set(value) {
            ensureLoaded()
            if (_dialogsMenuArchive == value) return
            _dialogsMenuArchive = value
            putBool(KEY_MENU_ARCHIVE, value)
            notifyChanged()
        }

    @JvmStatic
    var dialogsMenuMarkAllRead: Boolean
        get() { ensureLoaded(); return _dialogsMenuMarkAllRead }
        set(value) {
            ensureLoaded()
            if (_dialogsMenuMarkAllRead == value) return
            _dialogsMenuMarkAllRead = value
            putBool(KEY_MENU_MARK_ALL_READ, value)
            notifyChanged()
        }

    @JvmStatic
    var hideEmptyGroupStickers: Boolean
        get() { ensureLoaded(); return _hideEmptyGroupStickers }
        set(value) {
            ensureLoaded()
            if (_hideEmptyGroupStickers == value) return
            _hideEmptyGroupStickers = value
            putBool(KEY_HIDE_EMPTY_GROUP_STICKERS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideCallButtons: Boolean
        get() { ensureLoaded(); return _hideCallButtons }
        set(value) {
            ensureLoaded()
            if (_hideCallButtons == value) return
            _hideCallButtons = value
            putBool(KEY_HIDE_CALL_BUTTONS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideGiftButtons: Boolean
        get() { ensureLoaded(); return _hideGiftButtons }
        set(value) {
            ensureLoaded()
            if (_hideGiftButtons == value) return
            _hideGiftButtons = value
            putBool(KEY_HIDE_GIFT_BUTTONS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideSimilarChannels: Boolean
        get() { ensureLoaded(); return _hideSimilarChannels }
        set(value) {
            ensureLoaded()
            if (_hideSimilarChannels == value) return
            _hideSimilarChannels = value
            putBool(KEY_HIDE_SIMILAR_CHANNELS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideAiEditor: Boolean
        get() { ensureLoaded(); return _hideAiEditor }
        set(value) {
            ensureLoaded()
            if (_hideAiEditor == value) return
            _hideAiEditor = value
            putBool(KEY_HIDE_AI_EDITOR, value)
            notifyChanged()
        }

    @JvmStatic
    var hideAiSummaries: Boolean
        get() { ensureLoaded(); return _hideAiSummaries }
        set(value) {
            ensureLoaded()
            if (_hideAiSummaries == value) return
            _hideAiSummaries = value
            putBool(KEY_HIDE_AI_SUMMARIES, value)
            notifyChanged()
        }

    @JvmStatic
    var hideAiInstantViewSummaries: Boolean
        get() { ensureLoaded(); return _hideAiInstantViewSummaries }
        set(value) {
            ensureLoaded()
            if (_hideAiInstantViewSummaries == value) return
            _hideAiInstantViewSummaries = value
            putBool(KEY_HIDE_AI_IV_SUMMARIES, value)
            notifyChanged()
        }

    @JvmStatic
    var hideEmojiStatuses: Boolean
        get() { ensureLoaded(); return _hideEmojiStatuses }
        set(value) {
            ensureLoaded()
            if (_hideEmojiStatuses == value) return
            _hideEmojiStatuses = value
            putBool(KEY_HIDE_EMOJI_STATUSES, value)
            notifyChanged()
        }

    @JvmStatic
    var disableAnimatedAvatars: Boolean
        get() { ensureLoaded(); return _disableAnimatedAvatars }
        set(value) {
            ensureLoaded()
            if (_disableAnimatedAvatars == value) return
            _disableAnimatedAvatars = value
            putBool(KEY_DISABLE_ANIMATED_AVATARS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideStarReaction: Boolean
        get() { ensureLoaded(); return _hideStarReaction }
        set(value) {
            ensureLoaded()
            if (_hideStarReaction == value) return
            _hideStarReaction = value
            putBool(KEY_HIDE_STAR_REACTION, value)
            notifyChanged()
        }

    @JvmStatic
    var disableStickerEffects: Boolean
        get() { ensureLoaded(); return _disableStickerEffects }
        set(value) {
            ensureLoaded()
            if (_disableStickerEffects == value) return
            _disableStickerEffects = value
            putBool(KEY_DISABLE_STICKER_EFFECTS, value)
            notifyChanged()
        }

    @JvmStatic
    var hideBoostCounter: Boolean
        get() { ensureLoaded(); return _hideBoostCounter }
        set(value) {
            ensureLoaded()
            if (_hideBoostCounter == value) return
            _hideBoostCounter = value
            putBool(KEY_HIDE_BOOST_COUNTER, value)
            notifyChanged()
        }

    @JvmStatic
    var hideExteraBadges: Boolean
        get() { ensureLoaded(); return _hideExteraBadges }
        set(value) {
            ensureLoaded()
            if (_hideExteraBadges == value) return
            _hideExteraBadges = value
            putBool(KEY_HIDE_EXTERA_BADGES, value)
            notifyChanged()
        }

    @JvmStatic
    var hideBalgramBadges: Boolean
        get() { ensureLoaded(); return _hideBalgramBadges }
        set(value) {
            ensureLoaded()
            if (_hideBalgramBadges == value) return
            _hideBalgramBadges = value
            putBool(KEY_HIDE_BALGRAM_BADGES, value)
            notifyChanged()
        }

    @JvmStatic
    var hidePremiumAndStars: Boolean
        get() { ensureLoaded(); return _hidePremiumAndStars }
        set(value) {
            ensureLoaded()
            if (_hidePremiumAndStars == value) return
            _hidePremiumAndStars = value
            putBool(KEY_HIDE_PREMIUM, value)
            notifyChanged()
        }

    @JvmStatic
    var hideSettingsAskQuestion: Boolean
        get() { ensureLoaded(); return _hideSettingsAskQuestion }
        set(value) {
            ensureLoaded()
            if (_hideSettingsAskQuestion == value) return
            _hideSettingsAskQuestion = value
            putBool(KEY_HIDE_SETTINGS_ASK, value)
            notifyChanged()
        }

    @JvmStatic
    var hideSettingsFaq: Boolean
        get() { ensureLoaded(); return _hideSettingsFaq }
        set(value) {
            ensureLoaded()
            if (_hideSettingsFaq == value) return
            _hideSettingsFaq = value
            putBool(KEY_HIDE_SETTINGS_FAQ, value)
            notifyChanged()
        }

    @JvmStatic
    var hideSettingsFeatures: Boolean
        get() { ensureLoaded(); return _hideSettingsFeatures }
        set(value) {
            ensureLoaded()
            if (_hideSettingsFeatures == value) return
            _hideSettingsFeatures = value
            putBool(KEY_HIDE_SETTINGS_FEATURES, value)
            notifyChanged()
        }

    @JvmStatic
    var hideSettingsPrivacyPolicy: Boolean
        get() { ensureLoaded(); return _hideSettingsPrivacyPolicy }
        set(value) {
            ensureLoaded()
            if (_hideSettingsPrivacyPolicy == value) return
            _hideSettingsPrivacyPolicy = value
            putBool(KEY_HIDE_SETTINGS_POLICY, value)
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
                listener.onUiConfigChanged()
            }
        }
    }
}
