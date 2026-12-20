package com.balgram.proxy

import android.text.InputType
import android.view.View
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale

class TgWsProxyCloudflareActivity : BasePreferencesActivity() {

    enum class Item {
        CUSTOM_CF,
        DOMAINS_CACHE,
        UPDATE_DOMAINS,
        RESET_CUSTOM;

        val id: Int = ordinal + 1
    }

    private val dateFormat = SimpleDateFormat("dd.MM HH:mm", Locale.US)

    override fun getTitle(): String = BalgramStrings.get(R.string.TgWsProxySectionCloudflare)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val cfg = TgWsProxyManager.getConfig()
        items.add(
            TgWsProxyRow.ClickableFactory.of(
                Item.CUSTOM_CF.id,
                R.drawable.msg_link2,
                BalgramStrings.get(R.string.TgWsProxyCustomCf),
                formatCustomSubtitle(cfg),
            )
        )
        items.add(
            TgWsProxyRow.InfoFactory.of(
                Item.DOMAINS_CACHE.id,
                R.drawable.msg_info,
                BalgramStrings.get(R.string.TgWsProxyDomainsCache),
                formatCacheSubtitle(cfg),
            )
        )
        items.add(
            uButton(
                Item.UPDATE_DOMAINS,
                BalgramStrings.get(R.string.TgWsProxyUpdateDomains),
                R.drawable.msg_download,
                searchable = false,
            )
        )
        if (cfg.customCloudflareDisplay().isNotEmpty()) {
            items.add(
                uButton(
                    Item.RESET_CUSTOM,
                    BalgramStrings.get(R.string.TgWsProxyResetCustomCf),
                    R.drawable.msg_reset,
                    red = true,
                    searchable = false,
                )
            )
        }
        items.add(UItem.asShadow(BalgramStrings.get(R.string.TgWsProxyCloudflareInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        when (Item.entries[item.id - 1]) {
            Item.CUSTOM_CF -> TgWsProxyUi.showTextInputDialog(
                fragment = this,
                title = BalgramStrings.get(R.string.TgWsProxyCustomCf),
                hint = BalgramStrings.get(R.string.TgWsProxyCustomCfHint),
                initialValue = TgWsProxyManager.getConfig().customCloudflareDisplay(),
                inputHint = "example.com / https://worker.workers.dev",
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_URI,
                maxLines = 3,
            ) { value ->
                TgWsProxyManager.setCustomCloudflareEndpoint(value)
                listView.adapter?.update(true)
            }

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

            Item.RESET_CUSTOM -> {
                TgWsProxyManager.setCustomCloudflareEndpoint("")
                listView.adapter?.update(true)
            }

            Item.DOMAINS_CACHE -> Unit
        }
    }

    private fun formatCustomSubtitle(cfg: TgWsProxyConfig): String =
        cfg.customCloudflareDisplay().ifEmpty {
            BalgramStrings.get(R.string.TgWsProxyCustomCfDefault)
        }

    private fun formatCacheSubtitle(cfg: TgWsProxyConfig): String {
        val count = cfg.cfAutoDomains.size
        if (count <= 0) {
            return BalgramStrings.get(R.string.TgWsProxyDomainsEmpty)
        }
        val base = "${BalgramStrings.get(R.string.TgWsProxyDomainsCount)}: $count"
        return if (cfg.cfAutoDomainsUpdatedAtMs > 0L) {
            "$base · ${dateFormat.format(Date(cfg.cfAutoDomainsUpdatedAtMs))}"
        } else {
            base
        }
    }
}
