package com.balgram.ui

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.balgram.preferences.BalgramPreferencesActivity
import com.balgram.privacy.GhostModeConfig
import com.balgram.proxy.TgWsProxyPreferencesActivity
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.config.HIDE
import com.exteragram.messenger.config.getMode
import com.exteragram.messenger.config.hidden
import com.exteragram.messenger.config.setMode
import com.exteragram.messenger.config.visible
import com.exteragram.messenger.disableGreetingSticker
import com.exteragram.messenger.preferences as exteraPreferences
import com.exteragram.messenger.showFeedTab
import java.util.WeakHashMap
import com.exteragram.messenger.drawer.ensureSettingsVisibility
import com.exteragram.messenger.feed.ui.FeedActivity
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.ui.PluginsActivity
import com.exteragram.messenger.utils.chats.ChatUtils
import com.exteragram.messenger.utils.ui.tabs.MainTabsUiHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.DialogsActivity
import androidx.core.content.edit

object BalgramUiController {

    const val INDEX_CHATS = 0
    const val INDEX_CONTACTS = 1
    const val INDEX_SETTINGS = 2
    const val INDEX_CALLS = 3
    const val INDEX_PROFILE = 4
    const val INDEX_FEED = 5
    const val INDEX_BALGRAM = 6
    const val INDEX_PLUGINS = 7
    const val INDEX_ARCHIVE = 8
    const val INDEX_SAVED = 9
    const val TOTAL_TAB_SLOTS = 10

    enum class BalgramMainTab(
        val id: String,
        val tabIndex: Int,
        val labelRes: Int,
        val isCustom: Boolean,
    ) {
        CHATS("chats", INDEX_CHATS, R.string.BalgramUiTabChats, false),
        CONTACTS("contacts", INDEX_CONTACTS, R.string.BalgramUiTabContacts, false),
        CALLS("calls", INDEX_CALLS, R.string.BalgramUiTabCalls, false),
        SETTINGS("settings", INDEX_SETTINGS, R.string.BalgramUiTabSettings, false),
        PROFILE("profile", INDEX_PROFILE, R.string.BalgramUiTabProfile, false),
        BALGRAM("balgram", INDEX_BALGRAM, R.string.BalgramUiTabBalgram, true),
        PLUGINS("plugins", INDEX_PLUGINS, R.string.BalgramUiTabPlugins, true),
        FEED("feed", INDEX_FEED, R.string.BalgramUiTabFeed, true),
        ARCHIVE("archive", INDEX_ARCHIVE, R.string.BalgramUiTabArchive, true),
        SAVED("saved", INDEX_SAVED, R.string.BalgramUiTabSaved, true);

        companion object {
            fun fromId(id: String): BalgramMainTab? = entries.firstOrNull { it.id == id }
            fun fromIndex(index: Int): BalgramMainTab? = entries.firstOrNull { it.tabIndex == index }
        }
    }

    @JvmStatic
    fun getSelectableTabs(): List<BalgramMainTab> {
        val supportedPlugins = PluginsController.isPluginEngineSupported()
        return BalgramMainTab.entries.filter { tab ->
            tab != BalgramMainTab.PLUGINS || supportedPlugins
        }
    }

    @JvmStatic
    fun getStockTabs(account: Int): List<BalgramMainTab> {
        val userConfig = UserConfig.getInstance(account)
        val result = ArrayList<BalgramMainTab>(4)
        result.add(BalgramMainTab.CHATS)
        if (showFeedTab) {
            result.add(BalgramMainTab.FEED)
        } else if (userConfig.showContactsTab) {
            result.add(BalgramMainTab.CONTACTS)
        }
        if (userConfig.showCallsTab) {
            result.add(BalgramMainTab.CALLS)
        } else {
            result.add(BalgramMainTab.SETTINGS)
        }
        result.add(BalgramMainTab.PROFILE)
        return result
    }

    @JvmStatic
    fun getActiveTabs(account: Int): List<BalgramMainTab> {
        if (!BalgramUiConfig.useCustomBottomTabs) {
            return getStockTabs(account)
        }
        val raw = BalgramUiConfig.customBottomTabsRaw
        val supportedPlugins = PluginsController.isPluginEngineSupported()
        val result = ArrayList<BalgramMainTab>(BalgramUiConfig.MAX_BOTTOM_TABS)
        result.add(BalgramMainTab.CHATS)
        if (raw.isNotEmpty()) {
            val parts = raw.split(",")
            for (part in parts) {
                if (result.size >= BalgramUiConfig.MAX_BOTTOM_TABS) break
                val tab = BalgramMainTab.fromId(part.trim()) ?: continue
                if (tab == BalgramMainTab.CHATS) continue
                if (tab == BalgramMainTab.PLUGINS && !supportedPlugins) continue
                if (!result.contains(tab)) {
                    result.add(tab)
                }
            }
        }
        return result
    }

    @JvmStatic
    fun getTabAtPosition(account: Int, position: Int): BalgramMainTab? {
        val tabs = getActiveTabs(account)
        return if (position in tabs.indices) tabs[position] else null
    }

    @JvmStatic
    fun getPositionForIndex(account: Int, tabIndex: Int): Int {
        val tabs = getActiveTabs(account)
        for (i in tabs.indices) {
            if (tabs[i].tabIndex == tabIndex) return i
        }
        return -1
    }

    @JvmStatic
    fun isTabVisible(account: Int, tabIndex: Int): Boolean {
        return getPositionForIndex(account, tabIndex) >= 0
    }

    @JvmStatic
    fun getActiveTabsCount(account: Int): Int {
        return getActiveTabs(account).size
    }

    @JvmStatic
    fun getTabOrderForView(account: Int): IntArray {
        val active = getActiveTabs(account)
        val result = ArrayList<Int>(TOTAL_TAB_SLOTS)
        for (tab in active) {
            result.add(tab.tabIndex)
        }
        for (tab in BalgramMainTab.entries) {
            if (!active.contains(tab)) {
                result.add(tab.tabIndex)
            }
        }
        return result.toIntArray()
    }

    @JvmStatic
    fun isSavedTabAtPosition(account: Int, position: Int): Boolean {
        return getTabAtPosition(account, position) == BalgramMainTab.SAVED
    }

    @JvmStatic
    fun saveCustomTabs(tabs: List<BalgramMainTab>, account: Int) {
        val ordered = ArrayList<BalgramMainTab>(BalgramUiConfig.MAX_BOTTOM_TABS)
        ordered.add(BalgramMainTab.CHATS)
        for (tab in BalgramMainTab.entries) {
            if (tab == BalgramMainTab.CHATS) continue
            if (ordered.size >= BalgramUiConfig.MAX_BOTTOM_TABS) break
            if (tabs.contains(tab)) {
                ordered.add(tab)
            }
        }
        val raw = ordered.joinToString(",") { it.id }
        BalgramUiConfig.setCustomBottomTabs(raw)
    }

    @JvmStatic
    fun disableTabInCustomConfig(tabIndex: Int, account: Int): Boolean {
        if (!BalgramUiConfig.useCustomBottomTabs) return false
        val target = BalgramMainTab.fromIndex(tabIndex) ?: return false
        if (target == BalgramMainTab.CHATS) return false
        val updated = getActiveTabs(account).filter { it != target }
        saveCustomTabs(updated, account)
        return true
    }

    private val mainTabFragments = WeakHashMap<BaseFragment, Boolean>()

    @JvmStatic
    fun isMainTabFragment(fragment: BaseFragment): Boolean {
        return mainTabFragments[fragment] == true
    }

    @JvmStatic
    fun createCustomTabFragment(tab: BalgramMainTab?, account: Int, hasMainTabs: Boolean): BaseFragment? {
        return when (tab) {
            BalgramMainTab.BALGRAM -> BalgramPreferencesActivity().apply {
                if (hasMainTabs) mainTabFragments[this] = true
            }
            BalgramMainTab.PLUGINS -> {
                if (PluginsController.isPluginEngineSupported()) {
                    PluginsActivity().apply {
                        if (hasMainTabs) mainTabFragments[this] = true
                    }
                } else {
                    null
                }
            }
            BalgramMainTab.ARCHIVE -> DialogsActivity(Bundle().apply {
                putInt("folderId", 1)
                putBoolean("hasMainTabs", hasMainTabs)
            })
            BalgramMainTab.SAVED -> org.telegram.ui.ChatActivity(Bundle().apply {
                putLong("user_id", UserConfig.getInstance(account).getClientUserId())
                putBoolean("hasMainTabs", hasMainTabs)
            })
            else -> null
        }
    }

    @JvmStatic
    fun handleSettingsTabLongPress(
        fragment: BaseFragment,
        anchor: View,
        defaultAction: Runnable,
        accountSelectorAction: Runnable,
    ): Boolean {
        when (BalgramUiConfig.settingsLongPressAction) {
            BalgramUiConfig.LONG_PRESS_BALGRAM -> {
                fragment.presentFragment(BalgramPreferencesActivity())
            }
            BalgramUiConfig.LONG_PRESS_GHOST -> {
                val enable = !GhostModeConfig.isActive()
                GhostModeConfig.setAllGhostOptions(enable)
                val msg = BalgramStrings.get(
                    if (enable) R.string.BalgramUiGhostToggledOn else R.string.BalgramUiGhostToggledOff
                )
                BulletinFactory.of(fragment)
                    .createSimpleBulletin(R.drawable.balgram_ghost, msg)
                    .show()
            }
            BalgramUiConfig.LONG_PRESS_BYPASS -> {
                fragment.presentFragment(TgWsProxyPreferencesActivity())
            }
            BalgramUiConfig.LONG_PRESS_ACCOUNT -> {
                accountSelectorAction.run()
            }
            else -> {
                defaultAction.run()
            }
        }
        return true
    }

    @JvmStatic
    fun isBottomBarHidden(): Boolean = hidden()

    @JvmStatic
    fun setBottomBarHidden(hide: Boolean) {
        val current = getMode()
        if (hide) {
            if (current != HIDE) {
                BalgramUiConfig.previousVisibleNavBarMode = current
            }
            exteraPreferences.edit { putInt("bottomNavigationBarMode", HIDE) }
            setMode(HIDE)
            ensureSettingsVisibility()
        } else {
            val restore = BalgramUiConfig.previousVisibleNavBarMode
            exteraPreferences.edit { putInt("bottomNavigationBarMode", restore) }
            setMode(restore)
            ensureSettingsVisibility()
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged)
    }

    @JvmStatic
    fun appendDialogsMenuItems(
        io: ItemOptions,
        fragment: BaseFragment,
        currentAccount: Int,
        openArchive: Runnable?,
    ) {
        val showBalgram = BalgramUiConfig.dialogsMenuBalgram
        val showBypass = BalgramUiConfig.dialogsMenuBypass
        val showGhost = BalgramUiConfig.dialogsMenuGhost
        val showArchive = BalgramUiConfig.dialogsMenuArchive && ChatUtils.getInstance(currentAccount).hasArchivedChats()
        val showMarkAllRead = BalgramUiConfig.dialogsMenuMarkAllRead
        if (!showBalgram && !showBypass && !showGhost && !showArchive && !showMarkAllRead) {
            return
        }

        io.addGap()

        if (showBalgram) {
            io.add(R.drawable.balgram_logo, BalgramStrings.get(R.string.BalgramUiMenuItemBalgram)) {
                fragment.presentFragment(BalgramPreferencesActivity())
            }
        }
        if (showBypass) {
            io.add(R.drawable.outline_shield_check, BalgramStrings.get(R.string.BalgramUiMenuItemBypass)) {
                fragment.presentFragment(TgWsProxyPreferencesActivity())
            }
        }
        if (showGhost) {
            val ghostActive = GhostModeConfig.isActive()
            val state = BalgramStrings.get(if (ghostActive) R.string.BalgramUiStateOn else R.string.BalgramUiStateOff)
            io.add(R.drawable.balgram_ghost, "${BalgramStrings.get(R.string.BalgramUiMenuItemGhost)} ($state)") {
                val enable = !GhostModeConfig.isActive()
                GhostModeConfig.setAllGhostOptions(enable)
                val msg = BalgramStrings.get(
                    if (enable) R.string.BalgramUiGhostToggledOn else R.string.BalgramUiGhostToggledOff
                )
                BulletinFactory.of(fragment)
                    .createSimpleBulletin(R.drawable.balgram_ghost, msg)
                    .show()
            }
        }
        if (showArchive) {
            io.add(R.drawable.msg_archive, BalgramStrings.get(R.string.BalgramUiMenuItemArchive)) {
                if (openArchive != null) {
                    openArchive.run()
                } else {
                    val args = Bundle().apply { putInt("folderId", 1) }
                    fragment.presentFragment(DialogsActivity(args))
                }
            }
        }
        if (showMarkAllRead) {
            io.add(R.drawable.msg_markread, BalgramStrings.get(R.string.BalgramUiMenuItemMarkAllRead)) {
                showMarkAllReadConfirmDialog(fragment, currentAccount)
            }
        }
    }

    @JvmStatic
    fun showMarkAllReadConfirmDialog(fragment: BaseFragment, currentAccount: Int) {
        val ctx = fragment.parentActivity ?: fragment.context ?: return
        val builder = AlertDialog.Builder(ctx, fragment.resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramUiMarkAllReadConfirmTitle))
        builder.setMessage(BalgramStrings.get(R.string.BalgramUiMarkAllReadConfirmText))
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        builder.setPositiveButton(BalgramStrings.get(R.string.BalgramUiMarkAllReadAction)) { _, _ ->
            MessagesStorage.getInstance(currentAccount).readAllDialogs(0)
        }
        val dialog = builder.create()
        fragment.showDialog(dialog)
        (dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)?.setTextColor(
            Theme.getColor(Theme.key_text_RedBold, fragment.resourceProvider)
        )
    }

    @JvmStatic
    fun adjustChatTabWindowInsets(hasMainTabs: Boolean, isSavedTab: Boolean, insets: WindowInsetsCompat?): WindowInsetsCompat? {
        if (!hasMainTabs || !isSavedTab || insets == null || !visible()) {
            return insets
        }
        if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
            return insets
        }
        val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
        val extraBottom = AndroidUtilities.dp(MainTabsUiHelper.getTabsViewHeightDp().toFloat())
        val updated = Insets.of(nav.left, nav.top, nav.right, nav.bottom + extraBottom)
        return WindowInsetsCompat.Builder(insets)
            .setInsets(WindowInsetsCompat.Type.navigationBars(), updated)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), updated)
            .build()
    }

    @JvmStatic
    fun shouldHideAiEditor(): Boolean = BalgramUiConfig.hideAiEditor

    @JvmStatic
    fun shouldHideAiSummaries(): Boolean = BalgramUiConfig.hideAiSummaries

    @JvmStatic
    fun shouldHideAiInstantViewSummaries(): Boolean = BalgramUiConfig.hideAiInstantViewSummaries

    @JvmStatic
    fun shouldHideEmojiStatuses(): Boolean = BalgramUiConfig.hideEmojiStatuses

    @JvmStatic
    fun shouldDisableAnimatedAvatars(): Boolean = BalgramUiConfig.disableAnimatedAvatars

    @JvmStatic
    fun shouldHideStarReaction(): Boolean = BalgramUiConfig.hideStarReaction

    @JvmStatic
    fun shouldDisableStickerEffects(): Boolean = BalgramUiConfig.disableStickerEffects

    @JvmStatic
    fun shouldHideBoostCounter(): Boolean = BalgramUiConfig.hideBoostCounter || BalgramUiConfig.hidePremiumAndStars

    @JvmStatic
    fun shouldHidePremium(): Boolean = BalgramUiConfig.hidePremiumAndStars

    @JvmStatic
    fun shouldHideCallButtons(): Boolean = BalgramUiConfig.hideCallButtons

    @JvmStatic
    fun shouldHideGiftButtons(): Boolean = BalgramUiConfig.hideGiftButtons

    @JvmStatic
    fun shouldHideSimilarChannels(): Boolean = BalgramUiConfig.hideSimilarChannels

    @JvmStatic
    fun shouldHideEmptyGroupStickers(): Boolean = BalgramUiConfig.hideEmptyGroupStickers

    @JvmStatic
    fun shouldHideSettingsAskQuestion(): Boolean = BalgramUiConfig.hideSettingsAskQuestion

    @JvmStatic
    fun shouldHideSettingsFaq(): Boolean = BalgramUiConfig.hideSettingsFaq

    @JvmStatic
    fun shouldHideSettingsFeatures(): Boolean = BalgramUiConfig.hideSettingsFeatures

    @JvmStatic
    fun shouldHideSettingsPrivacyPolicy(): Boolean = BalgramUiConfig.hideSettingsPrivacyPolicy

    @JvmStatic
    fun shouldHideAllSettingsHelp(): Boolean =
        BalgramUiConfig.hideSettingsAskQuestion &&
            BalgramUiConfig.hideSettingsFaq &&
            BalgramUiConfig.hideSettingsFeatures &&
            BalgramUiConfig.hideSettingsPrivacyPolicy

    @JvmStatic
    fun shouldHideProfileHelpHeader(): Boolean =
        BalgramUiConfig.hideSettingsAskQuestion && BalgramUiConfig.hideSettingsPrivacyPolicy
}
