package com.balgram.privacy

import android.view.View
import com.balgram.preferences.BalgramMenuCardCell
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class PrivacyPreferencesActivity : BasePreferencesActivity(), GhostModeConfig.Listener {

    enum class Item {
        GHOST_MODE;

        val id: Int = ordinal + 1
    }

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
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.GHOST_MODE.id,
                R.drawable.balgram_ghost,
                0xFF43C59E.toInt(),
                BalgramStrings.get(R.string.BalgramGhostShortTitle),
                buildGhostSubtitle(),
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.GHOST_MODE.id -> presentFragment(GhostModePreferencesActivity())
        }
    }

    private fun buildGhostSubtitle(): String {
        val count = GhostModeConfig.enabledCount()
        if (count == 0) {
            return BalgramStrings.get(R.string.BalgramBypassDisabled)
        }
        return "${BalgramStrings.get(R.string.BalgramBypassEnabled)} · $count/5"
    }
}
