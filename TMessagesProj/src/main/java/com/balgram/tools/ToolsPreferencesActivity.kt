package com.balgram.tools

import android.content.Context
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.stt.BalgramSttConfig
import com.balgram.stt.BalgramSttManager
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class ToolsPreferencesActivity :
    BasePreferencesActivity(),
    BalgramToolsConfig.Listener,
    BalgramSttConfig.Listener {

    enum class Item {
        UNLIMITED_PINS,
        EXTENDED_SELECTION,

        STT_ENABLE,
        STT_PROVIDER,
        STT_API_KEY,
        STT_LANGUAGE,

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
        BalgramSttConfig.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramToolsConfig.removeListener(this)
        BalgramSttConfig.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        return view
    }

    override fun onSttConfigChanged() {
        if (!handlingLocalToggle && fragmentView != null) {
            listView.adapter?.update(true)
        }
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

        // Category 1.5: Speech-to-Text (STT)
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramSttCat)))
        items.add(
            uCheck(
                Item.STT_ENABLE,
                BalgramStrings.get(R.string.BalgramSttEnable),
                BalgramSttConfig.enabled,
                subtext = BalgramStrings.get(R.string.BalgramSttEnableSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uButton(
                Item.STT_PROVIDER.id,
                BalgramStrings.get(R.string.BalgramSttProvider),
                value = BalgramSttManager.getCurrentProvider().displayName(),
                searchable = false,
            )
        )
        val maskedKey = BalgramSttConfig.getMaskedApiKey()
        items.add(
            uButton(
                Item.STT_API_KEY.id,
                BalgramStrings.get(R.string.BalgramSttApiKey),
                subtext = BalgramStrings.get(R.string.BalgramSttApiKeySub),
                value = if (maskedKey.isNotEmpty()) maskedKey else BalgramStrings.get(R.string.BalgramSttApiKeyNotSet),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.STT_LANGUAGE.id,
                BalgramStrings.get(R.string.BalgramSttLanguage),
                value = BalgramSttManager.getLanguageLabel(BalgramSttConfig.language),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramSttHint)))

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
                Item.STT_ENABLE -> toggleBooleanSettingAndRefresh(item) {
                    BalgramSttConfig.enabled = it
                    parentLayout?.rebuildFragments(0)
                }
                Item.STT_PROVIDER -> showSttProviderDialog(item)
                Item.STT_API_KEY -> showSttApiKeyDialog()
                Item.STT_LANGUAGE -> showSttLanguageDialog(item)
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

    private fun showSttProviderDialog(item: UItem) {
        val providers = BalgramSttManager.getProviders()
        val labels = Array<CharSequence>(providers.size) { providers[it].displayName() }
        val currentIdx = providers.indexOfFirst { it.id == BalgramSttConfig.providerId }
            .takeIf { it >= 0 } ?: 0
        showListDialog(
            item,
            labels,
            BalgramStrings.get(R.string.BalgramSttProvider),
            currentIdx,
        ) { selected ->
            if (selected in providers.indices) {
                BalgramSttConfig.providerId = providers[selected].id
                listView.adapter?.update(true)
            }
        }
    }

    private fun showSttLanguageDialog(item: UItem) {
        val codes = arrayOf(
            BalgramSttConfig.LANG_AUTO,
            BalgramSttConfig.LANG_RU,
            BalgramSttConfig.LANG_EN,
        )
        val labels = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramSttLangAuto),
            BalgramStrings.get(R.string.BalgramSttLangRu),
            BalgramStrings.get(R.string.BalgramSttLangEn),
        )
        val currentIdx = codes.indexOf(BalgramSttConfig.language).takeIf { it >= 0 } ?: 0
        showListDialog(
            item,
            labels,
            BalgramStrings.get(R.string.BalgramSttLanguage),
            currentIdx,
        ) { selected ->
            if (selected in codes.indices) {
                BalgramSttConfig.language = codes[selected]
                listView.adapter?.update(true)
            }
        }
    }

    private fun showSttApiKeyDialog() {
        val ctx = parentActivity ?: return
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(8f), dp(24f), dp(4f))
        }
        val hintView = TextView(ctx).apply {
            text = BalgramStrings.get(R.string.BalgramSttApiKeyDialogHint)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourceProvider))
        }
        container.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val editText = EditTextBoldCursor(ctx).apply {
            setText(BalgramSttConfig.groqApiKey)
            hint = "gsk_..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourceProvider))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, resourceProvider))
            setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourceProvider))
            setCursorSize(dp(20f))
            setCursorWidth(1.5f)
            setSelection(text?.length ?: 0)
        }
        container.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val builder = AlertDialog.Builder(ctx, resourceProvider).apply {
            setTitle(BalgramStrings.get(R.string.BalgramSttApiKey))
            setView(container)
            setPositiveButton(BalgramStrings.get(R.string.TgWsProxySave)) { _, _ ->
                BalgramSttConfig.groqApiKey = editText.text?.toString()?.trim() ?: ""
                listView.adapter?.update(true)
                BulletinFactory.of(this@ToolsPreferencesActivity)
                    .createSuccessBulletin(BalgramStrings.get(R.string.BalgramSttApiKeySaved))
                    .show()
            }
            setNeutralButton(BalgramStrings.get(R.string.BalgramClearAction)) { _, _ ->
                BalgramSttConfig.groqApiKey = ""
                listView.adapter?.update(true)
            }
            setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        }
        showDialog(builder.create())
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
