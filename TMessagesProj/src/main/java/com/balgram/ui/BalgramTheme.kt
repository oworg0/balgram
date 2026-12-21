package com.balgram.ui

import android.app.Activity
import android.content.SharedPreferences
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.ui.ActionBar.Theme

object BalgramTheme {

    const val DAY_THEME_KEY = "Blue"
    const val NIGHT_THEME_KEY = "Dark Blue"
    const val EMERALD_DAY_ACCENT_ID = 15
    const val EMERALD_NIGHT_ACCENT_ID = 19

    private const val PREF_EMERALD_DEFAULT_APPLIED = "balgram_emerald_default_applied"

    /**
     * Ensures the signature emerald balGram theme is applied on a clean first install
     * without overwriting a user's manual choice on subsequent launches or updates.
     */
    @JvmStatic
    fun ensureDefaultEmeraldTheme(
        themeConfig: SharedPreferences,
        globalPrefs: SharedPreferences,
        dayTheme: Theme.ThemeInfo?,
        nightTheme: Theme.ThemeInfo?,
    ) {
        if (themeConfig.getBoolean(PREF_EMERALD_DEFAULT_APPLIED, false)) {
            return
        }

        val hasManualThemeChoice =
            globalPrefs.contains("theme") ||
                themeConfig.contains("lastDayTheme") ||
                themeConfig.contains("accent_current_bluebubbles.attheme") ||
                themeConfig.contains("accent_current_darkblue.attheme")

        val editor = themeConfig.edit()
        if (!hasManualThemeChoice) {
            if (dayTheme != null) {
                dayTheme.currentAccentId = EMERALD_DAY_ACCENT_ID
                if (dayTheme.assetName != null) {
                    editor.putInt("accent_current_" + dayTheme.assetName, EMERALD_DAY_ACCENT_ID)
                }
            }
            if (nightTheme != null) {
                nightTheme.currentAccentId = EMERALD_NIGHT_ACCENT_ID
                if (nightTheme.assetName != null) {
                    editor.putInt("accent_current_" + nightTheme.assetName, EMERALD_NIGHT_ACCENT_ID)
                }
            }
        }
        editor.putBoolean(PREF_EMERALD_DEFAULT_APPLIED, true).apply()
    }

    /**
     * One-tap restore of the emerald balGram theme for both day and night modes.
     */
    @JvmStatic
    fun applyEmeraldTheme(): Boolean {
        val isDark = Theme.isCurrentThemeDark()
        val dayTheme = Theme.getTheme(DAY_THEME_KEY)
        val nightTheme = Theme.getTheme(NIGHT_THEME_KEY)

        val themeConfig = ApplicationLoader.applicationContext
            ?.getSharedPreferences("themeconfig", Activity.MODE_PRIVATE)
        val editor = themeConfig?.edit()

        if (dayTheme != null) {
            dayTheme.setCurrentAccentId(EMERALD_DAY_ACCENT_ID)
            Theme.saveThemeAccents(dayTheme, true, false, true, false)
            editor?.putString("lastDayTheme", dayTheme.key)
            if (dayTheme.assetName != null) {
                editor?.putInt("accent_current_" + dayTheme.assetName, EMERALD_DAY_ACCENT_ID)
            }
        }
        if (nightTheme != null) {
            nightTheme.setCurrentAccentId(EMERALD_NIGHT_ACCENT_ID)
            Theme.saveThemeAccents(nightTheme, true, false, true, false)
            editor?.putString("lastDarkTheme", nightTheme.key)
            if (nightTheme.assetName != null) {
                editor?.putInt("accent_current_" + nightTheme.assetName, EMERALD_NIGHT_ACCENT_ID)
            }
        }
        editor?.putBoolean(PREF_EMERALD_DEFAULT_APPLIED, true)?.apply()

        val target = if (isDark) nightTheme ?: dayTheme else dayTheme ?: nightTheme
        target ?: return false

        val globalPrefs = MessagesController.getGlobalMainSettings()
        globalPrefs.edit().apply {
            if (dayTheme != null) {
                putString("theme", dayTheme.key)
            }
            if (nightTheme != null) {
                putString("nighttheme", nightTheme.key)
            }
            apply()
        }

        if (nightTheme != null) {
            Theme.setCurrentNightTheme(nightTheme)
        }
        Theme.applyTheme(target, true, isDark)
        AndroidUtilities.runOnUIThread {
            NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.didSetNewTheme,
                false,
                true,
                true,
            )
        }
        return true
    }
}
