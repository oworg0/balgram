package com.balgram.tools

import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class ToolsPreferencesActivity :
    BasePreferencesActivity(),
    BalgramToolsConfig.Listener {

    enum class Item {
        UNLIMITED_PINS,
        EXTENDED_SELECTION,

        TTS_ENABLE,
        TTS_SPEED,

        CONFIRM_GROUP,
        CONFIRM_CALLS,
        CONFIRM_STICKERS,
        CONFIRM_GIFS,
        CONFIRM_VOICE,
        CONFIRM_ROUND,

        POST_FILTER_ENABLE,
        POST_FILTER_WORDS,
        POST_FILTER_MODE;

        val id: Int = ordinal + 1
    }

    private var handlingLocalToggle = false

    private val confirmGroup by lazy {
        SwitchGroup(
            fragment = this,
            id = Item.CONFIRM_GROUP.id,
            title = BalgramStrings.get(R.string.BalgramToolsConfirmGroup),
            searchable = false,
        ).apply {
            onChanged {
                if (fragmentView != null) {
                    listView.adapter?.update(true)
                }
            }
            add(
                enum = Item.CONFIRM_CALLS,
                textRes = 0,
                getter = { BalgramToolsConfig.confirmCalls },
                setter = { BalgramToolsConfig.confirmCalls = it },
                text = BalgramStrings.get(R.string.BalgramToolsConfirmCalls),
            )
            add(
                enum = Item.CONFIRM_STICKERS,
                textRes = 0,
                getter = { BalgramToolsConfig.confirmStickers },
                setter = { BalgramToolsConfig.confirmStickers = it },
                text = BalgramStrings.get(R.string.BalgramToolsConfirmStickers),
            )
            add(
                enum = Item.CONFIRM_GIFS,
                textRes = 0,
                getter = { BalgramToolsConfig.confirmGifs },
                setter = { BalgramToolsConfig.confirmGifs = it },
                text = BalgramStrings.get(R.string.BalgramToolsConfirmGifs),
            )
            add(
                enum = Item.CONFIRM_VOICE,
                textRes = 0,
                getter = { BalgramToolsConfig.confirmVoice },
                setter = { BalgramToolsConfig.confirmVoice = it },
                text = BalgramStrings.get(R.string.BalgramToolsConfirmVoice),
            )
            add(
                enum = Item.CONFIRM_ROUND,
                textRes = 0,
                getter = { BalgramToolsConfig.confirmRound },
                setter = { BalgramToolsConfig.confirmRound = it },
                text = BalgramStrings.get(R.string.BalgramToolsConfirmRound),
            )
        }
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramTools)

    override fun onFragmentCreate(): Boolean {
        BalgramToolsConfig.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramToolsConfig.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun onToolsConfigChanged() {
        if (!handlingLocalToggle && fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        // Category 1: Chats & pins
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramToolsCatPins)))
        items.add(
            uCheck(
                Item.UNLIMITED_PINS,
                BalgramStrings.get(R.string.BalgramToolsUnlimitedPins),
                BalgramToolsConfig.unlimitedLocalPins,
                subtext = BalgramStrings.get(R.string.BalgramToolsUnlimitedPinsSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uCheck(
                Item.EXTENDED_SELECTION,
                BalgramStrings.get(R.string.BalgramToolsExtendedSelection),
                BalgramToolsConfig.extendedMessageSelection,
                subtext = BalgramStrings.get(R.string.BalgramToolsExtendedSelectionSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(UItem.asShadow(null))

        // Category 2: Text-to-Speech (TTS)
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramToolsCatTts)))
        items.add(
            uCheck(
                Item.TTS_ENABLE,
                BalgramStrings.get(R.string.BalgramToolsTtsEnable),
                BalgramToolsConfig.ttsEnabled,
                subtext = BalgramStrings.get(R.string.BalgramToolsTtsEnableSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uButton(
                Item.TTS_SPEED.id,
                BalgramStrings.get(R.string.BalgramToolsTtsSpeed),
                value = BalgramToolsConfig.ttsSpeedLabel(BalgramToolsConfig.ttsSpeed),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))

        // Category 3: Action confirmations (expandable X/5 group)
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramToolsCatConfirm)))
        confirmGroup.fill(items)
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramToolsConfirmHint)))

        // Category 4: Channel post filters
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramToolsCatPostFilter)))
        items.add(
            uCheck(
                Item.POST_FILTER_ENABLE,
                BalgramStrings.get(R.string.BalgramToolsPostFilterEnable),
                BalgramToolsConfig.postFilterEnabled,
                subtext = BalgramStrings.get(R.string.BalgramToolsPostFilterEnableSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uButton(
                Item.POST_FILTER_WORDS.id,
                BalgramStrings.get(R.string.BalgramToolsStopWords),
                subtext = BalgramToolsController.getStopWordsSubtitle(),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.POST_FILTER_MODE.id,
                BalgramStrings.get(R.string.BalgramToolsPostFilterMode),
                value = BalgramToolsController.getPostFilterModeLabel(BalgramToolsConfig.postFilterMode),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramToolsSettingsHint)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        handlingLocalToggle = true
        try {
            when (Item.entries[item.id - 1]) {
                Item.UNLIMITED_PINS -> toggleBooleanSettingAndRefresh(item) {
                    BalgramToolsConfig.unlimitedLocalPins = it
                }
                Item.EXTENDED_SELECTION -> toggleBooleanSettingAndRefresh(item) {
                    BalgramToolsConfig.extendedMessageSelection = it
                }
                Item.TTS_ENABLE -> toggleBooleanSettingAndRefresh(item) {
                    BalgramToolsConfig.ttsEnabled = it
                }
                Item.TTS_SPEED -> showTtsSpeedDialog(item)
                Item.CONFIRM_GROUP,
                Item.CONFIRM_CALLS,
                Item.CONFIRM_STICKERS,
                Item.CONFIRM_GIFS,
                Item.CONFIRM_VOICE,
                Item.CONFIRM_ROUND -> confirmGroup.onClick(item)
                Item.POST_FILTER_ENABLE -> toggleBooleanSettingAndRefresh(item) {
                    BalgramToolsConfig.postFilterEnabled = it
                }
                Item.POST_FILTER_WORDS -> {
                    val ctx = parentActivity ?: return
                    BalgramPostFilter.showStopWordsDialog(ctx, resourceProvider) {
                        if (fragmentView != null) {
                            listView.adapter?.update(true)
                        }
                    }
                }
                Item.POST_FILTER_MODE -> showPostFilterModeDialog(item)
            }
        } finally {
            handlingLocalToggle = false
        }
    }

    private fun showTtsSpeedDialog(item: UItem) {
        val speeds = floatArrayOf(
            BalgramToolsConfig.TTS_SPEED_075,
            BalgramToolsConfig.TTS_SPEED_100,
            BalgramToolsConfig.TTS_SPEED_125,
            BalgramToolsConfig.TTS_SPEED_150,
        )
        val labels = arrayOf<CharSequence>("0.75x", "1.0x", "1.25x", "1.5x")
        val currentIdx = speeds.indexOfFirst { kotlin.math.abs(it - BalgramToolsConfig.ttsSpeed) < 0.05f }
            .takeIf { it >= 0 } ?: 1
        showListDialog(
            item,
            labels,
            BalgramStrings.get(R.string.BalgramToolsTtsSpeed),
            currentIdx,
        ) { selected ->
            if (selected in speeds.indices) {
                BalgramToolsConfig.ttsSpeed = speeds[selected]
                listView.adapter?.update(true)
            }
        }
    }

    private fun showPostFilterModeDialog(item: UItem) {
        val options = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramToolsPostFilterModeHide),
            BalgramStrings.get(R.string.BalgramToolsPostFilterModeCollapse),
        )
        val current = if (BalgramToolsConfig.postFilterMode == BalgramToolsConfig.POST_FILTER_MODE_HIDE) 0 else 1
        showListDialog(
            item,
            options,
            BalgramStrings.get(R.string.BalgramToolsPostFilterMode),
            current,
        ) { selected ->
            BalgramToolsConfig.postFilterMode = if (selected == 0) {
                BalgramToolsConfig.POST_FILTER_MODE_HIDE
            } else {
                BalgramToolsConfig.POST_FILTER_MODE_COLLAPSE
            }
            listView.adapter?.update(true)
        }
    }
}
