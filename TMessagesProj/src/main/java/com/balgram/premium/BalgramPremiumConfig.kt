package com.balgram.premium

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import java.util.concurrent.CopyOnWriteArraySet

object BalgramPremiumConfig {

    interface Listener {
        fun onLocalPremiumConfigChanged()
    }

    private const val PREFS_NAME = "balgram_premium"

    private const val SUFFIX_ENABLED = "enabled"
    private const val SUFFIX_LOCAL_EMOJI_STATUS = "local_emoji_status"
    private const val SUFFIX_EMOJI_STATUS_DOC_ID = "emoji_status_doc_id"
    private const val SUFFIX_EMOJI_STATUS_UNTIL = "emoji_status_until"

    private const val SUFFIX_LOCAL_PEER_COLOR = "local_peer_color"
    private const val SUFFIX_HAS_NAME_COLOR = "has_name_color"
    private const val SUFFIX_NAME_COLOR_ID = "name_color_id"
    private const val SUFFIX_NAME_BG_EMOJI_ID = "name_bg_emoji_id"
    private const val SUFFIX_HAS_PROFILE_COLOR = "has_profile_color"
    private const val SUFFIX_PROFILE_COLOR_ID = "profile_color_id"
    private const val SUFFIX_PROFILE_BG_EMOJI_ID = "profile_bg_emoji_id"

    private const val SUFFIX_LOCAL_BADGE = "local_premium_badge"
    private const val SUFFIX_HIDE_CHANNEL_ADS = "hide_channel_ads"
    private const val SUFFIX_HIDE_VIDEO_ADS = "hide_video_ads"

    private val listeners = CopyOnWriteArraySet<Listener>()

    private fun prefs(): SharedPreferences? {
        return try {
            ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun accountKey(account: Int, suffix: String): String {
        val userId = try {
            UserConfig.getInstance(account).getClientUserId()
        } catch (_: Throwable) {
            0L
        }
        val prefix = if (userId != 0L) "u_${userId}" else "acc_${account}"
        return "${prefix}_${suffix}"
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (listener in listeners) {
                listener.onLocalPremiumConfigChanged()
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
    fun isEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_ENABLED), false) ?: false

    @JvmStatic
    fun setEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_ENABLED), value) }
        notifyListeners()
    }

    @JvmStatic
    fun isLocalEmojiStatusEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_LOCAL_EMOJI_STATUS), false) ?: false

    @JvmStatic
    fun setLocalEmojiStatusEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_LOCAL_EMOJI_STATUS), value) }
        notifyListeners()
    }

    @JvmStatic
    fun getEmojiStatusDocId(account: Int): Long =
        prefs()?.getLong(accountKey(account, SUFFIX_EMOJI_STATUS_DOC_ID), 0L) ?: 0L

    @JvmStatic
    fun getEmojiStatusUntil(account: Int): Int =
        prefs()?.getInt(accountKey(account, SUFFIX_EMOJI_STATUS_UNTIL), 0) ?: 0

    @JvmStatic
    fun setEmojiStatus(account: Int, docId: Long, until: Int = 0) {
        prefs()?.edit {
            putLong(accountKey(account, SUFFIX_EMOJI_STATUS_DOC_ID), docId)
            putInt(accountKey(account, SUFFIX_EMOJI_STATUS_UNTIL), until)
        }
        notifyListeners()
    }

    @JvmStatic
    fun clearEmojiStatus(account: Int) {
        prefs()?.edit {
            remove(accountKey(account, SUFFIX_EMOJI_STATUS_DOC_ID))
            remove(accountKey(account, SUFFIX_EMOJI_STATUS_UNTIL))
        }
        notifyListeners()
    }

    @JvmStatic
    fun isLocalPeerColorEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_LOCAL_PEER_COLOR), false) ?: false

    @JvmStatic
    fun setLocalPeerColorEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_LOCAL_PEER_COLOR), value) }
        notifyListeners()
    }

    @JvmStatic
    fun hasLocalNameColor(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_HAS_NAME_COLOR), false) ?: false

    @JvmStatic
    fun getNameColorId(account: Int): Int =
        prefs()?.getInt(accountKey(account, SUFFIX_NAME_COLOR_ID), -1) ?: -1

    @JvmStatic
    fun getNameBackgroundEmojiId(account: Int): Long =
        prefs()?.getLong(accountKey(account, SUFFIX_NAME_BG_EMOJI_ID), 0L) ?: 0L

    @JvmStatic
    fun setLocalNameColor(account: Int, colorId: Int, backgroundEmojiId: Long) {
        prefs()?.edit {
            putBoolean(accountKey(account, SUFFIX_HAS_NAME_COLOR), true)
            putInt(accountKey(account, SUFFIX_NAME_COLOR_ID), colorId)
            putLong(accountKey(account, SUFFIX_NAME_BG_EMOJI_ID), backgroundEmojiId)
        }
        notifyListeners()
    }

    @JvmStatic
    fun hasLocalProfileColor(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_HAS_PROFILE_COLOR), false) ?: false

    @JvmStatic
    fun getProfileColorId(account: Int): Int =
        prefs()?.getInt(accountKey(account, SUFFIX_PROFILE_COLOR_ID), -1) ?: -1

    @JvmStatic
    fun getProfileBackgroundEmojiId(account: Int): Long =
        prefs()?.getLong(accountKey(account, SUFFIX_PROFILE_BG_EMOJI_ID), 0L) ?: 0L

    @JvmStatic
    fun setLocalProfileColor(account: Int, colorId: Int, backgroundEmojiId: Long) {
        prefs()?.edit {
            putBoolean(accountKey(account, SUFFIX_HAS_PROFILE_COLOR), true)
            putInt(accountKey(account, SUFFIX_PROFILE_COLOR_ID), colorId)
            putLong(accountKey(account, SUFFIX_PROFILE_BG_EMOJI_ID), backgroundEmojiId)
        }
        notifyListeners()
    }

    @JvmStatic
    fun hasAnyLocalPeerColor(account: Int): Boolean =
        hasLocalNameColor(account) || hasLocalProfileColor(account)

    @JvmStatic
    fun clearPeerColor(account: Int) {
        prefs()?.edit {
            remove(accountKey(account, SUFFIX_HAS_NAME_COLOR))
            remove(accountKey(account, SUFFIX_NAME_COLOR_ID))
            remove(accountKey(account, SUFFIX_NAME_BG_EMOJI_ID))
            remove(accountKey(account, SUFFIX_HAS_PROFILE_COLOR))
            remove(accountKey(account, SUFFIX_PROFILE_COLOR_ID))
            remove(accountKey(account, SUFFIX_PROFILE_BG_EMOJI_ID))
        }
        notifyListeners()
    }

    @JvmStatic
    fun isLocalPremiumBadgeEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_LOCAL_BADGE), false) ?: false

    @JvmStatic
    fun setLocalPremiumBadgeEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_LOCAL_BADGE), value) }
        notifyListeners()
    }

    @JvmStatic
    fun isHideChannelAdsEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_HIDE_CHANNEL_ADS), false) ?: false

    @JvmStatic
    fun setHideChannelAdsEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_HIDE_CHANNEL_ADS), value) }
        notifyListeners()
    }

    @JvmStatic
    fun isHideVideoAdsEnabled(account: Int): Boolean =
        prefs()?.getBoolean(accountKey(account, SUFFIX_HIDE_VIDEO_ADS), false) ?: false

    @JvmStatic
    fun setHideVideoAdsEnabled(account: Int, value: Boolean) {
        prefs()?.edit { putBoolean(accountKey(account, SUFFIX_HIDE_VIDEO_ADS), value) }
        notifyListeners()
    }
}
