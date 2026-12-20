package com.balgram.premium

import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.downloadSpeedBoost
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.translator.TranslationProviders
import com.exteragram.messenger.translator.TranslatorUtils
import com.exteragram.messenger.translationProvider
import com.exteragram.messenger.uploadSpeedBoost
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.PeerColorActivity
import java.util.ArrayList

class LocalPremiumPreferencesActivity :
    BasePreferencesActivity(),
    BalgramPremiumConfig.Listener {

    enum class Item {
        ENABLE,
        EMOJI_STATUS_TOGGLE,
        EMOJI_STATUS_PICK,
        EMOJI_STATUS_RESET,
        PEER_COLOR_TOGGLE,
        PEER_COLOR_PICK,
        PEER_COLOR_RESET,
        LOCAL_BADGE,
        HIDE_CHANNEL_ADS,
        HIDE_VIDEO_ADS,
        DOWNLOAD_SPEED_BOOST,
        UPLOAD_SPEED_BOOST,
        AUTO_TRANSLATE_CHATS;

        val id: Int = ordinal + 1
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramLocalPremium)

    override fun onFragmentCreate(): Boolean {
        BalgramPremiumConfig.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramPremiumConfig.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun createView(context: android.content.Context): View {
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        return view
    }

    override fun onResume() {
        super.onResume()
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun onLocalPremiumConfigChanged() {
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val account = currentAccount
        val enabled = BalgramPremiumConfig.isEnabled(account)
        val realPremium = BalgramPremiumController.isRealPremium(account)
        val emojiEnabled = BalgramPremiumConfig.isLocalEmojiStatusEnabled(account)
        val hasEmojiStatus = BalgramPremiumConfig.getEmojiStatusDocId(account) != 0L
        val colorEnabled = BalgramPremiumConfig.isLocalPeerColorEnabled(account)
        val hasCustomColor = BalgramPremiumConfig.hasAnyLocalPeerColor(account)

        items.add(
            uCheck(
                Item.ENABLE,
                BalgramStrings.get(R.string.BalgramLocalPremiumEnable),
                enabled,
                searchable = false,
            )
        )
        items.add(
            UItem.asShadow(
                BalgramStrings.get(
                    if (realPremium) R.string.BalgramLocalPremiumRealActive
                    else R.string.BalgramLocalPremiumInfo
                )
            )
        )

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramLocalPremiumCatProfile)))
        items.add(
            uCheck(
                Item.EMOJI_STATUS_TOGGLE,
                BalgramStrings.get(R.string.BalgramLocalPremiumEmojiStatus),
                emojiEnabled,
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumEmojiStatusSub),
                searchable = false,
                multiline = true,
            )
        )
        if (enabled && emojiEnabled && !realPremium) {
            items.add(
                uButton(
                    Item.EMOJI_STATUS_PICK,
                    BalgramStrings.get(R.string.BalgramLocalPremiumPickEmojiStatus),
                    icon = R.drawable.msg_emoji_gem,
                    value = BalgramStrings.get(
                        if (hasEmojiStatus) R.string.BalgramLocalPremiumEmojiStatusSet
                        else R.string.BalgramLocalPremiumEmojiStatusNone
                    ),
                    searchable = false,
                )
            )
            if (hasEmojiStatus) {
                items.add(
                    uButton(
                        Item.EMOJI_STATUS_RESET,
                        BalgramStrings.get(R.string.BalgramLocalPremiumResetEmojiStatus),
                        icon = R.drawable.msg_reset,
                        searchable = false,
                    )
                )
            }
        }

        items.add(
            uCheck(
                Item.PEER_COLOR_TOGGLE,
                BalgramStrings.get(R.string.BalgramLocalPremiumPeerColor),
                colorEnabled,
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumPeerColorSub),
                searchable = false,
                multiline = true,
            )
        )
        if (enabled && colorEnabled && !realPremium) {
            items.add(
                uButton(
                    Item.PEER_COLOR_PICK,
                    BalgramStrings.get(R.string.BalgramLocalPremiumPickColor),
                    icon = R.drawable.menu_profile_colors,
                    value = BalgramStrings.get(
                        if (hasCustomColor) R.string.BalgramLocalPremiumColorCustom
                        else R.string.BalgramLocalPremiumColorDefault
                    ),
                    searchable = false,
                )
            )
            if (hasCustomColor) {
                items.add(
                    uButton(
                        Item.PEER_COLOR_RESET,
                        BalgramStrings.get(R.string.BalgramLocalPremiumResetColor),
                        icon = R.drawable.msg_reset,
                        searchable = false,
                    )
                )
            }
        }

        items.add(
            uCheck(
                Item.LOCAL_BADGE,
                BalgramStrings.get(R.string.BalgramLocalPremiumBadge),
                BalgramPremiumConfig.isLocalPremiumBadgeEnabled(account),
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumBadgeSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramLocalPremiumCatAdsComfort)))
        items.add(
            uCheck(
                Item.HIDE_CHANNEL_ADS,
                BalgramStrings.get(R.string.BalgramLocalPremiumHideChannelAds),
                BalgramPremiumConfig.isHideChannelAdsEnabled(account),
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumHideChannelAdsSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uCheck(
                Item.HIDE_VIDEO_ADS,
                BalgramStrings.get(R.string.BalgramLocalPremiumHideVideoAds),
                BalgramPremiumConfig.isHideVideoAdsEnabled(account),
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumHideVideoAdsSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uCheck(
                Item.AUTO_TRANSLATE_CHATS,
                BalgramStrings.get(R.string.BalgramLocalPremiumAutoTranslate),
                isChatTranslateActive(),
                subtext = BalgramStrings.get(R.string.BalgramLocalPremiumAutoTranslateSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramLocalPremiumSpeedBoost)))
        items.add(
            UItem.asSlideView(
                Item.DOWNLOAD_SPEED_BOOST.id,
                arrayOf(
                    BalgramStrings.get(R.string.BalgramLocalPremiumSpeedOff),
                    BalgramStrings.get(R.string.BalgramLocalPremiumSpeedFast),
                    BalgramStrings.get(R.string.BalgramLocalPremiumSpeedUltra),
                ),
                downloadSpeedBoost.coerceIn(0, 2),
            ) { value ->
                downloadSpeedBoost = value
            }
        )
        items.add(
            uCheck(
                Item.UPLOAD_SPEED_BOOST,
                BalgramStrings.get(R.string.BalgramLocalPremiumUploadBoost),
                uploadSpeedBoost,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramLocalPremiumSpeedInfo)))
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramLocalPremiumSettingsHint)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val account = currentAccount
        when (item.id) {
            Item.ENABLE.id -> {
                val next = !BalgramPremiumConfig.isEnabled(account)
                BalgramPremiumConfig.setEnabled(account, next)
                BalgramPremiumController.onToggleChanged(account, restoreEmoji = !next, restoreColor = !next)
                BalgramPremiumController.onAdsToggleChanged(account)
                parentLayout?.rebuildFragments(0)
            }
            Item.EMOJI_STATUS_TOGGLE.id -> {
                val next = !BalgramPremiumConfig.isLocalEmojiStatusEnabled(account)
                BalgramPremiumConfig.setLocalEmojiStatusEnabled(account, next)
                BalgramPremiumController.onToggleChanged(account, restoreEmoji = !next, restoreColor = false)
                parentLayout?.rebuildFragments(0)
            }
            Item.EMOJI_STATUS_PICK.id -> {
                BalgramPremiumController.openEmojiStatusPicker(this, view) { docId ->
                    val msgRes = if (docId != 0L) {
                        R.string.BalgramLocalPremiumEmojiStatusUpdated
                    } else {
                        R.string.BalgramLocalPremiumEmojiStatusReset
                    }
                    BulletinFactory.of(this)
                        .createSimpleBulletin(R.raw.info, BalgramStrings.get(msgRes))
                        .show()
                    listView.adapter?.update(true)
                }
            }
            Item.EMOJI_STATUS_RESET.id -> {
                BalgramPremiumController.resetLocalEmojiStatus(account)
                BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.info, BalgramStrings.get(R.string.BalgramLocalPremiumEmojiStatusReset))
                    .show()
                listView.adapter?.update(true)
            }
            Item.PEER_COLOR_TOGGLE.id -> {
                val next = !BalgramPremiumConfig.isLocalPeerColorEnabled(account)
                BalgramPremiumConfig.setLocalPeerColorEnabled(account, next)
                BalgramPremiumController.onToggleChanged(account, restoreEmoji = false, restoreColor = !next)
                parentLayout?.rebuildFragments(0)
            }
            Item.PEER_COLOR_PICK.id -> {
                presentFragment(PeerColorActivity(0).startOnProfile().setOnApplied(this))
            }
            Item.PEER_COLOR_RESET.id -> {
                BalgramPremiumController.resetLocalPeerColor(account)
                BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.info, BalgramStrings.get(R.string.BalgramLocalPremiumColorReset))
                    .show()
                listView.adapter?.update(true)
            }
            Item.LOCAL_BADGE.id -> {
                val next = !BalgramPremiumConfig.isLocalPremiumBadgeEnabled(account)
                BalgramPremiumConfig.setLocalPremiumBadgeEnabled(account, next)
                BalgramPremiumController.notifyUserAppearanceChanged(account)
                parentLayout?.rebuildFragments(0)
            }
            Item.HIDE_CHANNEL_ADS.id -> {
                val next = !BalgramPremiumConfig.isHideChannelAdsEnabled(account)
                BalgramPremiumConfig.setHideChannelAdsEnabled(account, next)
                BalgramPremiumController.onAdsToggleChanged(account)
                listView.adapter?.update(true)
            }
            Item.HIDE_VIDEO_ADS.id -> {
                val next = !BalgramPremiumConfig.isHideVideoAdsEnabled(account)
                BalgramPremiumConfig.setHideVideoAdsEnabled(account, next)
                listView.adapter?.update(true)
            }
            Item.UPLOAD_SPEED_BOOST.id -> {
                uploadSpeedBoost = !uploadSpeedBoost
                listView.adapter?.update(true)
            }
            Item.AUTO_TRANSLATE_CHATS.id -> {
                val next = !isChatTranslateActive()
                if (next && !TranslatorUtils.isAlternativeProvider()) {
                    // Index 1 = GoogleTranslator in TranslationProviders.ALL
                    translationProvider = 1
                    TranslatorUtils.ensureTargetLanguageCompatibleWithProvider()
                }
                messagesController.translateController.isChatTranslateEnabled = next
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateSearchSettings)
                parentLayout?.rebuildFragments(0)
                if (next) {
                    val providerName = TranslationProviders.current().displayName.toString()
                    val msg = String.format(BalgramStrings.get(R.string.BalgramLocalPremiumAutoTranslateEnabled), providerName)
                    BulletinFactory.of(this)
                        .createSimpleBulletin(R.raw.msg_translate, msg)
                        .show()
                }
                listView.adapter?.update(true)
            }
        }
    }

    private fun isChatTranslateActive(): Boolean {
        return TranslatorUtils.isAlternativeProvider() && messagesController.translateController.isChatTranslateEnabled
    }
}
