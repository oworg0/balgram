package com.balgram.preferences

import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.balgram.badges.BalgramBadgesController
import com.balgram.proxy.TgWsProxyConfig
import com.balgram.proxy.TgWsProxyManager
import com.balgram.updater.BalgramUpdater
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BuildVars
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class BalgramInfoPreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val CHANNEL_USERNAME = "balgramoff"
        private const val CHANNEL_URL = "https://t.me/balgramoff"
        private const val UPDATES_USERNAME = "balgramci"
        private const val UPDATES_URL = "https://t.me/balgramci"
        private const val SOURCE_URL = "https://github.com/oworg0/balgram"
        private const val SUPPORT_BOT_USERNAME = "balgrambot"
        private const val SUPPORT_BOT_URL = "https://t.me/balgrambot"
        private const val SBP_DONATE_URL =
            "https://finance.ozon.ru/apps/sbp/ozonbankpay/01a1decb-e10d-7ff1-a982-a8d43c74abfb"

        private data class CryptoAddress(val label: String, val address: String)

        private val CRYPTO_ADDRESSES = listOf(
            CryptoAddress("GRAM (TON)", "UQCmWMvayELmhnCO1JsdLnVK_u-DgymO7Z98abTT8tohG-2v"),
            CryptoAddress("BTC (Bitcoin)", "bc1qz0klxewxlefx9jzdpyqrcdn4m6dqj08qqu6qvk"),
            CryptoAddress("TRON (TRC-20)", "TX8ozhhvfam9Fa77hPaS7iq3QWskRkLXL6"),
            CryptoAddress("SOL (Solana)", "AyWVcB5RTyrYPA5dV3EPki5fVdZdNLaZXAUxDfpb9ubG"),
        )
    }

    enum class Item {
        HEADER,
        VERSION,
        BASE,
        CHANNEL,
        UPDATES,
        AUTO_UPDATE,
        REFRESH_BADGES,
        SOURCE,
        CRYPTO,
        SBP,
        BADGE_BOT,
        RESET;

        val id: Int = ordinal + 1
    }

    private lateinit var headerCell: BalgramHeaderCell
    private var headerScrollController: BalgramActionBarBackdrop.Controller? = null
    private var refreshingBadges = false

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramInfoTitle)

    override fun hasHeaderFade(): Boolean = false

    override fun getListTopPadding(topInset: Int): Int =
        topInset + ActionBar.getCurrentActionBarHeight() - dp(10f)

    override fun createView(context: Context): View {
        headerCell = BalgramHeaderCell(context, resourceProvider)
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        if (view is FrameLayout) {
            headerScrollController = BalgramActionBarBackdrop.attach(
                contentView = view,
                actionBar = actionBar,
                listView = listView,
                headerCell = headerCell,
                resourcesProvider = resourceProvider,
            )
        }
        return view
    }

    override fun onResume() {
        super.onResume()
        headerScrollController?.updateColors()
    }

    override fun onFragmentDestroy() {
        headerScrollController = null
        super.onFragmentDestroy()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asCustomShadow(headerCell).setId(Item.HEADER.id))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramInfoSection)))
        items.add(
            uButton(
                Item.VERSION,
                BalgramStrings.get(R.string.BalgramInfoVersion),
                icon = R.drawable.msg_info,
                value = BalgramHeaderCell.formatBuildVersion(),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.BASE,
                BalgramStrings.get(R.string.BalgramInfoBase),
                icon = R.drawable.extera_outline,
                value = if (BuildVars.IS_LITE_VERSION) "exteraGram (lite)" else BalgramStrings.get(R.string.BalgramInfoBaseValue),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramInfoDescription)))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramInfoLinksSection)))
        items.add(
            uButton(
                Item.CHANNEL,
                BalgramStrings.get(R.string.BalgramInfoChannel),
                icon = R.drawable.msg_channel,
                value = BalgramStrings.get(R.string.BalgramInfoChannelSub),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.UPDATES,
                BalgramStrings.get(R.string.BalgramInfoCheckUpdates),
                icon = R.drawable.msg_download,
                value = BalgramStrings.get(R.string.BalgramUpdaterCheckSub),
                searchable = false,
            )
        )
        items.add(
            uCheck(
                Item.AUTO_UPDATE,
                BalgramStrings.get(R.string.BalgramUpdaterAutoCheck),
                BalgramUpdater.autoCheckEnabled,
                subtext = BalgramStrings.get(R.string.BalgramUpdaterAutoCheckSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uButton(
                Item.REFRESH_BADGES,
                BalgramStrings.get(R.string.BalgramBadgesRefresh),
                icon = R.drawable.msg_retry,
                value = if (refreshingBadges) {
                    BalgramStrings.get(R.string.BalgramBadgesRefreshing)
                } else {
                    BalgramStrings.get(R.string.BalgramBadgesRefreshSub)
                },
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.SOURCE,
                BalgramStrings.get(R.string.BalgramInfoSource),
                icon = R.drawable.msg_link2,
                value = BalgramStrings.get(R.string.BalgramInfoSourceSub),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramInfoSupportSection)))
        items.add(
            uButton(
                Item.CRYPTO,
                BalgramStrings.get(R.string.BalgramSupportCrypto),
                icon = R.drawable.msg_payment_address,
                value = BalgramStrings.get(R.string.BalgramSupportCryptoSub),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.SBP,
                BalgramStrings.get(R.string.BalgramSupportSbp),
                icon = R.drawable.msg_payment_card,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.BADGE_BOT,
                BalgramStrings.get(R.string.BalgramSupportBadgeBot),
                icon = R.drawable.msg_bot,
                value = BalgramStrings.get(R.string.BalgramSupportBadgeBotSub),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramSupportBadgeHint)))

        items.add(
            uButton(
                Item.RESET,
                BalgramStrings.get(R.string.BalgramResetSettings),
                icon = R.drawable.msg_reset,
                red = true,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.CHANNEL.id -> openTelegramChannel(CHANNEL_USERNAME, CHANNEL_URL)
            Item.UPDATES.id -> BalgramUpdater.checkForUpdates(parentActivity, this, force = true)
            Item.AUTO_UPDATE.id -> toggleBooleanSettingAndRefresh(item) {
                BalgramUpdater.autoCheckEnabled = it
            }
            Item.REFRESH_BADGES.id -> handleRefreshBadgesClick()
            Item.SOURCE.id -> openExternalUrl(SOURCE_URL)
            Item.CRYPTO.id -> showCryptoDialog()
            Item.SBP.id -> openExternalUrl(SBP_DONATE_URL)
            Item.BADGE_BOT.id -> openTelegramChannel(SUPPORT_BOT_USERNAME, SUPPORT_BOT_URL)
            Item.RESET.id -> handleResetClick()
        }
    }

    private fun openTelegramChannel(username: String, fallbackUrl: String) {
        try {
            messagesController.openByUserName(username, this, 1)
        } catch (_: Throwable) {
            parentActivity?.let { Browser.openUrl(it, fallbackUrl) }
        }
    }

    private fun openExternalUrl(url: String) {
        val activity = parentActivity ?: return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            activity.startActivity(intent)
        } catch (_: Throwable) {
            Browser.openUrl(activity, url)
        }
    }

    private fun showCryptoDialog() {
        val activity = parentActivity ?: return
        val listLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4f), 0, dp(4f))
        }
        val hintView = TextView(activity).apply {
            text = BalgramStrings.get(R.string.BalgramSupportBadgeHint)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourceProvider))
            setPadding(dp(24f), dp(6f), dp(24f), dp(10f))
        }
        listLayout.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        val hintDivider = View(activity).apply {
            setBackgroundColor(Theme.getColor(Theme.key_divider, resourceProvider))
        }
        listLayout.addView(hintDivider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 24f, 0f, 24f, 0f))

        val scrollView = ScrollView(activity).apply {
            addView(listLayout)
        }

        val dialog = AlertDialog.Builder(activity, resourceProvider).apply {
            setTitle(BalgramStrings.get(R.string.BalgramSupportCrypto))
            setView(scrollView)
            setNeutralButton(BalgramStrings.get(R.string.BalgramSupportBadgeBotSub)) { _, _ ->
                openTelegramChannel(SUPPORT_BOT_USERNAME, SUPPORT_BOT_URL)
            }
            setNegativeButton(getString(R.string.Cancel), null)
        }.create()

        CRYPTO_ADDRESSES.forEachIndexed { index, entry ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24f), dp(10f), dp(24f), dp(10f))
                background = Theme.getSelectorDrawable(false)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    if (AndroidUtilities.addToClipboard(entry.address)) {
                        BulletinFactory.of(this@BalgramInfoPreferencesActivity)
                            .createCopyBulletin(BalgramStrings.get(R.string.BalgramAddressCopied))
                            .show()
                    }
                }
            }
            val titleView = TextView(activity).apply {
                text = entry.label
                typeface = AndroidUtilities.bold()
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourceProvider))
            }
            val addressView = TextView(activity).apply {
                text = entry.address
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourceProvider))
                gravity = Gravity.START
            }
            row.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            row.addView(addressView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 2f, 0f, 0f))
            listLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            if (index < CRYPTO_ADDRESSES.lastIndex) {
                val divider = View(activity).apply {
                    setBackgroundColor(Theme.getColor(Theme.key_divider, resourceProvider))
                }
                listLayout.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 24f, 0f, 24f, 0f))
            }
        }

        showDialog(dialog)
    }

    private fun handleRefreshBadgesClick() {
        if (refreshingBadges) return
        refreshingBadges = true
        listView.adapter?.update(true)
        BalgramBadgesController.forceRefresh { result ->
            refreshingBadges = false
            listView.adapter?.update(true)
            val factory = BulletinFactory.of(this)
            when {
                result.success && result.notModified -> {
                    val text = String.format(BalgramStrings.get(R.string.BalgramBadgesRefreshNotModified), result.count)
                    factory.createSimpleBulletin(R.raw.info, text).show()
                }
                result.success -> {
                    val text = String.format(BalgramStrings.get(R.string.BalgramBadgesRefreshed), result.count)
                    factory.createSuccessBulletin(text).show()
                }
                else -> {
                    factory.createErrorBulletin(BalgramStrings.get(R.string.BalgramBadgesRefreshError)).show()
                }
            }
        }
    }

    private fun handleResetClick() {
        val activity = parentActivity ?: return
        val dialog = AlertDialog.Builder(activity, resourceProvider).apply {
            setTitle(BalgramStrings.get(R.string.BalgramResetSettings))
            setMessage(BalgramStrings.get(R.string.BalgramResetSettingsConfirm))
            setNegativeButton(getString(R.string.Cancel), null)
            setPositiveButton(getString(R.string.Reset)) { _, _ ->
                TgWsProxyManager.updateConfig { TgWsProxyConfig() }
                BulletinFactory.of(this@BalgramInfoPreferencesActivity).createSimpleBulletin(
                    R.raw.ic_delete,
                    BalgramStrings.get(R.string.BalgramResetSettingsDone),
                ).show()
            }
        }.create()
        showDialog(dialog)
        (dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)
            ?.setTextColor(Theme.getColor(Theme.key_text_RedBold, resourceProvider))
    }
}
