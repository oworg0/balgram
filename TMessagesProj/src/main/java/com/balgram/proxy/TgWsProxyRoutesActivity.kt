package com.balgram.proxy

import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class TgWsProxyRoutesActivity : BasePreferencesActivity() {

    enum class Item {
        ROUTE_MODE,
        WIFI_PROFILE,
        MOBILE_PROFILE,
        TCP_FALLBACK;

        val id: Int = ordinal + 1
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.TgWsProxySectionRoutes)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val cfg = TgWsProxyManager.getConfig()

        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.ROUTE_MODE.id,
                R.drawable.msg_list,
                BalgramStrings.get(R.string.TgWsProxyRouteMode),
                TgWsProxyManager.getRouteModeLabel(cfg.routeMode),
            )
        )
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.WIFI_PROFILE.id,
                R.drawable.msg_folders,
                BalgramStrings.get(R.string.TgWsProxyWifiProfile),
                TgWsProxyUi.routeOrderLabel(cfg.wifiRouteOrder),
            )
        )
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.MOBILE_PROFILE.id,
                R.drawable.msg_data,
                BalgramStrings.get(R.string.TgWsProxyMobileProfile),
                TgWsProxyUi.routeOrderLabel(cfg.mobileRouteOrder),
            )
        )
        items.add(
            uCheck(
                Item.TCP_FALLBACK,
                BalgramStrings.get(R.string.TgWsProxyTcpFallback),
                cfg.tcpFallback,
                subtext = BalgramStrings.get(R.string.TgWsProxyTcpFallbackSub),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.TgWsProxyRoutesInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        when (Item.entries[item.id - 1]) {
            Item.ROUTE_MODE -> showRouteModeDialog()
            Item.WIFI_PROFILE -> showPresetDialog(isWifi = true)
            Item.MOBILE_PROFILE -> showPresetDialog(isWifi = false)
            Item.TCP_FALLBACK -> {
                val next = !TgWsProxyManager.getConfig().tcpFallback
                TgWsProxyManager.updateConfig { it.copy(tcpFallback = next) }
                listView.adapter?.update(true)
            }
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

    private fun showPresetDialog(isWifi: Boolean) {
        val act = parentActivity ?: return
        val labels = TgWsProxyUi.ROUTE_PRESETS.map<Pair<Int, List<String>>, CharSequence> {
            BalgramStrings.get(it.first)
        }.toTypedArray()
        val builder = AlertDialog.Builder(act, resourceProvider)
        builder.setTitle(
            BalgramStrings.get(if (isWifi) R.string.TgWsProxyWifiProfile else R.string.TgWsProxyMobileProfile)
        )
        builder.setItems(labels) { _, which ->
            val order = TgWsProxyUi.ROUTE_PRESETS[which].second
            TgWsProxyManager.updateConfig { cfg ->
                if (isWifi) cfg.copy(wifiRouteOrder = order) else cfg.copy(mobileRouteOrder = order)
            }
            listView.adapter?.update(true)
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        showDialog(builder.create())
    }
}
