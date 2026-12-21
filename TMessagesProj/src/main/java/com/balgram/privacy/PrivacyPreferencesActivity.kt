package com.balgram.privacy

import android.app.Activity
import android.content.Intent
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.TextView
import com.balgram.preferences.BalgramMenuCardCell
import com.balgram.stats.BalgramStatsManager
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class PrivacyPreferencesActivity :
    BasePreferencesActivity(),
    GhostModeConfig.Listener,
    BalgramPrivacyConfig.Listener {

    companion object {
        private const val REQ_EXPORT_DB = 4101
        private const val REQ_IMPORT_DB = 4102
    }

    enum class Item {
        GHOST_MODE,
        SAVE_LAST_SEEN,
        SAVE_READ_DATE,
        FORWARD_PROTECTED,
        HIDE_PHONE_SPOILER,
        BOT_ACCOUNT,
        ANON_STATS,
        EXPORT_DB,
        IMPORT_DB,
        CLEAR_DB,
        DISABLE_ALL;

        val id: Int = ordinal + 1
    }

    private var dbSizeBytes: Long = 0L
    private var handlingLocalToggle = false

    override fun getTitle(): String = BalgramStrings.get(R.string.BalgramPrivacy)

    override fun onFragmentCreate(): Boolean {
        GhostModeConfig.addListener(this)
        BalgramPrivacyConfig.addListener(this)
        refreshDbSize()
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        GhostModeConfig.removeListener(this)
        BalgramPrivacyConfig.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun createView(context: android.content.Context): View {
        val view = super.createView(context)
        listView.setAdaptiveOverScroll()
        return view
    }

    override fun onResume() {
        super.onResume()
        refreshDbSize()
    }

    override fun onGhostModeChanged() {
        if (!handlingLocalToggle && fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    override fun onPrivacyConfigChanged() {
        if (!handlingLocalToggle && fragmentView != null) {
            listView.adapter?.update(true)
        }
    }

    private fun refreshDbSize() {
        BalgramPrivacyDb.getDatabaseSizeBytesAsync { bytes ->
            if (dbSizeBytes != bytes) {
                dbSizeBytes = bytes
                if (fragmentView != null) {
                    listView.adapter?.update(true)
                }
            }
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramGhostShortTitle)))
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

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramPrivacyActivityHeader)))
        items.add(
            uCheck(
                Item.SAVE_LAST_SEEN,
                BalgramStrings.get(R.string.BalgramSaveLastSeen),
                BalgramPrivacyConfig.saveLastSeen,
                searchable = false,
            )
        )
        items.add(
            uCheck(
                Item.SAVE_READ_DATE,
                BalgramStrings.get(R.string.BalgramSaveReadDate),
                BalgramPrivacyConfig.saveReadDate,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramPrivacyForwardHeader)))
        items.add(
            uCheck(
                Item.FORWARD_PROTECTED,
                BalgramStrings.get(R.string.BalgramForwardProtected),
                BalgramPrivacyConfig.allowForwardProtected,
                subtext = BalgramStrings.get(R.string.BalgramForwardProtectedSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramPrivacyProtectionHeader)))
        items.add(
            uCheck(
                Item.HIDE_PHONE_SPOILER,
                BalgramStrings.get(R.string.BalgramHidePhoneSpoiler),
                BalgramPrivacyConfig.hidePhoneSpoiler,
                subtext = BalgramStrings.get(R.string.BalgramHidePhoneSpoilerSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(
            uButton(
                Item.BOT_ACCOUNT,
                BalgramStrings.get(R.string.BalgramBotAccount),
                icon = R.drawable.msg_bot,
                subtext = buildBotAccountSubtitle(),
                searchable = false,
            )
        )
        items.add(
            uCheck(
                Item.ANON_STATS,
                BalgramStrings.get(R.string.BalgramStatsToggle),
                BalgramStatsManager.enabled,
                subtext = BalgramStrings.get(R.string.BalgramStatsToggleSub),
                searchable = false,
                multiline = true,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.BalgramPrivacyDbHeader)))
        items.add(
            uButton(
                Item.EXPORT_DB,
                BalgramStrings.get(R.string.BalgramExportPrivacyDb),
                icon = R.drawable.msg_shareout,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.IMPORT_DB,
                BalgramStrings.get(R.string.BalgramImportPrivacyDb),
                icon = R.drawable.msg_download,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.CLEAR_DB,
                BalgramStrings.get(R.string.BalgramClearPrivacyDb),
                icon = R.drawable.msg_delete,
                value = BalgramPrivacyDb.formatSize(dbSizeBytes),
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.DISABLE_ALL,
                BalgramStrings.get(R.string.BalgramDisableAllPrivacy),
                icon = R.drawable.msg_reset,
                red = true,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        handlingLocalToggle = true
        try {
            when (item.id) {
                Item.GHOST_MODE.id -> presentFragment(GhostModePreferencesActivity())
                Item.SAVE_LAST_SEEN.id -> toggleBooleanSettingAndRefresh(item) {
                    BalgramPrivacyConfig.saveLastSeen = it
                }
                Item.SAVE_READ_DATE.id -> toggleBooleanSettingAndRefresh(item) {
                    BalgramPrivacyConfig.saveReadDate = it
                }
                Item.FORWARD_PROTECTED.id -> toggleBooleanSettingAndRefresh(item) {
                    BalgramPrivacyConfig.allowForwardProtected = it
                }
                Item.HIDE_PHONE_SPOILER.id -> toggleBooleanSettingAndRefresh(item) {
                    BalgramPrivacyConfig.hidePhoneSpoiler = it
                }
                Item.BOT_ACCOUNT.id -> openBotAccountDialog()
                Item.ANON_STATS.id -> toggleBooleanSettingAndRefresh(item) {
                    BalgramStatsManager.enabled = it
                }
                Item.EXPORT_DB.id -> launchExportDatabase()
                Item.IMPORT_DB.id -> launchImportDatabase()
                Item.CLEAR_DB.id -> showClearDatabaseDialog()
                Item.DISABLE_ALL.id -> showDisableAllDialog()
            }
        } finally {
            handlingLocalToggle = false
        }
    }

    private fun openBotAccountDialog() {
        val ctx = context ?: return
        BalgramBotAccountDialog.show(
            context = ctx,
            resourcesProvider = resourceProvider,
            selectedMode = BalgramPrivacyConfig.resolveEffectiveBotAccountMode(),
            selectedUserId = BalgramPrivacyConfig.botAccountUserId,
        ) { mode, userId ->
            BalgramPrivacyConfig.setBotAccount(mode, userId)
            if (fragmentView != null) {
                listView.adapter?.update(true)
            }
        }
    }

    private fun launchExportDatabase() {
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "balgram_privacy_backup.db")
            }
            startActivityForResult(intent, REQ_EXPORT_DB)
        } catch (_: Throwable) {
            BulletinFactory.of(this).createSimpleBulletin(
                R.drawable.msg_info,
                BalgramStrings.get(R.string.BalgramExportPrivacyDbFailed),
            ).show()
        }
    }

    private fun launchImportDatabase() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT_DB)
        } catch (_: Throwable) {
            BulletinFactory.of(this).createSimpleBulletin(
                R.drawable.msg_info,
                BalgramStrings.get(R.string.BalgramImportPrivacyDbFailed),
            ).show()
        }
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val ctx = context ?: return
        when (requestCode) {
            REQ_EXPORT_DB -> {
                BalgramPrivacyDb.exportTo(ctx, uri) { ok ->
                    if (fragmentView == null) return@exportTo
                    BulletinFactory.of(this).createSimpleBulletin(
                        if (ok) R.drawable.outline_shield_check else R.drawable.msg_info,
                        BalgramStrings.get(
                            if (ok) R.string.BalgramExportPrivacyDbDone else R.string.BalgramExportPrivacyDbFailed
                        ),
                    ).show()
                    refreshDbSize()
                }
            }
            REQ_IMPORT_DB -> {
                BalgramPrivacyDb.importFrom(ctx, uri) { ok ->
                    if (fragmentView == null) return@importFrom
                    BulletinFactory.of(this).createSimpleBulletin(
                        if (ok) R.drawable.outline_shield_check else R.drawable.msg_info,
                        BalgramStrings.get(
                            if (ok) R.string.BalgramImportPrivacyDbDone else R.string.BalgramImportPrivacyDbFailed
                        ),
                    ).show()
                    refreshDbSize()
                }
            }
        }
    }

    private fun showClearDatabaseDialog() {
        val ctx = parentActivity ?: return
        val builder = AlertDialog.Builder(ctx, resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramClearPrivacyDb))
        builder.setMessage(BalgramStrings.get(R.string.BalgramClearPrivacyDbConfirm))
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        builder.setPositiveButton(BalgramStrings.get(R.string.BalgramClearAction)) { _, _ ->
            BalgramPrivacyDb.clearAll {
                dbSizeBytes = BalgramPrivacyDb.getDatabaseSizeBytes()
                if (fragmentView != null) {
                    listView.adapter?.update(true)
                    BulletinFactory.of(this).createSimpleBulletin(
                        R.drawable.msg_delete,
                        BalgramStrings.get(R.string.BalgramClearPrivacyDbDone),
                    ).show()
                }
            }
        }
        val dialog = builder.create()
        showDialog(dialog)
        (dialog.getButton(AlertDialog.BUTTON_POSITIVE) as? TextView)
            ?.setTextColor(Theme.getColor(Theme.key_text_RedBold, resourceProvider))
    }

    private fun showDisableAllDialog() {
        val ctx = parentActivity ?: return
        val builder = AlertDialog.Builder(ctx, resourceProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramDisableAllPrivacy))
        builder.setMessage(BalgramStrings.get(R.string.BalgramDisableAllPrivacyConfirm))
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        builder.setPositiveButton(BalgramStrings.get(R.string.BalgramDisableAction)) { _, _ ->
            BalgramPrivacyConfig.disableAllPrivacy()
            if (fragmentView != null) {
                listView.adapter?.update(true)
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_reset,
                    BalgramStrings.get(R.string.BalgramDisableAllPrivacyDone),
                ).show()
            }
        }
        val dialog = builder.create()
        showDialog(dialog)
        (dialog.getButton(AlertDialog.BUTTON_POSITIVE) as? TextView)
            ?.setTextColor(Theme.getColor(Theme.key_text_RedBold, resourceProvider))
    }

    private fun buildBotAccountSubtitle(): CharSequence {
        val base = BalgramStrings.get(R.string.BalgramBotAccountSub)
        val value = BalgramPrivacyController.getCurrentBotAccountDisplayLabel()
        val accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourceProvider)
        return SpannableStringBuilder(base).apply {
            append("\n")
            val start = length
            append(value)
            if (accent != 0) {
                setSpan(ForegroundColorSpan(accent), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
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
