package com.balgram.chats

import android.content.DialogInterface
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper

/**
 * Dialog that prompts for a numeric message ID and jumps to it in the active [ChatActivity].
 */
object BalgramJumpToMessageDialog {

    @JvmStatic
    fun show(fragment: ChatActivity) {
        val context = fragment.parentActivity ?: return
        val provider = fragment.resourceProvider

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(8f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(4f),
            )
        }

        val input = EditTextBoldCursor(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, provider))
            setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, provider))
            setCursorSize(AndroidUtilities.dp(20f))
            setCursorWidth(1.5f)
            setLineColors(
                Theme.getColor(Theme.key_windowBackgroundWhiteInputField, provider),
                Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, provider),
                Theme.getColor(Theme.key_text_RedRegular, provider),
            )
            hint = BalgramStrings.get(R.string.BalgramGoToMessageHint)
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            gravity = Gravity.CENTER_VERTICAL
            setSingleLine(true)
            maxLines = 1
        }
        container.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36))

        val builder = AlertDialog.Builder(context, provider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramGoToMessage))
        builder.setView(container)
        builder.setPositiveButton(BalgramStrings.get(R.string.BalgramGoToMessageOpen), null)
        builder.setNegativeButton(BalgramStrings.get(R.string.BalgramGoToMessageClose)) { dialog, _ ->
            AndroidUtilities.hideKeyboard(input)
            dialog.dismiss()
        }

        val dialog = builder.create()
        dialog.setOnDismissListener {
            AndroidUtilities.hideKeyboard(input)
        }

        val submit = {
            val raw = input.text?.toString()?.trim().orEmpty()
            val messageId = raw.toIntOrNull()
            if (messageId == null || messageId <= 0) {
                AndroidUtilities.shakeView(input)
            } else {
                AndroidUtilities.hideKeyboard(input)
                dialog.dismiss()
                fragment.scrollToMessageId(messageId, 0, true, 0, true, 0)
            }
        }

        input.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event != null && event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_ENTER
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO || isEnter) {
                submit()
                true
            } else {
                false
            }
        }

        fragment.showDialog(dialog)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            submit()
        }
        AndroidUtilities.runOnUIThread({
            input.requestFocus()
            AndroidUtilities.showKeyboard(input)
        }, 60)
    }
}
