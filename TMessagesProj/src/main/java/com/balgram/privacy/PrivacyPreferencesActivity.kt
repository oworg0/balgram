package com.balgram.privacy

import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

/**
 * Modular Privacy settings screen.
 * Each category implements [PrivacySection], making it straightforward to append
 * additional privacy categories below Ghost Mode in the future.
 */
class PrivacyPreferencesActivity : BasePreferencesActivity(), GhostModeConfig.Listener {

    interface PrivacySection {
        fun fillItems(items: ArrayList<UItem>)
        fun onClick(item: UItem, view: View): Boolean
    }

    private val sections: List<PrivacySection> by lazy {
        listOf(
            GhostModeSection(this),
        )
    }

    private var handlingLocalToggle = false

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramPrivacy)

    override fun onFragmentCreate(): Boolean {
        GhostModeConfig.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        GhostModeConfig.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onGhostModeChanged() {
        if (!handlingLocalToggle && fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        for (section in sections) {
            section.fillItems(items)
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        handlingLocalToggle = true
        try {
            for (section in sections) {
                if (section.onClick(item, view)) {
                    return
                }
            }
        } finally {
            handlingLocalToggle = false
        }
    }

    private class GhostModeSection(
        private val fragment: BasePreferencesActivity,
    ) : PrivacySection {

        enum class Item {
            MASTER,
            BLOCK_READ_MESSAGES,
            BLOCK_READ_STORIES,
            HIDE_ONLINE,
            BLOCK_TYPING,
            AUTO_OFFLINE,
            ASK_BEFORE_STORY,
            MARK_READ_AFTER_INTERACTION,
            SEND_WITHOUT_SOUND,
            SEND_SCHEDULED,
            SHORTCUTS,
            INDICATOR;

            val id: Int = ordinal + 100
        }

        private val ghostGroup = SwitchGroup(
            fragment = fragment,
            id = Item.MASTER.id,
            title = BalgramStrings.get(R.string.BalgramGhostMode),
            searchable = false,
        ).apply {
            add(
                enum = Item.BLOCK_READ_MESSAGES,
                textRes = 0,
                getter = { GhostModeConfig.blockReadMessages },
                setter = { GhostModeConfig.blockReadMessages = it },
                text = BalgramStrings.get(R.string.BalgramGhostBlockReadMessages),
            )
            add(
                enum = Item.BLOCK_READ_STORIES,
                textRes = 0,
                getter = { GhostModeConfig.blockReadStories },
                setter = { GhostModeConfig.blockReadStories = it },
                text = BalgramStrings.get(R.string.BalgramGhostBlockReadStories),
            )
            add(
                enum = Item.HIDE_ONLINE,
                textRes = 0,
                getter = { GhostModeConfig.hideOnline },
                setter = { GhostModeConfig.hideOnline = it },
                text = BalgramStrings.get(R.string.BalgramGhostHideOnline),
            )
            add(
                enum = Item.BLOCK_TYPING,
                textRes = 0,
                getter = { GhostModeConfig.blockTyping },
                setter = { GhostModeConfig.blockTyping = it },
                text = BalgramStrings.get(R.string.BalgramGhostBlockTyping),
            )
            add(
                enum = Item.AUTO_OFFLINE,
                textRes = 0,
                getter = { GhostModeConfig.autoOffline },
                setter = { GhostModeConfig.autoOffline = it },
                text = BalgramStrings.get(R.string.BalgramGhostAutoOffline),
            )
        }

        override fun fillItems(items: ArrayList<UItem>) {
            items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramGhostSettingsHeader)))
            ghostGroup.fill(items)
            items.add(
                fragment.uCheck(
                    Item.ASK_BEFORE_STORY,
                    BalgramStrings.get(R.string.BalgramGhostAskBeforeStory),
                    GhostModeConfig.askBeforeOpeningStory,
                    subtext = BalgramStrings.get(R.string.BalgramGhostAskBeforeStorySub),
                    searchable = false,
                    multiline = true,
                )
            )
            items.add(
                fragment.uCheck(
                    Item.MARK_READ_AFTER_INTERACTION,
                    BalgramStrings.get(R.string.BalgramGhostMarkReadAfterInteraction),
                    GhostModeConfig.markReadAfterInteraction,
                    searchable = false,
                )
            )
            items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramGhostMarkReadAfterInteractionInfo)))

            items.add(
                fragment.uCheck(
                    Item.SEND_WITHOUT_SOUND,
                    BalgramStrings.get(R.string.BalgramGhostSendWithoutSound),
                    GhostModeConfig.sendWithoutSound,
                    searchable = false,
                )
            )
            items.add(
                fragment.uCheck(
                    Item.SEND_SCHEDULED,
                    BalgramStrings.get(R.string.BalgramGhostSendScheduled),
                    GhostModeConfig.sendScheduled,
                    searchable = false,
                )
            )
            items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramGhostSendScheduledInfo)))

            items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramGhostInterfaceHeader)))
            items.add(
                fragment.uCheck(
                    Item.SHORTCUTS,
                    BalgramStrings.get(R.string.BalgramGhostShortcuts),
                    GhostModeConfig.showGhostShortcuts,
                    searchable = false,
                )
            )
            items.add(
                fragment.uCheck(
                    Item.INDICATOR,
                    BalgramStrings.get(R.string.BalgramGhostIndicator),
                    GhostModeConfig.showGhostIndicator,
                    searchable = false,
                )
            )
            items.add(UItem.asShadow(null))
        }

        override fun onClick(item: UItem, view: View): Boolean {
            if (item.id == Item.MASTER.id ||
                item.id == Item.BLOCK_READ_MESSAGES.ordinal + 1 ||
                item.id == Item.BLOCK_READ_STORIES.ordinal + 1 ||
                item.id == Item.HIDE_ONLINE.ordinal + 1 ||
                item.id == Item.BLOCK_TYPING.ordinal + 1 ||
                item.id == Item.AUTO_OFFLINE.ordinal + 1
            ) {
                ghostGroup.onClick(item)
                return true
            }
            when (item.id) {
                Item.ASK_BEFORE_STORY.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.askBeforeOpeningStory = it }
                    return true
                }
                Item.MARK_READ_AFTER_INTERACTION.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.markReadAfterInteraction = it }
                    return true
                }
                Item.SEND_WITHOUT_SOUND.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.sendWithoutSound = it }
                    return true
                }
                Item.SEND_SCHEDULED.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.sendScheduled = it }
                    return true
                }
                Item.SHORTCUTS.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.showGhostShortcuts = it }
                    return true
                }
                Item.INDICATOR.ordinal + 1 -> {
                    fragment.toggleBooleanSettingAndRefresh(item) { GhostModeConfig.showGhostIndicator = it }
                    return true
                }
            }
            return false
        }
    }
}
