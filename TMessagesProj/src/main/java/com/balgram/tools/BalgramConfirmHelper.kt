package com.balgram.tools

import android.app.Activity
import android.content.Context
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.R
import org.telegram.messenger.UserObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme

object BalgramConfirmHelper {

    @JvmStatic
    fun confirmSticker(
        context: Context?,
        resourcesProvider: Theme.ResourcesProvider?,
        onConfirm: Runnable,
    ): Boolean {
        if (!BalgramToolsConfig.confirmStickers || context == null) return false
        showDialog(
            context = context,
            resourcesProvider = resourcesProvider,
            title = BalgramStrings.get(R.string.BalgramToolsConfirmStickerTitle),
            message = null,
            positiveText = BalgramStrings.get(R.string.BalgramToolsConfirmSend),
            onConfirm = onConfirm,
            onCancel = null,
        )
        return true
    }

    @JvmStatic
    fun confirmGif(
        context: Context?,
        resourcesProvider: Theme.ResourcesProvider?,
        onConfirm: Runnable,
    ): Boolean {
        if (!BalgramToolsConfig.confirmGifs || context == null) return false
        showDialog(
            context = context,
            resourcesProvider = resourcesProvider,
            title = BalgramStrings.get(R.string.BalgramToolsConfirmGifTitle),
            message = null,
            positiveText = BalgramStrings.get(R.string.BalgramToolsConfirmSend),
            onConfirm = onConfirm,
            onCancel = null,
        )
        return true
    }

    @JvmStatic
    fun confirmVoice(
        context: Context?,
        resourcesProvider: Theme.ResourcesProvider?,
        onConfirm: Runnable,
        onCancel: Runnable?,
    ): Boolean {
        if (!BalgramToolsConfig.confirmVoice || context == null) return false
        showDialog(
            context = context,
            resourcesProvider = resourcesProvider,
            title = BalgramStrings.get(R.string.BalgramToolsConfirmVoiceTitle),
            message = null,
            positiveText = BalgramStrings.get(R.string.BalgramToolsConfirmSend),
            onConfirm = onConfirm,
            onCancel = onCancel,
        )
        return true
    }

    @JvmStatic
    fun confirmRoundVideo(
        context: Context?,
        resourcesProvider: Theme.ResourcesProvider?,
        onConfirm: Runnable,
        onCancel: Runnable?,
    ): Boolean {
        if (!BalgramToolsConfig.confirmRound || context == null) return false
        showDialog(
            context = context,
            resourcesProvider = resourcesProvider,
            title = BalgramStrings.get(R.string.BalgramToolsConfirmRoundTitle),
            message = null,
            positiveText = BalgramStrings.get(R.string.BalgramToolsConfirmSend),
            onConfirm = onConfirm,
            onCancel = onCancel,
        )
        return true
    }

    private val bypassCallConfirm = ThreadLocal<Boolean>()

    @JvmStatic
    fun runWithoutCallConfirm(action: Runnable) {
        bypassCallConfirm.set(true)
        try {
            action.run()
        } finally {
            bypassCallConfirm.remove()
        }
    }

    /**
     * Option A: Native Telegram call confirmation already guards calls with `confirmed == false`.
     * This helper only guards calls that arrive with `confirmed == true` so there is never a
     * double dialog, and native Telegram behavior remains untouched when disabled.
     */
    @JvmStatic
    fun confirmAlreadyConfirmedCall(
        activity: Activity?,
        user: TLRPC.User?,
        videoCall: Boolean,
        onConfirm: Runnable,
    ): Boolean {
        if (bypassCallConfirm.get() == true) {
            bypassCallConfirm.remove()
            return false
        }
        if (!BalgramToolsConfig.confirmCalls || activity == null || user == null) return false
        val title = BalgramStrings.get(
            if (videoCall) R.string.BalgramToolsConfirmVideoCallTitle else R.string.BalgramToolsConfirmCallTitle
        )
        val message = String.format(
            BalgramStrings.get(R.string.BalgramToolsConfirmCallMessage),
            UserObject.getUserName(user),
        )
        showDialog(
            context = activity,
            resourcesProvider = null,
            title = title,
            message = message,
            positiveText = BalgramStrings.get(R.string.BalgramToolsConfirmCallBtn),
            onConfirm = {
                bypassCallConfirm.set(true)
                try {
                    onConfirm.run()
                } finally {
                    bypassCallConfirm.remove()
                }
            },
            onCancel = null,
        )
        return true
    }

    private fun showDialog(
        context: Context,
        resourcesProvider: Theme.ResourcesProvider?,
        title: String,
        message: String?,
        positiveText: String,
        onConfirm: Runnable,
        onCancel: Runnable?,
    ) {
        val handled = BooleanArray(1)
        val builder = AlertDialog.Builder(context, resourcesProvider)
        builder.setTitle(title)
        if (!message.isNullOrEmpty()) {
            builder.setMessage(message)
        }
        builder.setPositiveButton(positiveText) { _, _ ->
            if (!handled[0]) {
                handled[0] = true
                onConfirm.run()
            }
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel)) { _, _ ->
            if (!handled[0]) {
                handled[0] = true
                onCancel?.run()
            }
        }
        builder.setOnCancelListener {
            if (!handled[0]) {
                handled[0] = true
                onCancel?.run()
            }
        }
        try {
            val dialog = builder.create()
            dialog.setOnDismissListener {
                if (!handled[0]) {
                    handled[0] = true
                    onCancel?.run()
                }
            }
            dialog.show()
        } catch (_: Throwable) {
            onConfirm.run()
        }
    }
}
