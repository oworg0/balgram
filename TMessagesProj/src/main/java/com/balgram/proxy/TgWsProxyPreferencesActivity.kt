package com.balgram.proxy

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.ProxyListActivity
import java.util.ArrayList

class TgWsProxyPreferencesActivity : BasePreferencesActivity(), TgWsProxyManager.Listener {

    enum class Item {
        ENABLE,
        STATUS_VIEW,
        ROUTE_MODE,
        CUSTOM_CF,
        UPDATE_DOMAINS,
        RECONNECT,
        TELEGRAM_PROXY_SETTINGS,
        LOG_VIEW,
        COPY_LOG,
        CLEAR_LOG;

        val id: Int = ordinal + 1
    }

    private var statusContainer: LinearLayout? = null
    private var statusTitleView: TextView? = null
    private var statusDetailView: TextView? = null

    private var logContainer: FrameLayout? = null
    private var logTextView: TextView? = null

    override fun getTitle(): String = BalgramStrings.get(R.string.TgWsProxy)

    override fun onFragmentCreate(): Boolean {
        TgWsProxyManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        TgWsProxyManager.removeListener(this)
        statusTitleView = null
        statusDetailView = null
        statusContainer = null
        logTextView = null
        logContainer = null
        super.onFragmentDestroy()
    }

    override fun createView(context: Context): View {
        // Custom multiline status card so secondary lines (endpoint, route, TX/RX) never clip.
        val sTitle = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            typeface = AndroidUtilities.bold()
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText))
            text = BalgramStrings.get(R.string.TgWsProxyStatus)
        }
        val sDetail = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2))
            setLineSpacing(AndroidUtilities.dp(2f).toFloat(), 1f)
            text = buildStatusDetail(TgWsProxyManager.getStatus())
        }
        val sContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
            setPadding(
                AndroidUtilities.dp(21f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(21f),
                AndroidUtilities.dp(12f),
            )
            addView(sTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            addView(sDetail, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 3f, 0f, 0f))
        }
        statusTitleView = sTitle
        statusDetailView = sDetail
        statusContainer = sContainer

        val textView = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText))
            setTextIsSelectable(true)
            setLineSpacing(AndroidUtilities.dp(2f).toFloat(), 1f)
            setPadding(
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(12f),
            )
            text = currentLogText()
        }
        val container = FrameLayout(context).apply {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
            addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        }
        logTextView = textView
        logContainer = container
        return super.createView(context)
    }

    override fun onTgWsProxyStatusChanged(status: TgWsProxyStatus) {
        statusTitleView?.text = BalgramStrings.get(R.string.TgWsProxyStatus)
        statusDetailView?.text = buildStatusDetail(status)
        logTextView?.text = currentLogText()
        if (fragmentView != null) {
            listView.adapter?.update(false)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val cfg = TgWsProxyManager.getConfig()
        val st = TgWsProxyManager.getStatus()

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramBypass)))
        items.add(
            uCheck(
                Item.ENABLE,
                BalgramStrings.get(R.string.TgWsProxyEnable),
                cfg.enabled,
                icon = R.drawable.outline_shield_check,
                searchable = false,
            ).apply {
                setEnabled(st.state != TgWsProxyStatus.State.UNAVAILABLE)
            }
        )
        statusContainer?.let { container ->
            statusTitleView?.text = BalgramStrings.get(R.string.TgWsProxyStatus)
            statusDetailView?.text = buildStatusDetail(st)
            items.add(UItem.asCustom(Item.STATUS_VIEW.id, container))
        }
        items.add(
            uButton(
                Item.ROUTE_MODE,
                BalgramStrings.get(R.string.TgWsProxyRouteMode),
                R.drawable.msg_list,
                value = TgWsProxyManager.getRouteModeLabel(cfg.routeMode),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.CUSTOM_CF,
                BalgramStrings.get(R.string.TgWsProxyCustomCf),
                R.drawable.msg_link2,
                value = cfg.customCloudflareDisplay().ifEmpty {
                    BalgramStrings.get(R.string.TgWsProxyCustomCfDefault)
                },
                searchable = false,
            )
        )
        val cachedCount = cfg.cfAutoDomains.size
        val countValue = if (cachedCount > 0) "${BalgramStrings.get(R.string.TgWsProxyDomainsCount)}: $cachedCount" else null
        items.add(
            uButton(
                Item.UPDATE_DOMAINS,
                BalgramStrings.get(R.string.TgWsProxyUpdateDomains),
                R.drawable.msg_download,
                value = countValue,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.RECONNECT,
                BalgramStrings.get(R.string.TgWsProxyReconnect),
                R.drawable.msg_retry,
                searchable = false,
            ).apply {
                setEnabled(cfg.enabled && st.state != TgWsProxyStatus.State.UNAVAILABLE)
            }
        )
        items.add(
            uButton(
                Item.TELEGRAM_PROXY_SETTINGS,
                BalgramStrings.get(R.string.TgWsProxyTelegramProxySettings),
                R.drawable.msg_settings,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.TgWsProxyInfo)))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.TgWsProxyLogs)))
        logContainer?.let { container ->
            logTextView?.text = currentLogText()
            items.add(UItem.asCustom(Item.LOG_VIEW.id, container))
        }
        items.add(
            uButton(
                Item.COPY_LOG,
                BalgramStrings.get(R.string.TgWsProxyCopyLog),
                R.drawable.msg_copy,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.CLEAR_LOG,
                BalgramStrings.get(R.string.TgWsProxyClearLog),
                R.drawable.msg_delete,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.TgWsProxyFooter)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        when (Item.entries[item.id - 1]) {
            Item.ENABLE -> {
                val next = !TgWsProxyManager.getConfig().enabled
                TgWsProxyManager.setEnabled(next)
                listView.adapter?.update(true)
            }
            Item.ROUTE_MODE -> showRouteModeDialog()
            Item.CUSTOM_CF -> showCustomCloudflareDialog()
            Item.UPDATE_DOMAINS -> {
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_download,
                    BalgramStrings.get(R.string.TgWsProxyUpdatingDomains),
                ).show()
                TgWsProxyManager.refreshDomains { ok, count ->
                    if (fragmentView == null) return@refreshDomains
                    listView.adapter?.update(true)
                    val msg = if (ok) {
                        "${BalgramStrings.get(R.string.TgWsProxyDomainsUpdated)} ($count)"
                    } else {
                        BalgramStrings.get(R.string.TgWsProxyDomainsUpdateFailed)
                    }
                    BulletinFactory.of(this).createSimpleBulletin(
                        if (ok) R.drawable.msg_download else R.drawable.msg_info,
                        msg,
                    ).show()
                }
            }
            Item.RECONNECT -> {
                TgWsProxyManager.reconnect()
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_retry,
                    BalgramStrings.get(R.string.TgWsProxyReconnecting),
                ).show()
            }
            Item.TELEGRAM_PROXY_SETTINGS -> presentFragment(ProxyListActivity())
            Item.COPY_LOG -> {
                val full = TgWsProxyManager.getRecentLogs().joinToString("\n")
                    .ifEmpty { BalgramStrings.get(R.string.TgWsProxyLogsEmpty) }
                AndroidUtilities.addToClipboard(full)
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_copy,
                    BalgramStrings.get(R.string.TgWsProxyLogCopied),
                ).show()
            }
            Item.CLEAR_LOG -> {
                TgWsProxyManager.clearLogs()
                logTextView?.text = currentLogText()
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_delete,
                    BalgramStrings.get(R.string.TgWsProxyLogCleared),
                ).show()
            }
            Item.STATUS_VIEW, Item.LOG_VIEW -> Unit
        }
    }

    private fun showRouteModeDialog() {
        val act = parentActivity ?: return
        val modes = arrayOf(
            TgWsProxyConfig.MODE_AUTO,
            TgWsProxyConfig.MODE_CLOUDFLARE,
            TgWsProxyConfig.MODE_DIRECT_WSS,
        )
        val labels = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.TgWsProxyRouteAuto),
            BalgramStrings.get(R.string.TgWsProxyRouteCloudflare),
            BalgramStrings.get(R.string.TgWsProxyRouteDirect),
        )
        val builder = AlertDialog.Builder(act, resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.TgWsProxyRouteMode))
        builder.setItems(labels) { _, which ->
            TgWsProxyManager.setRouteMode(modes[which])
            listView.adapter?.update(true)
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        showDialog(builder.create())
    }

    private fun showCustomCloudflareDialog() {
        val act = parentActivity ?: return
        val current = TgWsProxyManager.getConfig().customCloudflareDisplay()
        val container = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(8f), AndroidUtilities.dp(24f), AndroidUtilities.dp(4f))
        }
        val hintView = TextView(act).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(Theme.getColor(Theme.key_dialogTextGray2, resourceProvider))
            text = BalgramStrings.get(R.string.TgWsProxyCustomCfHint)
        }
        val input = EditTextBoldCursor(act).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourceProvider))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, resourceProvider))
            hint = "example.com / https://worker.workers.dev"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(false)
            maxLines = 3
            setText(current)
            setSelection(text?.length ?: 0)
        }
        container.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))
        container.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val builder = AlertDialog.Builder(act, resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.TgWsProxyCustomCf))
        builder.setView(container)
        builder.setPositiveButton(BalgramStrings.get(R.string.TgWsProxySave)) { _, _ ->
            TgWsProxyManager.setCustomCloudflareEndpoint(input.text?.toString() ?: "")
            listView.adapter?.update(true)
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        showDialog(builder.create())
    }

    private fun currentLogText(): String {
        val text = TgWsProxyManager.getRecentLogsText(50)
        return text.ifEmpty { BalgramStrings.get(R.string.TgWsProxyLogsEmpty) }
    }

    private fun buildStatusDetail(st: TgWsProxyStatus): String {
        val parts = ArrayList<String>(4)
        parts.add(TgWsProxyManager.getShortStatus())
        val endpoint = st.endpoint()
        if (endpoint.isNotEmpty()) {
            parts.add(endpoint)
        }
        if (st.route.isNotEmpty()) {
            parts.add("${st.networkProfile} · ${st.route}")
        }
        if (st.state == TgWsProxyStatus.State.RUNNING) {
            parts.add("↑ ${TgWsProxyStatus.formatBytes(st.txBytes)}  ↓ ${TgWsProxyStatus.formatBytes(st.rxBytes)} · conn ${st.activeConnections}")
        }
        if (st.lastError.isNotEmpty() && st.state != TgWsProxyStatus.State.RUNNING) {
            parts.add(st.lastError)
        }
        return parts.joinToString("\n")
    }
}
