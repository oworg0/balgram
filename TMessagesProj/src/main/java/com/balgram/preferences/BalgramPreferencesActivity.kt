package com.balgram.preferences

import android.view.View
import com.balgram.proxy.TgWsProxyManager
import com.balgram.proxy.TgWsProxyPreferencesActivity
import com.balgram.proxy.TgWsProxyStatus
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class BalgramPreferencesActivity : BasePreferencesActivity(), TgWsProxyManager.Listener {

    enum class Item {
        TG_WS_PROXY;

        val id: Int = ordinal + 1
    }

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramPreferences)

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
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramBypass)))
        items.add(
            uButton(
                Item.TG_WS_PROXY,
                BalgramStrings.get(R.string.TgWsProxy),
                R.drawable.outline_shield_check,
                value = TgWsProxyManager.getShortStatus(),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id == Item.TG_WS_PROXY.id) {
            presentFragment(TgWsProxyPreferencesActivity())
        }
    }
}
