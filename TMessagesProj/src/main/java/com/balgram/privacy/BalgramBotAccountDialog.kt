package com.balgram.privacy

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper

object BalgramBotAccountDialog {

    fun show(
        context: Context,
        resourcesProvider: Theme.ResourcesProvider?,
        selectedMode: Int,
        selectedUserId: Long,
        onSelected: (mode: Int, userId: Long) -> Unit,
    ) {
        val accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider).let {
            if (it != 0) it else Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
        }
        val normalText = Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider)
        val iconDefault = Theme.getColor(Theme.key_dialogIcon, resourcesProvider)
        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val selectedBg = Theme.multAlpha(accent, if (isDark) 0.16f else 0.10f)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        }

        val dialogHolder = arrayOfNulls<AlertDialog>(1)

        fun addStaticRow(
            @DrawableRes iconRes: Int,
            label: String,
            mode: Int,
        ) {
            val isSelected = selectedMode == mode
            val row = buildBaseRow(context, isSelected, selectedBg, resourcesProvider) {
                dialogHolder[0]?.dismiss()
                onSelected(mode, 0L)
            }
            val iconView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setImageResource(iconRes)
                colorFilter = PorterDuffColorFilter(if (isSelected) accent else iconDefault, PorterDuff.Mode.SRC_IN)
            }
            val titleView = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
                typeface = if (isSelected) AndroidUtilities.bold() else AndroidUtilities.regular()
                setTextColor(if (isSelected) accent else normalText)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            if (LocaleController.isRTL) {
                row.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 8, 0, 14, 0))
                row.addView(iconView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 0, 0, 4, 0))
            } else {
                row.addView(iconView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 4, 0, 0, 0))
                row.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 14, 0, 8, 0))
            }
            container.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48))
        }

        fun addAccountRow(accountIndex: Int, user: TLRPC.User) {
            val isSelected = selectedMode >= 0 && (
                (selectedUserId != 0L && user.id == selectedUserId) ||
                    (selectedUserId == 0L && selectedMode == accountIndex)
                )
            val row = buildBaseRow(context, isSelected, selectedBg, resourcesProvider) {
                dialogHolder[0]?.dismiss()
                onSelected(accountIndex, user.id)
            }
            val avatarDrawable = AvatarDrawable().apply {
                setInfo(user)
            }
            val avatarView = BackupImageView(context).apply {
                setRoundRadius(dp(14f))
                setForUserOrChat(user, avatarDrawable)
            }
            val titleView = TextView(context).apply {
                text = BalgramPrivacyController.formatAccountLabel(user)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
                typeface = if (isSelected) AndroidUtilities.bold() else AndroidUtilities.regular()
                setTextColor(if (isSelected) accent else normalText)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            if (LocaleController.isRTL) {
                row.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 8, 0, 14, 0))
                row.addView(avatarView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 0, 0, 4, 0))
            } else {
                row.addView(avatarView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 4, 0, 0, 0))
                row.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 14, 0, 8, 0))
            }
            container.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48))
        }

        addStaticRow(
            iconRes = R.drawable.msg_cancel,
            label = BalgramStrings.get(R.string.BalgramBotAccountCurrent),
            mode = BalgramPrivacyConfig.BOT_ACCOUNT_CURRENT,
        )
        addStaticRow(
            iconRes = R.drawable.msg_help,
            label = BalgramStrings.get(R.string.BalgramBotAccountAsk),
            mode = BalgramPrivacyConfig.BOT_ACCOUNT_ASK,
        )

        val accounts = BalgramPrivacyController.getAuthorizedAccounts()
        for (idx in accounts) {
            val user = UserConfig.getInstance(idx).currentUser ?: continue
            addAccountRow(idx, user)
        }

        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(container, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        }

        val builder = AlertDialog.Builder(context, resourcesProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramBotAccount))
        builder.setView(scrollView)
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        val dialog = builder.create()
        dialogHolder[0] = dialog
        dialog.show()
    }

    private fun buildBaseRow(
        context: Context,
        isSelected: Boolean,
        selectedBg: Int,
        resourcesProvider: Theme.ResourcesProvider?,
        onClick: () -> Unit,
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            isClickable = true
            isFocusable = true
            if (isSelected) {
                background = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(selectedBg)
                }
            } else {
                background = Theme.createRadSelectorDrawable(
                    Theme.getColor(Theme.key_dialogButtonSelector, resourcesProvider),
                    10,
                    10,
                )
            }
            setOnClickListener { onClick() }
        }
    }
}
