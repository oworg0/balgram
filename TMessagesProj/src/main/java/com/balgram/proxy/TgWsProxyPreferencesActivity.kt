package com.balgram.proxy

import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.ProxyListActivity
import java.util.ArrayList

class TgWsProxyPreferencesActivity : BasePreferencesActivity(), TgWsProxyManager.Listener {

    enum class Item {
        ENABLE,
        CURRENT_CONFIG,
        CONNECTION,
        ROUTES,
        CLOUDFLARE,
        DIAGNOSTICS,
        RECONNECT,
        TELEGRAM_PROXY_SETTINGS;

        val id: Int = ordinal + 1
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramBypass)

    override fun createView(context: android.content.Context): View {
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        return view
    }

    override fun onFragmentCreate(): Boolean {
        TgWsProxyManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        TgWsProxyManager.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onTgWsProxyStatusChanged(status: TgWsProxyStatus) {
        if (fragmentView != null) {
            listView.adapter?.update(false)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val cfg = TgWsProxyManager.getConfig()
        val st = TgWsProxyManager.getStatus()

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
        items.add(
            TgWsProxyRow.InfoFactory.of(
                Item.CURRENT_CONFIG.id,
                R.drawable.msg_info,
                BalgramStrings.get(R.string.TgWsProxyCurrentConfig),
                buildCurrentConfigSubtitle(cfg, st),
            )
        )
        items.add(UItem.asShadow(buildStatusCaption(cfg, st)))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.TgWsProxySections)))
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.CONNECTION.id,
                R.drawable.msg_data,
                BalgramStrings.get(R.string.TgWsProxySectionConnection),
                BalgramStrings.get(R.string.TgWsProxySectionConnectionSub),
            )
        )
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.ROUTES.id,
                R.drawable.msg_folders,
                BalgramStrings.get(R.string.TgWsProxySectionRoutes),
                BalgramStrings.get(R.string.TgWsProxySectionRoutesSub),
            )
        )
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.CLOUDFLARE.id,
                R.drawable.msg_link2,
                BalgramStrings.get(R.string.TgWsProxySectionCloudflare),
                BalgramStrings.get(R.string.TgWsProxySectionCloudflareSub),
            )
        )
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.DIAGNOSTICS.id,
                R.drawable.msg_stats,
                BalgramStrings.get(R.string.TgWsProxySectionDiagnostics),
                BalgramStrings.get(R.string.TgWsProxySectionDiagnosticsSub),
            )
        )
        items.add(UItem.asShadow(null))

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
            Item.CONNECTION -> presentFragment(TgWsProxyConnectionActivity())
            Item.ROUTES -> presentFragment(TgWsProxyRoutesActivity())
            Item.CLOUDFLARE -> presentFragment(TgWsProxyCloudflareActivity())
            Item.DIAGNOSTICS -> presentFragment(TgWsProxyDiagnosticsActivity())
            Item.RECONNECT -> {
                TgWsProxyManager.reconnect()
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_retry,
                    BalgramStrings.get(R.string.TgWsProxyReconnecting),
                ).show()
            }
            Item.TELEGRAM_PROXY_SETTINGS -> presentFragment(ProxyListActivity())
            Item.CURRENT_CONFIG -> Unit
        }
    }

    private fun buildCurrentConfigSubtitle(cfg: TgWsProxyConfig, st: TgWsProxyStatus): String {
        val russian = BalgramStrings.isRussian()
        val netLabel = TgWsProxyStatus.networkProfileLabel(st.networkProfile, russian)
        val endpoint = st.endpoint().ifEmpty { "${cfg.clientConnectIp()}:${cfg.port}" }
        val routeLabel = TgWsProxyStatus.friendlyRouteName(st.route, russian)
            .ifEmpty { TgWsProxyManager.getRouteModeLabel(cfg.routeMode) }
        return "$netLabel · $endpoint\n$routeLabel"
    }

    private fun buildStatusCaption(cfg: TgWsProxyConfig, st: TgWsProxyStatus): String {
        val russian = BalgramStrings.isRussian()
        return when (st.state) {
            TgWsProxyStatus.State.RUNNING -> {
                val routeLabel = TgWsProxyStatus.friendlyRouteName(st.route, russian)
                val header = if (routeLabel.isNotEmpty()) {
                    "${BalgramStrings.get(R.string.TgWsProxyConnected)} · $routeLabel"
                } else {
                    "${BalgramStrings.get(R.string.TgWsProxyWaitingConnection)} · ${TgWsProxyManager.getRouteModeLabel(cfg.routeMode)}"
                }
                val tx = TgWsProxyStatus.formatBytes(st.txBytes, russian)
                val rx = TgWsProxyStatus.formatBytes(st.rxBytes, russian)
                "$header\n↑ $tx  ↓ $rx"
            }
            TgWsProxyStatus.State.ERROR -> {
                val base = TgWsProxyManager.getShortStatus()
                if (st.lastError.isNotEmpty()) "$base · ${st.lastError}" else base
            }
            else -> TgWsProxyManager.getShortStatus()
        }
    }
}
