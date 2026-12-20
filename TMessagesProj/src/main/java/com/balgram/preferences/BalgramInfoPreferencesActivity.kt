package com.balgram.preferences

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.widget.TextView
import com.balgram.proxy.TgWsProxyConfig
import com.balgram.proxy.TgWsProxyManager
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class BalgramInfoPreferencesActivity : BasePreferencesActivity() {

    enum class Item {
        HEADER,
        VERSION,
        BASE,
        UPDATES,
        SOURCE,
        RESET;

        val id: Int = ordinal + 1
    }

    private lateinit var headerCell: BalgramHeaderCell

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramInfoTitle)

    override fun createView(context: Context): View {
        headerCell = BalgramHeaderCell(context, resourceProvider)
        return super.createView(context)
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
                icon = R.drawable.msg_fave,
                value = BalgramStrings.get(R.string.BalgramInfoBaseValue),
                searchable = false,
            )
        )
        items.add(UItem.asShadow(BalgramStrings.get(R.string.BalgramInfoDescription)))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramInfoLinksSection)))
        items.add(
            uButton(
                Item.UPDATES,
                BalgramStrings.get(R.string.BalgramInfoCheckUpdates),
                icon = R.drawable.msg_download,
                value = BalgramStrings.get(R.string.BalgramInfoCheckUpdatesSub),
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
            Item.RESET.id -> handleResetClick()
            Item.UPDATES.id, Item.SOURCE.id -> {
                BulletinFactory.of(this).createSimpleBulletin(
                    R.raw.info,
                    BalgramStrings.get(R.string.BalgramInfoCheckUpdatesSub),
                ).show()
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
