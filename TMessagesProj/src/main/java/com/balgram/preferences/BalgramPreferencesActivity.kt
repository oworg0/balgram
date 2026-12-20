package com.balgram.preferences

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import com.balgram.premium.LocalPremiumPreferencesActivity
import com.balgram.privacy.PrivacyPreferencesActivity
import com.balgram.proxy.TgWsProxyManager
import com.balgram.proxy.TgWsProxyPreferencesActivity
import com.balgram.proxy.TgWsProxyStatus
import com.balgram.tools.ToolsPreferencesActivity
import com.balgram.ui.InterfacePreferencesActivity
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.ui.PluginsActivity
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.GeneralPreferencesActivity
import com.exteragram.messenger.preferences.OtherPreferencesActivity
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class BalgramPreferencesActivity :
    BasePreferencesActivity(),
    TgWsProxyManager.Listener,
    NotificationCenter.NotificationCenterDelegate {

    enum class Item {
        HEADER,
        GENERAL,
        APPEARANCE,
        CHATS,
        BYPASS,
        PRIVACY,
        INTERFACE,
        LOCAL_PREMIUM,
        TOOLS,
        PLUGINS,
        EXTERA,
        BALGRAM_INFO;

        val id: Int = ordinal + 1
    }

    private lateinit var headerCell: BalgramHeaderCell
    private var headerScrollController: BalgramActionBarBackdrop.Controller? = null

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramPreferences)

    override fun hasHeaderFade(): Boolean = false

    override fun getListTopPadding(topInset: Int): Int =
        topInset + ActionBar.getCurrentActionBarHeight() - dp(10f)

    override fun onFragmentCreate(): Boolean {
        TgWsProxyManager.addListener(this)
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        TgWsProxyManager.removeListener(this)
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxySettingsChanged)
        headerScrollController = null
        super.onFragmentDestroy()
    }

    override fun createView(context: Context): View {
        headerCell = BalgramHeaderCell(context, resourceProvider) {
            presentFragment(BalgramInfoPreferencesActivity())
        }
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

    override fun onTgWsProxyStatusChanged(status: TgWsProxyStatus) {
        if (fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        if (id == NotificationCenter.proxySettingsChanged && fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asCustomShadow(headerCell).setId(Item.HEADER.id))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramCategoryMain)))
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.GENERAL.id,
                R.drawable.msg_media,
                0xFF4EA4F6.toInt(),
                BalgramStrings.get(R.string.BalgramGeneralTitle),
                BalgramStrings.get(R.string.BalgramGeneralSub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.APPEARANCE.id,
                R.drawable.msg_theme,
                0xFFA67BF5.toInt(),
                getString(R.string.Appearance),
                BalgramStrings.get(R.string.BalgramAppearanceSub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.CHATS.id,
                R.drawable.msg_discussion,
                0xFF43C59E.toInt(),
                BalgramStrings.get(R.string.BalgramChatsTitle),
                BalgramStrings.get(R.string.BalgramChatsSub),
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramCategoryExtra)))
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.BYPASS.id,
                R.drawable.outline_shield_check,
                0xFFF5A623.toInt(),
                BalgramStrings.get(R.string.BalgramBypass),
                buildBypassSubtitle(),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.PRIVACY.id,
                R.drawable.settings_privacy,
                0xFF43C59E.toInt(),
                BalgramStrings.get(R.string.BalgramPrivacy),
                BalgramStrings.get(R.string.BalgramPrivacySub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.INTERFACE.id,
                R.drawable.msg_customize,
                0xFF7B8FF5.toInt(),
                BalgramStrings.get(R.string.BalgramInterface),
                BalgramStrings.get(R.string.BalgramInterfaceSub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.LOCAL_PREMIUM.id,
                R.drawable.msg_settings_premium,
                0xFF9C6BFF.toInt(),
                BalgramStrings.get(R.string.BalgramLocalPremium),
                BalgramStrings.get(R.string.BalgramLocalPremiumSub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.TOOLS.id,
                R.drawable.balgram_tools,
                0xFF34B3C1.toInt(),
                BalgramStrings.get(R.string.BalgramTools),
                BalgramStrings.get(R.string.BalgramToolsSub),
            )
        )
        if (PluginsController.isPluginEngineSupported()) {
            items.add(
                BalgramMenuCardCell.Factory.of(
                    Item.PLUGINS.id,
                    R.drawable.msg_plugins,
                    0xFFE86B9C.toInt(),
                    getString(R.string.Plugins),
                    BalgramStrings.get(R.string.BalgramPluginsSub),
                )
            )
        }
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramCategoryInfo)))
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.EXTERA.id,
                R.drawable.extera_brand_mark,
                0xFFEF433A.toInt(),
                BalgramStrings.get(R.string.BalgramExteraTitle),
                BalgramStrings.get(R.string.BalgramExteraSub),
            )
        )
        items.add(
            BalgramMenuCardCell.Factory.of(
                Item.BALGRAM_INFO.id,
                R.drawable.balgram_settings_icon,
                0xFF48C78E.toInt(),
                BalgramStrings.get(R.string.BalgramAppName),
                BalgramStrings.get(R.string.BalgramInfoSub),
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.GENERAL.id -> presentFragment(GeneralPreferencesActivity())
            Item.APPEARANCE.id -> presentFragment(AppearancePreferencesActivity())
            Item.CHATS.id -> presentFragment(ChatsPreferencesActivity())
            Item.BYPASS.id -> presentFragment(TgWsProxyPreferencesActivity())
            Item.PRIVACY.id -> presentFragment(PrivacyPreferencesActivity())
            Item.INTERFACE.id -> presentFragment(InterfacePreferencesActivity())
            Item.LOCAL_PREMIUM.id -> presentFragment(LocalPremiumPreferencesActivity())
            Item.TOOLS.id -> presentFragment(ToolsPreferencesActivity())
            Item.PLUGINS.id -> if (PluginsController.isPluginEngineSupported()) presentFragment(PluginsActivity())
            Item.EXTERA.id -> presentFragment(OtherPreferencesActivity())
            Item.BALGRAM_INFO.id -> presentFragment(BalgramInfoPreferencesActivity())
        }
    }

    private fun buildBypassSubtitle(): String {
        val cfg = TgWsProxyManager.getConfig()
        if (!cfg.enabled) {
            return BalgramStrings.get(R.string.BalgramBypassDisabled)
        }
        return "${BalgramStrings.get(R.string.BalgramBypassEnabled)} · ${TgWsProxyManager.getRouteModeLabel(cfg.routeMode)}"
    }
}
