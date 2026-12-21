package com.balgram.stt

import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.speech.utils.MediaLoader
import com.exteragram.messenger.utils.chats.ChatUtils
import org.telegram.messenger.AccountInstance
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.DialogObject
import org.telegram.messenger.FileLog
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.TranscribeButton
import java.io.File
import java.util.ArrayList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Coordinates voice/video message transcription across registered [BalgramSttProvider]s.
 */
object BalgramSttManager {

    private val providers: List<BalgramSttProvider> = listOf(
        GroqWhisperSttProvider(),
    )

    private val activeKeys = ConcurrentHashMap.newKeySet<String>()

    private val executor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "BalgramStt").apply { isDaemon = true }
    }

    @JvmStatic
    fun getProviders(): List<BalgramSttProvider> = providers

    @JvmStatic
    fun getCurrentProvider(): BalgramSttProvider {
        val targetId = BalgramSttConfig.providerId
        return providers.firstOrNull { it.id == targetId } ?: providers.first()
    }

    @JvmStatic
    fun isEnabled(): Boolean = BalgramSttConfig.enabled

    @JvmStatic
    fun shouldIntercept(account: Int): Boolean {
        if (!BalgramSttConfig.enabled) return false
        return !UserConfig.getInstance(account).isPremium
    }

    @JvmStatic
    fun isRecognizing(messageObject: MessageObject?): Boolean {
        if (messageObject == null) return false
        return activeKeys.contains(cacheKey(messageObject))
    }

    @JvmStatic
    fun getLanguageLabel(lang: String = BalgramSttConfig.language): String = when (lang) {
        BalgramSttConfig.LANG_RU -> BalgramStrings.get(R.string.BalgramSttLangRu)
        BalgramSttConfig.LANG_EN -> BalgramStrings.get(R.string.BalgramSttLangEn)
        else -> BalgramStrings.get(R.string.BalgramSttLangAuto)
    }

    @JvmStatic
    fun appendMenuOption(
        primaryMessage: MessageObject?,
        items: ArrayList<CharSequence>,
        options: ArrayList<Int>,
        icons: ArrayList<Int>,
        optionId: Int,
    ) {
        if (!BalgramSttConfig.enabled || primaryMessage == null || !primaryMessage.isSent) return
        if (!primaryMessage.isVoice && !primaryMessage.isRoundVideo) return
        val isOpen = primaryMessage.messageOwner != null &&
            primaryMessage.messageOwner.voiceTranscriptionOpen &&
            primaryMessage.messageOwner.voiceTranscriptionFinal &&
            TranscribeButton.isVideoTranscriptionOpen(primaryMessage)
        val labelRes = if (isOpen) R.string.BalgramSttHideTranscription else R.string.BalgramSttTranscribeAction
        items.add(BalgramStrings.get(labelRes))
        options.add(optionId)
        icons.add(R.drawable.msg_text_outlined)
    }

    @JvmStatic
    fun handleMenuClick(fragment: BaseFragment?, messageObject: MessageObject?) {
        if (messageObject == null || messageObject.messageOwner == null || !messageObject.isSent) return
        val isOpen = messageObject.messageOwner.voiceTranscriptionOpen &&
            messageObject.messageOwner.voiceTranscriptionFinal &&
            TranscribeButton.isVideoTranscriptionOpen(messageObject)
        if (isOpen) {
            val account = messageObject.currentAccount
            val peer = MessagesController.getInstance(account).getInputPeer(messageObject.messageOwner.peer_id)
            val dialogId = DialogObject.getPeerDialogId(peer)
            val msgId = messageObject.messageOwner.id
            messageObject.messageOwner.voiceTranscriptionOpen = false
            MessagesStorage.getInstance(account)
                .updateMessageVoiceTranscriptionOpen(dialogId, msgId, messageObject.messageOwner)
            AndroidUtilities.runOnUIThread {
                NotificationCenter.getInstance(account).postNotificationName(
                    NotificationCenter.voiceTranscriptionUpdate,
                    messageObject,
                    null,
                    null,
                    false,
                    null,
                )
            }
            return
        }
        transcribe(messageObject, fragment, null)
    }

    @JvmStatic
    fun transcribe(
        messageObject: MessageObject,
        onCleanup: Runnable?,
    ) {
        transcribe(messageObject, null, onCleanup)
    }

    fun transcribe(
        messageObject: MessageObject,
        fragment: BaseFragment?,
        onCleanup: Runnable?,
    ) {
        val owner = messageObject.messageOwner ?: run {
            onCleanup?.run()
            return
        }
        val account = messageObject.currentAccount
        val key = cacheKey(messageObject)
        val fakeId = key.hashCode().toLong().let { if (it == 0L) 1L else kotlin.math.abs(it) }

        // 1. Reuse local cache instantly so scrolling/re-tapping never wastes an API call.
        val cached = BalgramSttCache.get(key)
        if (!cached.isNullOrEmpty()) {
            applySuccess(messageObject, fakeId, cached, onCleanup)
            return
        }

        val provider = getCurrentProvider()
        if (provider.requiresApiKey && BalgramSttConfig.groqApiKey.isBlank()) {
            finishWithError(
                messageObject,
                fragment,
                BalgramSttResult.Error(ErrorType.MISSING_API_KEY),
                onCleanup,
            )
            return
        }

        if (!activeKeys.add(key)) {
            return
        }

        // Notify UI immediately so the loading spinner starts even from context menu trigger.
        AndroidUtilities.runOnUIThread {
            NotificationCenter.getInstance(account).postNotificationName(
                NotificationCenter.voiceTranscriptionUpdate,
                messageObject,
            )
        }

        val list = ArrayList<MessageObject>(1).apply { add(messageObject) }
        try {
            MediaLoader.loadFiles(AccountInstance.getInstance(account), list) { _ ->
                executor.execute {
                    try {
                        val path = try {
                            ChatUtils.getInstance(account).getPathToMessage(messageObject)
                        } catch (_: Throwable) {
                            ChatUtils.getInstance().getPathToMessage(messageObject)
                        }
                        if (path.isNullOrEmpty()) {
                            activeKeys.remove(key)
                            finishWithError(
                                messageObject,
                                fragment,
                                BalgramSttResult.Error(ErrorType.FILE_NOT_FOUND),
                                onCleanup,
                            )
                            return@execute
                        }

                        val file = File(path)
                        val lang = BalgramSttConfig.language.takeIf { it != BalgramSttConfig.LANG_AUTO }
                        val result = provider.transcribe(file, lang)
                        activeKeys.remove(key)
                        when (result) {
                            is BalgramSttResult.Success -> {
                                BalgramSttCache.put(key, result.text)
                                applySuccess(messageObject, fakeId, result.text, onCleanup)
                            }
                            is BalgramSttResult.Error -> {
                                finishWithError(messageObject, fragment, result, onCleanup)
                            }
                        }
                    } catch (e: Throwable) {
                        FileLog.e("BalgramSttManager failed", e)
                        activeKeys.remove(key)
                        finishWithError(
                            messageObject,
                            fragment,
                            BalgramSttResult.Error(ErrorType.NETWORK_ERROR, e.localizedMessage),
                            onCleanup,
                        )
                    }
                }
            }
        } catch (e: Throwable) {
            FileLog.e("BalgramSttManager loadFiles failed", e)
            activeKeys.remove(key)
            finishWithError(
                messageObject,
                fragment,
                BalgramSttResult.Error(ErrorType.FILE_NOT_FOUND, e.localizedMessage),
                onCleanup,
            )
        }
    }

    private fun applySuccess(
        messageObject: MessageObject,
        transcriptionId: Long,
        text: String,
        onCleanup: Runnable?,
    ) {
        val owner = messageObject.messageOwner ?: return
        AndroidUtilities.runOnUIThread {
            TranscribeButton.openVideoTranscription(messageObject)
            owner.voiceTranscriptionId = transcriptionId
            owner.voiceTranscriptionOpen = true
            owner.voiceTranscriptionFinal = true
            onCleanup?.run()
            TranscribeButton.finishTranscription(messageObject, transcriptionId, text)
        }
    }

    private fun finishWithError(
        messageObject: MessageObject,
        fragment: BaseFragment?,
        error: BalgramSttResult.Error,
        onCleanup: Runnable?,
    ) {
        val account = messageObject.currentAccount
        val message = formatErrorMessage(error)
        AndroidUtilities.runOnUIThread {
            onCleanup?.run()
            NotificationCenter.getInstance(account).postNotificationName(
                NotificationCenter.voiceTranscriptionUpdate,
                messageObject,
            )
            try {
                if (fragment != null && fragment.fragmentView != null) {
                    BulletinFactory.of(fragment).createErrorBulletin(message).show()
                } else {
                    BulletinFactory.global().createErrorBulletin(message).show()
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun formatErrorMessage(error: BalgramSttResult.Error): String = when (error.errorType) {
        ErrorType.MISSING_API_KEY -> BalgramStrings.get(R.string.BalgramSttErrorNoKey)
        ErrorType.INVALID_API_KEY -> BalgramStrings.get(R.string.BalgramSttErrorInvalidKey)
        ErrorType.RATE_LIMITED -> BalgramStrings.get(R.string.BalgramSttErrorRateLimit)
        ErrorType.FILE_TOO_LARGE -> BalgramStrings.get(R.string.BalgramSttErrorTooLarge)
        ErrorType.FILE_NOT_FOUND -> BalgramStrings.get(R.string.BalgramSttErrorFileMissing)
        ErrorType.EMPTY_RESULT -> BalgramStrings.get(R.string.BalgramSttErrorEmpty)
        ErrorType.SERVER_ERROR -> {
            val base = BalgramStrings.get(R.string.BalgramSttErrorServer)
            if (!error.detail.isNullOrBlank()) "$base (${error.detail})" else base
        }
        ErrorType.NETWORK_ERROR -> {
            val base = BalgramStrings.get(R.string.BalgramSttErrorNetwork)
            if (!error.detail.isNullOrBlank()) "$base (${error.detail})" else base
        }
    }

    private fun cacheKey(messageObject: MessageObject): String {
        val peer = try {
            MessagesController.getInstance(messageObject.currentAccount)
                .getInputPeer(messageObject.messageOwner.peer_id)
        } catch (_: Throwable) {
            null
        }
        val dialogId = if (peer != null) DialogObject.getPeerDialogId(peer) else messageObject.dialogId
        return "${messageObject.currentAccount}_${dialogId}_${messageObject.id}"
    }
}
