package com.balgram.proxy

import android.text.InputType
import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class TgWsProxyConnectionActivity : BasePreferencesActivity() {

    enum class Item {
        LISTEN_IP,
        LISTEN_PORT,
        WS_POOL_SIZE;

        val id: Int = ordinal + 1
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.TgWsProxySectionConnection)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val cfg = TgWsProxyManager.getConfig()
        items.add(
            uButton(
                Item.LISTEN_IP,
                BalgramStrings.get(R.string.TgWsProxyListenIp),
                R.drawable.msg_data,
                value = cfg.listenIp,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.LISTEN_PORT,
                BalgramStrings.get(R.string.TgWsProxyListenPort),
                R.drawable.msg_settings,
                value = if (cfg.port == 0) "Auto" else cfg.port.toString(),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.WS_POOL_SIZE,
                BalgramStrings.get(R.string.TgWsProxyWsPoolSize),
                R.drawable.msg_speed,
                value = cfg.wsPoolSize.toString(),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.TgWsProxyConnectionInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        val cfg = TgWsProxyManager.getConfig()
        when (Item.entries[item.id - 1]) {
            Item.LISTEN_IP -> TgWsProxyUi.showTextInputDialog(
                fragment = this,
                title = BalgramStrings.get(R.string.TgWsProxyListenIp),
                hint = "",
                initialValue = cfg.listenIp,
                inputHint = TgWsProxyConfig.DEFAULT_LISTEN_IP,
            ) { raw ->
                val ip = raw.trim().ifEmpty { TgWsProxyConfig.DEFAULT_LISTEN_IP }
                TgWsProxyManager.updateConfig { it.copy(listenIp = ip) }
                listView.adapter?.update(true)
            }

            Item.LISTEN_PORT -> TgWsProxyUi.showTextInputDialog(
                fragment = this,
                title = BalgramStrings.get(R.string.TgWsProxyListenPort),
                hint = BalgramStrings.get(R.string.TgWsProxyPortAuto),
                initialValue = cfg.port.toString(),
                inputHint = TgWsProxyConfig.DEFAULT_PORT.toString(),
                inputType = InputType.TYPE_CLASS_NUMBER,
            ) { raw ->
                val parsed = raw.trim().toIntOrNull()?.coerceIn(0, 65535) ?: TgWsProxyConfig.DEFAULT_PORT
                TgWsProxyManager.updateConfig { it.copy(port = parsed) }
                listView.adapter?.update(true)
            }

            Item.WS_POOL_SIZE -> TgWsProxyUi.showTextInputDialog(
                fragment = this,
                title = BalgramStrings.get(R.string.TgWsProxyWsPoolSize),
                hint = "0..${TgWsProxyConfig.MAX_WS_POOL_SIZE}",
                initialValue = cfg.wsPoolSize.toString(),
                inputHint = TgWsProxyConfig.DEFAULT_WS_POOL_SIZE.toString(),
                inputType = InputType.TYPE_CLASS_NUMBER,
            ) { raw ->
                val parsed = raw.trim().toIntOrNull()?.coerceIn(0, TgWsProxyConfig.MAX_WS_POOL_SIZE)
                    ?: TgWsProxyConfig.DEFAULT_WS_POOL_SIZE
                TgWsProxyManager.updateConfig { it.copy(wsPoolSize = parsed) }
                listView.adapter?.update(true)
            }
        }
    }
}
