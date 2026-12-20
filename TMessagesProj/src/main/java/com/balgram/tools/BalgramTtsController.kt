package com.balgram.tools

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.BulletinFactory
import java.util.ArrayList
import java.util.Locale
import java.util.UUID

object BalgramTtsController {

    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializing = false
    private var pendingChunks: List<String>? = null
    private var pendingLocale: Locale? = null
    private var pendingFragment: BaseFragment? = null

    @Volatile
    private var currentSpeakingKey: String? = null

    @Volatile
    private var currentUtterancePrefix: String? = null

    @Volatile
    private var remainingUtterances = 0

    @JvmStatic
    fun isSpeaking(): Boolean = currentSpeakingKey != null

    @JvmStatic
    fun isSpeakingMessage(messageObject: MessageObject?): Boolean {
        if (messageObject == null) return false
        return currentSpeakingKey == messageKey(messageObject)
    }

    private fun messageKey(messageObject: MessageObject): String =
        "${messageObject.dialogId}_${messageObject.id}"

    @JvmStatic
    fun extractSpeakableText(
        messageObject: MessageObject?,
        groupedMessages: MessageObject.GroupedMessages? = null,
    ): String? {
        if (messageObject == null) return null
        val owner = messageObject.messageOwner
        val directCaption = messageObject.caption?.toString()?.trim()
        if (!directCaption.isNullOrEmpty()) return directCaption

        if (groupedMessages != null) {
            for (msg in groupedMessages.messages) {
                val c = msg?.caption?.toString()?.trim()
                if (!c.isNullOrEmpty()) return c
            }
        }

        val ownerMsg = owner?.message?.trim()
        if (!ownerMsg.isNullOrEmpty()) return ownerMsg

        val fallback = messageObject.messageText?.toString()?.trim()
        if (!fallback.isNullOrEmpty() && messageObject.type == MessageObject.TYPE_TEXT) return fallback

        return null
    }

    @JvmStatic
    fun appendMenuOption(
        primaryMessage: MessageObject?,
        items: ArrayList<CharSequence>,
        options: ArrayList<Int>,
        icons: ArrayList<Int>,
        optionId: Int,
    ) {
        if (!BalgramToolsConfig.ttsEnabled) return
        if (primaryMessage == null) return
        if (isSpeaking()) {
            items.add(BalgramStrings.get(R.string.BalgramToolsTtsStop))
            options.add(optionId)
            icons.add(R.drawable.filled_profile_stop_24)
            return
        }
        val text = extractSpeakableText(primaryMessage, null)
        if (text.isNullOrEmpty()) return
        items.add(BalgramStrings.get(R.string.BalgramToolsTtsSpeak))
        options.add(optionId)
        icons.add(R.drawable.filled_sound_on)
    }

    @JvmStatic
    fun handleMenuClick(
        fragment: BaseFragment?,
        selectedObject: MessageObject?,
        groupedMessages: MessageObject.GroupedMessages?,
    ) {
        if (isSpeaking()) {
            stop()
            return
        }
        val text = extractSpeakableText(selectedObject, groupedMessages)
        if (text.isNullOrEmpty()) {
            showError(fragment, BalgramStrings.get(R.string.BalgramToolsTtsNoText))
            return
        }
        speak(fragment, selectedObject, text)
    }

    @JvmStatic
    fun speak(fragment: BaseFragment?, messageObject: MessageObject?, rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) {
            showError(fragment, BalgramStrings.get(R.string.BalgramToolsTtsNoText))
            return
        }
        val ctx: Context = fragment?.parentActivity ?: ApplicationLoader.applicationContext ?: return

        val maxLen = try {
            TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3900)
        } catch (_: Throwable) {
            3500
        }
        val chunks = splitIntoChunks(text, maxLen)
        if (chunks.isEmpty()) return

        val locale = detectLocale(text)
        val msgKey = messageObject?.let { messageKey(it) } ?: "manual"

        synchronized(lock) {
            stopInternalLocked()
            currentSpeakingKey = msgKey
            if (tts != null && ttsReady) {
                enqueueChunksLocked(fragment, chunks, locale)
                return
            }
            pendingChunks = chunks
            pendingLocale = locale
            pendingFragment = fragment
            if (ttsInitializing) return
            ttsInitializing = true
            ttsReady = false
            try {
                tts = TextToSpeech(ctx.applicationContext) { status ->
                    AndroidUtilities.runOnUIThread {
                        onTtsInitialized(status)
                    }
                }
            } catch (_: Throwable) {
                ttsInitializing = false
                ttsReady = false
                tts = null
                currentSpeakingKey = null
                val f = pendingFragment
                pendingChunks = null
                pendingFragment = null
                pendingLocale = null
                showError(f, BalgramStrings.get(R.string.BalgramToolsTtsUnavailable))
            }
        }
    }

    private fun onTtsInitialized(status: Int) {
        val f: BaseFragment?
        val chunks: List<String>?
        val locale: Locale?
        synchronized(lock) {
            ttsInitializing = false
            f = pendingFragment
            chunks = pendingChunks
            locale = pendingLocale
            pendingFragment = null
            pendingChunks = null
            pendingLocale = null

            if (status != TextToSpeech.SUCCESS || tts == null) {
                ttsReady = false
                currentSpeakingKey = null
                try {
                    tts?.shutdown()
                } catch (_: Throwable) {
                }
                tts = null
                showError(f, BalgramStrings.get(R.string.BalgramToolsTtsUnavailable))
                return
            }

            ttsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    handleUtteranceFinished(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handleUtteranceFinished(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    handleUtteranceFinished(utteranceId)
                }
            })

            if (chunks != null && locale != null && currentSpeakingKey != null) {
                enqueueChunksLocked(f, chunks, locale)
            }
        }
    }

    private fun handleUtteranceFinished(utteranceId: String?) {
        val prefix = currentUtterancePrefix ?: return
        if (utteranceId == null || !utteranceId.startsWith(prefix)) return
        synchronized(lock) {
            if (currentUtterancePrefix != prefix) return
            remainingUtterances--
            if (remainingUtterances <= 0) {
                currentSpeakingKey = null
                currentUtterancePrefix = null
                remainingUtterances = 0
            }
        }
    }

    private fun enqueueChunksLocked(fragment: BaseFragment?, chunks: List<String>, locale: Locale) {
        val engine = tts ?: return
        try {
            val langRes = engine.setLanguage(locale)
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                val fallback = if (BalgramStrings.isRussian()) Locale("ru", "RU") else Locale.US
                val fbRes = engine.setLanguage(fallback)
                if (fbRes == TextToSpeech.LANG_MISSING_DATA || fbRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.getDefault())
                }
            }
            engine.setSpeechRate(BalgramToolsConfig.ttsSpeed)
            val prefix = "balgram_tts_${UUID.randomUUID()}_"
            currentUtterancePrefix = prefix
            remainingUtterances = chunks.size
            for ((idx, chunk) in chunks.withIndex()) {
                val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val params = Bundle()
                val res = engine.speak(chunk, queueMode, params, "$prefix$idx")
                if (res != TextToSpeech.SUCCESS) {
                    stopInternalLocked()
                    showError(fragment, BalgramStrings.get(R.string.BalgramToolsTtsUnavailable))
                    return
                }
            }
        } catch (_: Throwable) {
            stopInternalLocked()
            showError(fragment, BalgramStrings.get(R.string.BalgramToolsTtsUnavailable))
        }
    }

    @JvmStatic
    fun stop() {
        synchronized(lock) {
            stopInternalLocked()
        }
    }

    private fun stopInternalLocked() {
        pendingChunks = null
        pendingLocale = null
        pendingFragment = null
        currentSpeakingKey = null
        currentUtterancePrefix = null
        remainingUtterances = 0
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
    }

    private fun detectLocale(text: String): Locale {
        var cyrillic = 0
        var latin = 0
        for (ch in text) {
            when {
                ch in '\u0400'..'\u04FF' -> cyrillic++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        return when {
            cyrillic > 0 && cyrillic >= latin / 2 -> Locale("ru", "RU")
            latin > 0 -> Locale.US
            BalgramStrings.isRussian() -> Locale("ru", "RU")
            else -> Locale.US
        }
    }

    private fun splitIntoChunks(text: String, maxLen: Int): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val result = ArrayList<String>()
        var start = 0
        val len = text.length
        while (start < len) {
            val end = (start + maxLen).coerceAtMost(len)
            if (end >= len) {
                val tail = text.substring(start).trim()
                if (tail.isNotEmpty()) result.add(tail)
                break
            }
            var split = -1
            for (i in end downTo (start + maxLen / 2).coerceAtLeast(start + 1)) {
                val c = text[i]
                if (c == '\n' || c == '.' || c == '!' || c == '?') {
                    split = i + 1
                    break
                }
            }
            if (split == -1) {
                for (i in end downTo (start + maxLen / 2).coerceAtLeast(start + 1)) {
                    if (text[i].isWhitespace()) {
                        split = i
                        break
                    }
                }
            }
            if (split == -1 || split <= start) {
                split = end
            }
            val part = text.substring(start, split).trim()
            if (part.isNotEmpty()) result.add(part)
            start = split
        }
        return result
    }

    private fun showError(fragment: BaseFragment?, message: String) {
        AndroidUtilities.runOnUIThread {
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
}
