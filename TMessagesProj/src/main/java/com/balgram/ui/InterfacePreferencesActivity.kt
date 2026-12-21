package com.balgram.ui

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.balgram.badges.BalgramBadgesConfig
import com.balgram.badges.BalgramBadgesController
import com.balgram.ui.animations.BalgramCurveEditorActivity
import com.balgram.ui.animations.BalgramTransitionStyle
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.disableGreetingSticker
import com.exteragram.messenger.hideAllChats
import com.exteragram.messenger.hideArchiveFolder
import com.exteragram.messenger.hideDialogsSearchBar
import com.exteragram.messenger.hideFloatingButton
import com.exteragram.messenger.hideNavigationBarLabels
import com.exteragram.messenger.hideStories
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import com.exteragram.messenger.telegramAiEditor
import com.exteragram.messenger.telegramAiInstantViewSummaries
import com.exteragram.messenger.telegramAiSummaries
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Cells.CheckBoxCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class InterfacePreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val REQUEST_CODE_PICK_FONT = 7419
    }

    enum class Item {
        EMERALD_THEME,
        FONT_MODE,
        FONT_RESET,

        ANIM_SPEED,
        ANIM_TRANSITION_STYLE,
        ANIM_CURVE_EDITOR,
        ANIM_SPRING,
        ANIM_SMOOTH_SCROLL,
        ANIM_DISABLE_BG,
        ANIM_DISABLE_REACTIONS,
        ANIM_DISABLE_HEAVY_PREMIUM,
        ANIM_RESET,

        BOTTOM_TABS,
        SETTINGS_LONG_PRESS,
        HIDE_TAB_LABELS,
        HIDE_BOTTOM_BAR,

        DIALOGS_MENU,
        HIDE_STORIES,
        HIDE_SEARCH_BAR,
        HIDE_FAB,
        HIDE_ALL_CHATS,
        HIDE_ARCHIVE,

        HIDE_GREETING_STICKER,
        HIDE_EMPTY_GROUP_STICKERS,
        HIDE_CALLS,
        HIDE_GIFTS,
        HIDE_SIMILAR_CHANNELS,
        SHOW_BALGRAM_BADGES,

        HIDE_AI,
        HIDE_AI_EDITOR,
        HIDE_AI_SUMMARIES,
        HIDE_AI_IV_SUMMARIES,

        PREMIUM_ELEMENTS,
        HIDE_EMOJI_STATUSES,
        DISABLE_ANIMATED_AVATARS,
        HIDE_STAR_REACTION,
        DISABLE_STICKER_EFFECTS,
        HIDE_BOOST_COUNTER,

        HIDE_BADGES,
        HIDE_EXTERA_BADGES,
        HIDE_BALGRAM_BADGES,

        HIDE_PREMIUM,
        HIDE_SETTINGS_ITEMS;

        val id: Int = ordinal + 1
    }

    private val aiGroup by lazy {
        SwitchGroup(
            fragment = this,
            id = Item.HIDE_AI.id,
            title = BalgramStrings.get(R.string.BalgramUiHideAiGroup),
            searchable = false,
        ).apply {
            onChanged {
                parentLayout?.rebuildFragments(0)
            }
            add(
                enum = Item.HIDE_AI_EDITOR,
                textRes = 0,
                getter = { BalgramUiConfig.hideAiEditor },
                setter = {
                    BalgramUiConfig.hideAiEditor = it
                    telegramAiEditor = !it
                },
                text = BalgramStrings.get(R.string.BalgramUiAiEditor),
            )
            add(
                enum = Item.HIDE_AI_SUMMARIES,
                textRes = 0,
                getter = { BalgramUiConfig.hideAiSummaries },
                setter = {
                    BalgramUiConfig.hideAiSummaries = it
                    telegramAiSummaries = !it
                },
                text = BalgramStrings.get(R.string.BalgramUiAiSummaries),
            )
            add(
                enum = Item.HIDE_AI_IV_SUMMARIES,
                textRes = 0,
                getter = { BalgramUiConfig.hideAiInstantViewSummaries },
                setter = {
                    BalgramUiConfig.hideAiInstantViewSummaries = it
                    telegramAiInstantViewSummaries = !it
                },
                text = BalgramStrings.get(R.string.BalgramUiAiInstantViewSummaries),
            )
        }
    }

    private val premiumElementsGroup by lazy {
        SwitchGroup(
            fragment = this,
            id = Item.PREMIUM_ELEMENTS.id,
            title = BalgramStrings.get(R.string.BalgramUiPremiumElements),
            searchable = false,
        ).apply {
            onChanged {
                notificationCenter.postNotificationName(NotificationCenter.mainUserInfoChanged)
                parentLayout?.rebuildFragments(0)
            }
            add(
                enum = Item.HIDE_EMOJI_STATUSES,
                textRes = 0,
                getter = { BalgramUiConfig.hideEmojiStatuses },
                setter = { BalgramUiConfig.hideEmojiStatuses = it },
                text = BalgramStrings.get(R.string.BalgramUiHideEmojiStatuses),
            )
            add(
                enum = Item.DISABLE_ANIMATED_AVATARS,
                textRes = 0,
                getter = { BalgramUiConfig.disableAnimatedAvatars },
                setter = { BalgramUiConfig.disableAnimatedAvatars = it },
                text = BalgramStrings.get(R.string.BalgramUiDisableAnimatedAvatars),
            )
            add(
                enum = Item.HIDE_STAR_REACTION,
                textRes = 0,
                getter = { BalgramUiConfig.hideStarReaction },
                setter = { BalgramUiConfig.hideStarReaction = it },
                text = BalgramStrings.get(R.string.BalgramUiHideStarReaction),
            )
            add(
                enum = Item.DISABLE_STICKER_EFFECTS,
                textRes = 0,
                getter = { BalgramUiConfig.disableStickerEffects },
                setter = { BalgramUiConfig.disableStickerEffects = it },
                text = BalgramStrings.get(R.string.BalgramUiDisableStickerEffects),
            )
            add(
                enum = Item.HIDE_BOOST_COUNTER,
                textRes = 0,
                getter = { BalgramUiConfig.hideBoostCounter },
                setter = { BalgramUiConfig.hideBoostCounter = it },
                text = BalgramStrings.get(R.string.BalgramUiHideBoostCounter),
            )
        }
    }

    private val badgesGroup by lazy {
        SwitchGroup(
            fragment = this,
            id = Item.HIDE_BADGES.id,
            title = BalgramStrings.get(R.string.BalgramUiHideBadgesGroup),
            searchable = false,
        ).apply {
            onChanged {
                BalgramBadgesController.notifyBadgesChanged()
                notificationCenter.postNotificationName(NotificationCenter.mainUserInfoChanged)
                parentLayout?.rebuildFragments(0)
            }
            add(
                enum = Item.HIDE_EXTERA_BADGES,
                textRes = 0,
                getter = { BalgramUiConfig.hideExteraBadges },
                setter = { BalgramUiConfig.hideExteraBadges = it },
                text = BalgramStrings.get(R.string.BalgramUiHideExteraBadges),
            )
            add(
                enum = Item.HIDE_BALGRAM_BADGES,
                textRes = 0,
                getter = { BalgramUiConfig.hideBalgramBadges || !BalgramBadgesConfig.enabled },
                setter = {
                    BalgramUiConfig.hideBalgramBadges = it
                    BalgramBadgesConfig.enabled = !it
                },
                text = BalgramStrings.get(R.string.BalgramUiHideBalgramBadges),
            )
        }
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramInterface)

    override fun createView(context: android.content.Context): View {
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        return view
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        // Category 0: Theme & Fonts
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramThemeCat)))
        items.add(
            uButton(
                Item.EMERALD_THEME.id,
                BalgramStrings.get(R.string.BalgramEmeraldTheme),
                subtext = BalgramStrings.get(R.string.BalgramEmeraldThemeSub),
                icon = R.drawable.msg_theme,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramFontsCat)))
        val fontMode = BalgramFontManager.getFontMode()
        val customFontName = BalgramFontManager.getCustomFontName()
        val fontSubtext = if (fontMode == BalgramFontManager.MODE_CUSTOM && customFontName.isNotEmpty()) {
            String.format(BalgramStrings.get(R.string.BalgramFontCustomLoaded), customFontName)
        } else {
            null
        }
        items.add(
            uButton(
                Item.FONT_MODE.id,
                BalgramStrings.get(R.string.BalgramFontMode),
                subtext = fontSubtext,
                value = getFontModeLabel(fontMode),
                icon = R.drawable.msg_edit,
            )
        )
        if (BalgramFontManager.isCustomFontActive()) {
            items.add(
                uButton(
                    Item.FONT_RESET.id,
                    BalgramStrings.get(R.string.BalgramFontReset),
                    subtext = BalgramStrings.get(R.string.BalgramFontResetSub),
                    icon = R.drawable.msg_reset,
                )
            )
        }
        items.add(UItem.asShadow(null))

        // Category: Animations
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramAnimCat)))
        items.add(
            uButton(
                Item.ANIM_SPEED.id,
                BalgramStrings.get(R.string.BalgramAnimSpeed),
                value = getAnimSpeedLabel(BalgramAnimationsConfig.speedScale),
                icon = R.drawable.msg_speed,
            )
        )
        items.add(
            UItem.asSlideView(
                Item.ANIM_SPEED.id + 1000,
                arrayOf("0.5x", "0.75x", "1.0x", "1.25x", "1.5x"),
                BalgramAnimationsConfig.speedIndex(),
            ) { index ->
                if (index in BalgramAnimationsConfig.SPEED_PRESETS.indices) {
                    BalgramAnimationsConfig.speedScale = BalgramAnimationsConfig.SPEED_PRESETS[index]
                    listView.adapter?.update(false)
                }
            }
        )
        items.add(
            uButton(
                Item.ANIM_TRANSITION_STYLE.id,
                BalgramStrings.get(R.string.BalgramAnimTransitionStyle),
                value = BalgramAnimationsConfig.transitionStyle.label(),
                icon = R.drawable.msg_customize,
            )
        )
        items.add(
            uButton(
                Item.ANIM_CURVE_EDITOR.id,
                BalgramStrings.get(R.string.BalgramCurveEditorItem),
                subtext = BalgramStrings.get(R.string.BalgramCurveEditorItemSub),
                value = "${BalgramAnimationsConfig.curvePreset.label()} · ${BalgramAnimationsConfig.curveMode.label()}",
                icon = R.drawable.msg_stats,
            )
        )
        items.add(
            uCheck(
                Item.ANIM_SPRING.id,
                BalgramStrings.get(R.string.BalgramAnimSpring),
                BalgramAnimationsConfig.springPhysicsEnabled,
                subtext = BalgramStrings.get(R.string.BalgramAnimSpringSub),
            )
        )
        items.add(
            uCheck(
                Item.ANIM_SMOOTH_SCROLL.id,
                BalgramStrings.get(R.string.BalgramAnimSmoothScroll),
                BalgramAnimationsConfig.smoothListScroll,
                subtext = BalgramStrings.get(R.string.BalgramAnimSmoothScrollSub),
            )
        )
        items.add(
            uCheck(
                Item.ANIM_DISABLE_BG.id,
                BalgramStrings.get(R.string.BalgramAnimDisableChatBg),
                BalgramAnimationsConfig.disableChatBackgroundAnim,
                subtext = BalgramStrings.get(R.string.BalgramAnimDisableChatBgSub),
            )
        )
        items.add(
            uCheck(
                Item.ANIM_DISABLE_REACTIONS.id,
                BalgramStrings.get(R.string.BalgramAnimDisableReactions),
                BalgramAnimationsConfig.disableReactionAnim,
                subtext = BalgramStrings.get(R.string.BalgramAnimDisableReactionsSub),
            )
        )
        items.add(
            uCheck(
                Item.ANIM_DISABLE_HEAVY_PREMIUM.id,
                BalgramStrings.get(R.string.BalgramAnimDisableHeavyPremium),
                BalgramAnimationsConfig.disableHeavyPremiumEffects,
                subtext = BalgramStrings.get(R.string.BalgramAnimDisableHeavyPremiumSub),
            )
        )
        items.add(
            uButton(
                Item.ANIM_RESET.id,
                BalgramStrings.get(R.string.BalgramAnimReset),
                icon = R.drawable.msg_reset,
                red = true,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramAnimInfo)))

        // Category 1: Bottom navigation bar
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramUiCatBottomBar)))
        items.add(
            uButton(
                Item.BOTTOM_TABS.id,
                BalgramStrings.get(R.string.BalgramUiBottomTabs),
                value = "${BalgramUiController.getActiveTabsCount(currentAccount)} / ${BalgramUiConfig.MAX_BOTTOM_TABS}",
            )
        )
        items.add(
            uButton(
                Item.SETTINGS_LONG_PRESS.id,
                BalgramStrings.get(R.string.BalgramUiSettingsLongPress),
                value = getLongPressLabel(BalgramUiConfig.settingsLongPressAction),
            )
        )
        items.add(
            uCheck(
                Item.HIDE_TAB_LABELS.id,
                BalgramStrings.get(R.string.BalgramUiHideTabLabels),
                hideNavigationBarLabels,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_BOTTOM_BAR.id,
                BalgramStrings.get(R.string.BalgramUiHideBottomBar),
                BalgramUiController.isBottomBarHidden(),
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramUiBottomBarInfo)))

        // Category 2: Chat list and header
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramUiCatDialogs)))
        items.add(
            uButton(
                Item.DIALOGS_MENU.id,
                BalgramStrings.get(R.string.BalgramUiDialogsMenu),
                value = buildDialogsMenuSummary(),
            )
        )
        items.add(
            uCheck(
                Item.HIDE_STORIES.id,
                BalgramStrings.get(R.string.BalgramUiHideStories),
                hideStories,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_SEARCH_BAR.id,
                BalgramStrings.get(R.string.BalgramUiHideSearchBar),
                hideDialogsSearchBar,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_FAB.id,
                BalgramStrings.get(R.string.BalgramUiHideFab),
                hideFloatingButton,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_ALL_CHATS.id,
                BalgramStrings.get(R.string.BalgramUiHideAllChats),
                hideAllChats,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_ARCHIVE.id,
                BalgramStrings.get(R.string.BalgramUiHideArchive),
                hideArchiveFolder,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramUiDialogsMenuHint)))

        // Category 3: Chats and profiles
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramUiCatChats)))
        items.add(
            uCheck(
                Item.HIDE_GREETING_STICKER.id,
                BalgramStrings.get(R.string.BalgramUiHideGreetingSticker),
                disableGreetingSticker,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_EMPTY_GROUP_STICKERS.id,
                BalgramStrings.get(R.string.BalgramUiHideEmptyGroupStickers),
                BalgramUiConfig.hideEmptyGroupStickers,
                subtext = BalgramStrings.get(R.string.BalgramUiHideEmptyGroupStickersSub),
            )
        )
        items.add(
            uCheck(
                Item.HIDE_CALLS.id,
                BalgramStrings.get(R.string.BalgramUiHideCalls),
                BalgramUiConfig.hideCallButtons,
                subtext = BalgramStrings.get(R.string.BalgramUiHideCallsSub),
            )
        )
        items.add(
            uCheck(
                Item.HIDE_GIFTS.id,
                BalgramStrings.get(R.string.BalgramUiHideGifts),
                BalgramUiConfig.hideGiftButtons,
                subtext = BalgramStrings.get(R.string.BalgramUiHideGiftsSub),
            )
        )
        items.add(
            uCheck(
                Item.HIDE_SIMILAR_CHANNELS.id,
                BalgramStrings.get(R.string.BalgramUiHideSimilarChannels),
                BalgramUiConfig.hideSimilarChannels,
            )
        )
        items.add(
            uCheck(
                Item.SHOW_BALGRAM_BADGES.id,
                BalgramStrings.get(R.string.BalgramBadgesToggle),
                BalgramBadgesConfig.enabled && !BalgramUiConfig.hideBalgramBadges,
                subtext = BalgramStrings.get(R.string.BalgramBadgesToggleSub),
            )
        )
        items.add(UItem.asShadow(null))

        // Category 4: AI, Premium and extra items
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramUiCatClutter)))
        aiGroup.fill(items)
        premiumElementsGroup.fill(items)
        badgesGroup.fill(items)
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramUiHideSettingsSectionsHeader)))
        items.add(
            uCheck(
                Item.HIDE_PREMIUM.id,
                BalgramStrings.get(R.string.BalgramUiHidePremiumAndStars),
                BalgramUiConfig.hidePremiumAndStars,
                subtext = BalgramStrings.get(R.string.BalgramUiHidePremiumAndStarsSub),
            )
        )
        items.add(
            uButton(
                Item.HIDE_SETTINGS_ITEMS.id,
                BalgramStrings.get(R.string.BalgramUiHideSettingsItems),
                subtext = BalgramStrings.get(R.string.BalgramUiHideSettingsItemsSub),
                value = buildHiddenSettingsSummary(),
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramUiClutterInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        when (Item.entries[item.id - 1]) {
            Item.EMERALD_THEME -> {
                if (BalgramTheme.applyEmeraldTheme()) {
                    BulletinFactory.of(this)
                        .createSimpleBulletin(R.drawable.msg_theme, BalgramStrings.get(R.string.BalgramEmeraldThemeApplied))
                        .show()
                    parentLayout?.rebuildAllFragmentViews(false, false)
                }
            }
            Item.FONT_MODE -> showFontModeDialog(item)
            Item.FONT_RESET -> {
                BalgramFontManager.resetCustomFont()
                listView.adapter?.update(true)
                showRestartForFontDialog()
            }
            Item.ANIM_SPEED -> showAnimSpeedDialog(item)
            Item.ANIM_TRANSITION_STYLE -> showTransitionStyleDialog(item)
            Item.ANIM_CURVE_EDITOR -> presentFragment(BalgramCurveEditorActivity())
            Item.ANIM_SPRING -> {
                toggleBooleanSettingAndRefresh(item) { BalgramAnimationsConfig.springPhysicsEnabled = it }
            }
            Item.ANIM_SMOOTH_SCROLL -> {
                toggleBooleanSettingAndRefresh(item) { BalgramAnimationsConfig.smoothListScroll = it }
            }
            Item.ANIM_DISABLE_BG -> {
                toggleBooleanSettingAndRefresh(item) { BalgramAnimationsConfig.disableChatBackgroundAnim = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.ANIM_DISABLE_REACTIONS -> {
                toggleBooleanSettingAndRefresh(item) { BalgramAnimationsConfig.disableReactionAnim = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.ANIM_DISABLE_HEAVY_PREMIUM -> {
                toggleBooleanSettingAndRefresh(item) { BalgramAnimationsConfig.disableHeavyPremiumEffects = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.ANIM_RESET -> {
                BalgramAnimationsConfig.resetAll()
                listView.adapter?.update(true)
                BulletinFactory.of(this)
                    .createSimpleBulletin(R.drawable.msg_reset, BalgramStrings.get(R.string.BalgramAnimResetDone))
                    .show()
                parentLayout?.rebuildFragments(0)
            }
            Item.BOTTOM_TABS -> showBottomTabsDialog()
            Item.SETTINGS_LONG_PRESS -> showSettingsLongPressDialog(item)
            Item.HIDE_TAB_LABELS -> {
                toggleBooleanSettingAndRefresh(item) { hideNavigationBarLabels = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_BOTTOM_BAR -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiController.setBottomBarHidden(it) }
                parentLayout?.rebuildFragments(0)
            }

            Item.DIALOGS_MENU -> showDialogsMenuDialog()
            Item.HIDE_STORIES -> {
                toggleBooleanSettingAndRefresh(item) { hideStories = it }
                notificationCenter.postNotificationName(NotificationCenter.storiesEnabledUpdate)
            }
            Item.HIDE_SEARCH_BAR -> {
                toggleBooleanSettingAndRefresh(item) { hideDialogsSearchBar = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_FAB -> {
                toggleBooleanSettingAndRefresh(item) { hideFloatingButton = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_ALL_CHATS -> {
                toggleBooleanSettingAndRefresh(item) { hideAllChats = it }
                notificationCenter.postNotificationName(NotificationCenter.dialogFiltersUpdated)
                notificationCenter.postNotificationName(NotificationCenter.mainUserInfoChanged)
            }
            Item.HIDE_ARCHIVE -> {
                toggleBooleanSettingAndRefresh(item) { hideArchiveFolder = it }
                MessagesController.getInstance(currentAccount).checkArchiveFolder()
            }

            Item.HIDE_GREETING_STICKER -> {
                toggleBooleanSettingAndRefresh(item) { disableGreetingSticker = it }
            }
            Item.HIDE_EMPTY_GROUP_STICKERS -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiConfig.hideEmptyGroupStickers = it }
            }
            Item.HIDE_CALLS -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiConfig.hideCallButtons = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_GIFTS -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiConfig.hideGiftButtons = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_SIMILAR_CHANNELS -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiConfig.hideSimilarChannels = it }
                parentLayout?.rebuildFragments(0)
            }
            Item.SHOW_BALGRAM_BADGES -> {
                toggleBooleanSettingAndRefresh(item) {
                    BalgramBadgesConfig.enabled = it
                    BalgramUiConfig.hideBalgramBadges = !it
                }
                BalgramBadgesController.notifyBadgesChanged()
                listView.adapter?.update(true)
                parentLayout?.rebuildFragments(0)
            }

            Item.HIDE_AI,
            Item.HIDE_AI_EDITOR,
            Item.HIDE_AI_SUMMARIES,
            Item.HIDE_AI_IV_SUMMARIES -> aiGroup.onClick(item)

            Item.PREMIUM_ELEMENTS,
            Item.HIDE_EMOJI_STATUSES,
            Item.DISABLE_ANIMATED_AVATARS,
            Item.HIDE_STAR_REACTION,
            Item.DISABLE_STICKER_EFFECTS,
            Item.HIDE_BOOST_COUNTER -> premiumElementsGroup.onClick(item)

            Item.HIDE_BADGES,
            Item.HIDE_EXTERA_BADGES,
            Item.HIDE_BALGRAM_BADGES -> badgesGroup.onClick(item)

            Item.HIDE_PREMIUM -> {
                toggleBooleanSettingAndRefresh(item) { BalgramUiConfig.hidePremiumAndStars = it }
                notificationCenter.postNotificationName(NotificationCenter.mainUserInfoChanged)
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_SETTINGS_ITEMS -> showHiddenSettingsItemsDialog()
        }
    }

    private fun showBottomTabsDialog() {
        val ctx = context ?: return
        val selectable = BalgramUiController.getSelectableTabs()
        val selected = LinkedHashSet(BalgramUiController.getActiveTabs(currentAccount))

        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4f), 0, dp(4f))
        }

        for ((index, tab) in selectable.withIndex()) {
            val cell = CheckBoxCell(ctx, 1, resourceProvider).apply {
                setText(
                    BalgramStrings.get(tab.labelRes),
                    "",
                    selected.contains(tab),
                    index != selectable.lastIndex,
                )
                setPadding(dp(20f), 0, dp(20f), 0)
                if (tab == BalgramUiController.BalgramMainTab.CHATS) {
                    isEnabled = false
                    alpha = 0.6f
                }
                setOnClickListener {
                    if (tab == BalgramUiController.BalgramMainTab.CHATS) {
                        BulletinFactory.of(this@InterfacePreferencesActivity)
                            .createErrorBulletin(BalgramStrings.get(R.string.BalgramUiBottomTabsChatsRequired))
                            .show()
                        return@setOnClickListener
                    }
                    if (selected.contains(tab)) {
                        selected.remove(tab)
                        setChecked(false, true)
                    } else {
                        if (selected.size >= BalgramUiConfig.MAX_BOTTOM_TABS) {
                            BulletinFactory.of(this@InterfacePreferencesActivity)
                                .createErrorBulletin(BalgramStrings.get(R.string.BalgramUiBottomTabsLimit))
                                .show()
                            return@setOnClickListener
                        }
                        selected.add(tab)
                        setChecked(true, true)
                    }
                }
            }
            listContainer.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48))
        }

        val scrollView = ScrollView(ctx).apply {
            addView(listContainer)
        }

        val builder = AlertDialog.Builder(ctx, resourceProvider).apply {
            setTitle(BalgramStrings.get(R.string.BalgramUiBottomTabs))
            setMessage(BalgramStrings.get(R.string.BalgramUiBottomTabsInfo))
            setView(scrollView)
            setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
            setPositiveButton(BalgramStrings.get(R.string.BalgramUiApply)) { _, _ ->
                BalgramUiController.saveCustomTabs(selected.toList(), currentAccount)
                listView.adapter?.update(true)
                parentLayout?.rebuildFragments(0)
            }
        }
        showDialog(builder.create())
    }

    private fun showSettingsLongPressDialog(item: UItem) {
        val options = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramUiLongPressDefault),
            BalgramStrings.get(R.string.BalgramUiLongPressBalgram),
            BalgramStrings.get(R.string.BalgramUiLongPressGhost),
            BalgramStrings.get(R.string.BalgramUiLongPressBypass),
            BalgramStrings.get(R.string.BalgramUiLongPressAccount),
        )
        showListDialog(
            item,
            options,
            BalgramStrings.get(R.string.BalgramUiSettingsLongPress),
            BalgramUiConfig.settingsLongPressAction,
        ) { selected ->
            BalgramUiConfig.settingsLongPressAction = selected
            listView.adapter?.update(true)
        }
    }

    private fun showDialogsMenuDialog() {
        val labels = arrayOf(
            BalgramStrings.get(R.string.BalgramUiMenuItemBalgram),
            BalgramStrings.get(R.string.BalgramUiMenuItemBypass),
            BalgramStrings.get(R.string.BalgramUiMenuItemGhost),
            BalgramStrings.get(R.string.BalgramUiMenuItemArchive),
            BalgramStrings.get(R.string.BalgramUiMenuItemMarkAllRead),
        )
        val states = booleanArrayOf(
            BalgramUiConfig.dialogsMenuBalgram,
            BalgramUiConfig.dialogsMenuBypass,
            BalgramUiConfig.dialogsMenuGhost,
            BalgramUiConfig.dialogsMenuArchive,
            BalgramUiConfig.dialogsMenuMarkAllRead,
        )
        showMultiCheckDialog(BalgramStrings.get(R.string.BalgramUiDialogsMenu), labels, states) { updated ->
            BalgramUiConfig.dialogsMenuBalgram = updated[0]
            BalgramUiConfig.dialogsMenuBypass = updated[1]
            BalgramUiConfig.dialogsMenuGhost = updated[2]
            BalgramUiConfig.dialogsMenuArchive = updated[3]
            BalgramUiConfig.dialogsMenuMarkAllRead = updated[4]
            listView.adapter?.update(true)
        }
    }

    private fun showHiddenSettingsItemsDialog() {
        val labels = arrayOf(
            BalgramStrings.get(R.string.BalgramUiSettingsAskQuestion),
            BalgramStrings.get(R.string.BalgramUiSettingsFaq),
            BalgramStrings.get(R.string.BalgramUiSettingsFeatures),
            BalgramStrings.get(R.string.BalgramUiSettingsPolicy),
        )
        val states = booleanArrayOf(
            BalgramUiConfig.hideSettingsAskQuestion,
            BalgramUiConfig.hideSettingsFaq,
            BalgramUiConfig.hideSettingsFeatures,
            BalgramUiConfig.hideSettingsPrivacyPolicy,
        )
        showMultiCheckDialog(BalgramStrings.get(R.string.BalgramUiHideSettingsItems), labels, states) { updated ->
            BalgramUiConfig.hideSettingsAskQuestion = updated[0]
            BalgramUiConfig.hideSettingsFaq = updated[1]
            BalgramUiConfig.hideSettingsFeatures = updated[2]
            BalgramUiConfig.hideSettingsPrivacyPolicy = updated[3]
            listView.adapter?.update(true)
            parentLayout?.rebuildFragments(0)
        }
    }

    private fun showMultiCheckDialog(
        title: String,
        labels: Array<String>,
        states: BooleanArray,
        onApply: (BooleanArray) -> Unit,
    ) {
        val ctx = context ?: return
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4f), 0, dp(4f))
        }
        val copy = states.copyOf()
        for (i in labels.indices) {
            val cell = CheckBoxCell(ctx, 1, resourceProvider).apply {
                setText(labels[i], "", copy[i], i != labels.lastIndex)
                setPadding(dp(20f), 0, dp(20f), 0)
                setOnClickListener {
                    copy[i] = !copy[i]
                    setChecked(copy[i], true)
                }
            }
            container.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48))
        }
        val scroll = ScrollView(ctx).apply {
            addView(container)
        }
        val builder = AlertDialog.Builder(ctx, resourceProvider).apply {
            setTitle(title)
            setView(scroll)
            setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
            setPositiveButton(BalgramStrings.get(R.string.BalgramUiApply)) { _, _ ->
                onApply(copy)
            }
        }
        showDialog(builder.create())
    }

    private fun showFontModeDialog(item: UItem) {
        val options = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramFontDefault),
            BalgramStrings.get(R.string.BalgramFontSystem),
            BalgramStrings.get(R.string.BalgramFontCustom),
        )
        val currentMode = BalgramFontManager.getFontMode()
        showListDialog(
            item,
            options,
            BalgramStrings.get(R.string.BalgramFontMode),
            currentMode,
        ) { selected ->
            when (selected) {
                BalgramFontManager.MODE_TELEGRAM_DEFAULT,
                BalgramFontManager.MODE_SYSTEM -> {
                    if (selected != currentMode) {
                        BalgramFontManager.setMode(selected)
                        listView.adapter?.update(true)
                        showRestartForFontDialog()
                    }
                }
                BalgramFontManager.MODE_CUSTOM -> openFontPicker()
            }
        }
    }

    private fun openFontPicker() {
        val activity = parentActivity ?: return
        try {
            activity.startActivityForResult(BalgramFontManager.createOpenFontDocumentIntent(), REQUEST_CODE_PICK_FONT)
        } catch (_: Throwable) {
            BulletinFactory.of(this)
                .createErrorBulletin(BalgramStrings.get(R.string.BalgramFontPickerUnavailable))
                .show()
        }
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (requestCode != REQUEST_CODE_PICK_FONT || resultCode != Activity.RESULT_OK) {
            return
        }
        val uri = data?.data ?: return
        val ctx = context ?: parentActivity ?: return
        Utilities.globalQueue.postRunnable {
            val loadedName = BalgramFontManager.importFontFromUri(ctx, uri)
            AndroidUtilities.runOnUIThread {
                if (loadedName != null) {
                    listView?.adapter?.update(true)
                    showRestartForFontDialog()
                } else {
                    BulletinFactory.of(this@InterfacePreferencesActivity)
                        .createErrorBulletin(BalgramStrings.get(R.string.BalgramFontInvalid))
                        .show()
                }
            }
        }
    }

    private fun showRestartForFontDialog() {
        val ctx = context ?: parentActivity ?: return
        val builder = AlertDialog.Builder(ctx, resourceProvider).apply {
            setTitle(BalgramStrings.get(R.string.BalgramFontChangedTitle))
            setMessage(BalgramStrings.get(R.string.BalgramFontChangedMessage))
            setPositiveButton(BalgramStrings.get(R.string.BalgramFontRestartNow)) { _, _ ->
                BalgramFontManager.softRestartActivity(parentActivity)
            }
            setNegativeButton(BalgramStrings.get(R.string.BalgramFontLater), null)
        }
        showDialog(builder.create())
    }

    private fun showTransitionStyleDialog(item: UItem) {
        val styles = BalgramTransitionStyle.entries
        val options = Array<CharSequence>(styles.size) { styles[it].label() }
        val currentIdx = styles.indexOf(BalgramAnimationsConfig.transitionStyle).takeIf { it >= 0 } ?: 0
        showListDialog(
            item,
            options,
            BalgramStrings.get(R.string.BalgramAnimTransitionStyle),
            currentIdx,
        ) { selected ->
            if (selected in styles.indices) {
                BalgramAnimationsConfig.transitionStyle = styles[selected]
                listView.adapter?.update(true)
            }
        }
    }

    private fun showAnimSpeedDialog(item: UItem) {
        val options = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramAnimSpeed050),
            BalgramStrings.get(R.string.BalgramAnimSpeed075),
            BalgramStrings.get(R.string.BalgramAnimSpeed100),
            BalgramStrings.get(R.string.BalgramAnimSpeed125),
            BalgramStrings.get(R.string.BalgramAnimSpeed150),
        )
        showListDialog(
            item,
            options,
            BalgramStrings.get(R.string.BalgramAnimSpeed),
            BalgramAnimationsConfig.speedIndex(),
        ) { selected ->
            if (selected in BalgramAnimationsConfig.SPEED_PRESETS.indices) {
                BalgramAnimationsConfig.speedScale = BalgramAnimationsConfig.SPEED_PRESETS[selected]
                listView.adapter?.update(true)
            }
        }
    }

    private fun getAnimSpeedLabel(speed: Float): String = when (BalgramAnimationsConfig.speedIndex(speed)) {
        0 -> BalgramStrings.get(R.string.BalgramAnimSpeed050)
        1 -> BalgramStrings.get(R.string.BalgramAnimSpeed075)
        3 -> BalgramStrings.get(R.string.BalgramAnimSpeed125)
        4 -> BalgramStrings.get(R.string.BalgramAnimSpeed150)
        else -> BalgramStrings.get(R.string.BalgramAnimSpeed100)
    }

    private fun getFontModeLabel(mode: Int): String = when (mode) {
        BalgramFontManager.MODE_SYSTEM -> BalgramStrings.get(R.string.BalgramFontSystem)
        BalgramFontManager.MODE_CUSTOM -> BalgramStrings.get(R.string.BalgramFontCustom)
        else -> BalgramStrings.get(R.string.BalgramFontDefault)
    }

    private fun getLongPressLabel(action: Int): String = when (action) {
        BalgramUiConfig.LONG_PRESS_BALGRAM -> BalgramStrings.get(R.string.BalgramUiLongPressBalgram)
        BalgramUiConfig.LONG_PRESS_GHOST -> BalgramStrings.get(R.string.BalgramUiLongPressGhost)
        BalgramUiConfig.LONG_PRESS_BYPASS -> BalgramStrings.get(R.string.BalgramUiLongPressBypass)
        BalgramUiConfig.LONG_PRESS_ACCOUNT -> BalgramStrings.get(R.string.BalgramUiLongPressAccount)
        else -> BalgramStrings.get(R.string.BalgramUiLongPressDefault)
    }

    private fun buildDialogsMenuSummary(): String {
        var count = 0
        if (BalgramUiConfig.dialogsMenuBalgram) count++
        if (BalgramUiConfig.dialogsMenuBypass) count++
        if (BalgramUiConfig.dialogsMenuGhost) count++
        if (BalgramUiConfig.dialogsMenuArchive) count++
        if (BalgramUiConfig.dialogsMenuMarkAllRead) count++
        return if (count == 0) BalgramStrings.get(R.string.BalgramUiStateOff) else "$count / 5"
    }

    private fun buildHiddenSettingsSummary(): String {
        var count = 0
        if (BalgramUiConfig.hideSettingsAskQuestion) count++
        if (BalgramUiConfig.hideSettingsFaq) count++
        if (BalgramUiConfig.hideSettingsFeatures) count++
        if (BalgramUiConfig.hideSettingsPrivacyPolicy) count++
        return if (count == 0) BalgramStrings.get(R.string.BalgramUiStateOff) else "$count / 4"
    }
}
