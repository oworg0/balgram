package com.balgram.privacy

import android.content.Context
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.DialogObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_account
import org.telegram.tgnet.tl.TL_stories
import org.telegram.ui.ActionBar.AlertDialog
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object GhostModeController {

    private const val SCHEDULE_DELAY_SECONDS = 12
    private const val AUTO_OFFLINE_DEBOUNCE_MS = 1200L

    private const val STORY_OVERRIDE_NONE = 0
    private const val STORY_OVERRIDE_GHOST = 1
    private const val STORY_OVERRIDE_NORMAL = 2

    private val bypassIntercept = ThreadLocal<Boolean>()
    private val pendingReadRequests = ConcurrentHashMap<String, TLObject>()
    private val autoOfflineRunnables = ConcurrentHashMap<Int, Runnable>()

    @Volatile
    private var storyReadOverride = STORY_OVERRIDE_NONE

    @Volatile
    private var skipNextStoryPrompt = false

    @JvmStatic
    fun makeBlockedError(): TLRPC.TL_error = TLRPC.TL_error().apply {
        code = -1
        text = "GHOST_MODE"
    }

    @JvmStatic
    fun interceptRequest(account: Int, obj: TLObject?): TLObject? {
        if (obj == null || bypassIntercept.get() == true) {
            return obj
        }

        if (isReadMessageRequest(obj)) {
            if (GhostModeConfig.blockReadMessages) {
                rememberBlockedReadRequest(account, obj)
                return null
            }
            return obj
        }

        if (obj is TL_stories.TL_stories_readStories) {
            val override = storyReadOverride
            val shouldBlock = when (override) {
                STORY_OVERRIDE_GHOST -> true
                STORY_OVERRIDE_NORMAL -> false
                else -> GhostModeConfig.blockReadStories
            }
            return if (shouldBlock) null else obj
        }

        if (obj is TL_account.updateStatus) {
            if (GhostModeConfig.hideOnline && !obj.offline) {
                if (GhostModeConfig.lastOfflineTimestamp <= 0) {
                    recordOfflineTimestampNow(account)
                }
                obj.offline = true
            }
            return obj
        }

        if (obj is TLRPC.TL_messages_setTyping || obj is TLRPC.TL_messages_setEncryptedTyping) {
            return if (GhostModeConfig.blockTyping) null else obj
        }

        if (obj is TLRPC.TL_messages_sendMessage ||
            obj is TLRPC.TL_messages_sendMedia ||
            obj is TLRPC.TL_messages_sendMultiMedia
        ) {
            applySilentIfNeeded(obj)
            val dialogId = extractDialogId(account, obj)
            handleOutgoingInteraction(account, dialogId)
            return obj
        }

        if (obj is TLRPC.TL_messages_sendEncrypted) {
            if (GhostModeConfig.isActive() && GhostModeConfig.sendWithoutSound) {
                obj.silent = true
                obj.flags = obj.flags or TLObject.FLAG_0
            }
            val dialogId = obj.peer?.let { DialogObject.makeEncryptedDialogId(it.chat_id.toLong()) } ?: 0L
            handleOutgoingInteraction(account, dialogId)
            return obj
        }

        if (obj is TLRPC.TL_messages_sendReaction || obj is TLRPC.TL_messages_sendVote) {
            val dialogId = extractDialogId(account, obj)
            handleOutgoingInteraction(account, dialogId)
            return obj
        }

        return obj
    }

    @JvmStatic
    fun applySendMessageParams(account: Int, params: SendMessagesHelper.SendMessageParams?) {
        if (params == null) return

        if (GhostModeConfig.isActive() && GhostModeConfig.sendWithoutSound) {
            params.notify = false
        }

        if (GhostModeConfig.hideOnline &&
            GhostModeConfig.sendScheduled &&
            params.scheduleDate == 0 &&
            params.peer != 0L &&
            !DialogObject.isEncryptedDialog(params.peer) &&
            params.peer != UserConfig.getInstance(account).clientUserId &&
            params.quick_reply_shortcut == null &&
            params.sendMessageChatArguments?.quickReplyShortcut == null &&
            params.retryMessageObject == null
        ) {
            params.scheduleDate = ConnectionsManager.getInstance(account).currentTime + SCHEDULE_DELAY_SECONDS
        }
    }

    @JvmStatic
    fun handleStoryOpen(
        account: Int,
        context: Context,
        storyItem: TL_stories.StoryItem?,
        peerIds: ArrayList<Long>?,
        position: Int,
        storiesList: TL_stories.PeerStories?,
        fallbackDialogId: Long,
        onProceed: Runnable,
        onCancel: Runnable,
    ): Boolean {
        if (skipNextStoryPrompt) {
            skipNextStoryPrompt = false
            return false
        }
        if (!GhostModeConfig.askBeforeOpeningStory) {
            storyReadOverride = STORY_OVERRIDE_NONE
            return false
        }
        val dialogId = resolveStoryDialogId(storyItem, peerIds, position, storiesList, fallbackDialogId)
        val selfId = UserConfig.getInstance(account).clientUserId
        if (dialogId == 0L || dialogId == selfId) {
            storyReadOverride = STORY_OVERRIDE_NONE
            return false
        }

        val chosen = AtomicBoolean(false)
        val items = arrayOf<CharSequence>(
            BalgramStrings.get(R.string.BalgramGhostStoryPromptGhost),
            BalgramStrings.get(R.string.BalgramGhostStoryPromptNormal),
            BalgramStrings.get(R.string.BalgramGhostStoryPromptCancel),
        )
        try {
            val builder = AlertDialog.Builder(context)
            builder.setTitle(BalgramStrings.get(R.string.BalgramGhostStoryPromptTitle))
            builder.setItems(items) { _, which ->
                if (!chosen.compareAndSet(false, true)) return@setItems
                when (which) {
                    0 -> {
                        storyReadOverride = STORY_OVERRIDE_GHOST
                        skipNextStoryPrompt = true
                        onProceed.run()
                    }
                    1 -> {
                        storyReadOverride = STORY_OVERRIDE_NORMAL
                        skipNextStoryPrompt = true
                        onProceed.run()
                    }
                    else -> {
                        storyReadOverride = STORY_OVERRIDE_NONE
                        onCancel.run()
                    }
                }
            }
            val dialog = builder.create()
            dialog.setOnDismissListener {
                if (!chosen.get()) {
                    storyReadOverride = STORY_OVERRIDE_NONE
                    onCancel.run()
                }
            }
            dialog.show()
            return true
        } catch (_: Throwable) {
            storyReadOverride = STORY_OVERRIDE_NONE
            return false
        }
    }

    @JvmStatic
    fun onStoryViewerClosed() {
        storyReadOverride = STORY_OVERRIDE_NONE
    }

    @JvmStatic
    fun recordOfflineTimestampNow(account: Int) {
        val now = try {
            ConnectionsManager.getInstance(account).currentTime
        } catch (_: Throwable) {
            0
        }
        val ts = if (now > 0) now else (System.currentTimeMillis() / 1000L).toInt()
        if (ts > 0) {
            GhostModeConfig.lastOfflineTimestamp = ts
        }
    }

    @JvmStatic
    fun formatSelfStatusIfHidden(
        account: Int,
        user: TLRPC.User?,
        isOnline: BooleanArray?,
        madeShorter: BooleanArray?,
        relative: BooleanArray?,
    ): String? {
        if (user == null || !GhostModeConfig.hideOnline) return null
        if (user.id != UserConfig.getInstance(account).clientUserId) return null
        if (isOnline != null && isOnline.isNotEmpty()) {
            isOnline[0] = false
        }
        val status = user.status
        val wasOnline = if (status is TLRPC.TL_userStatusOffline && status.expires > 0) {
            GhostModeConfig.lastOfflineTimestamp = status.expires
            status.expires
        } else {
            val saved = GhostModeConfig.lastOfflineTimestamp
            if (saved > 0) {
                saved
            } else {
                recordOfflineTimestampNow(account)
                GhostModeConfig.lastOfflineTimestamp
            }
        }
        if (wasOnline > 0) {
            return LocaleController.formatDateOnline(wasOnline.toLong(), madeShorter, relative)
        }
        return LocaleController.getString(R.string.Lately)
    }

    @JvmStatic
    fun formatSelfStatusOrOnline(
        account: Int,
        user: TLRPC.User?,
        isOnline: BooleanArray?,
    ): String {
        val hidden = formatSelfStatusIfHidden(account, user, isOnline, null, null)
        if (hidden != null) {
            return hidden
        }
        if (isOnline != null && isOnline.isNotEmpty()) {
            isOnline[0] = true
        }
        return LocaleController.getString(R.string.Online)
    }

    @JvmStatic
    fun sendOfflineNow(account: Int) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return
        if (!UserConfig.getInstance(account).isClientActivated) return
        Utilities.stageQueue.postRunnable {
            sendWithBypass(account, TL_account.updateStatus().apply { offline = true })
        }
    }

    @JvmStatic
    fun sendOfflineForAllAccounts() {
        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            if (UserConfig.getInstance(a).isClientActivated) {
                sendOfflineNow(a)
            }
        }
    }

    private fun scheduleAutoOffline(account: Int) {
        val existing = autoOfflineRunnables.remove(account)
        if (existing != null) {
            AndroidUtilities.cancelRunOnUIThread(existing)
        }
        val runnable = Runnable {
            autoOfflineRunnables.remove(account)
            if (GhostModeConfig.autoOffline) {
                sendOfflineNow(account)
            }
        }
        autoOfflineRunnables[account] = runnable
        AndroidUtilities.runOnUIThread(runnable, AUTO_OFFLINE_DEBOUNCE_MS)
    }

    private fun handleOutgoingInteraction(account: Int, dialogId: Long) {
        if (GhostModeConfig.isActive() && GhostModeConfig.markReadAfterInteraction && dialogId != 0L) {
            flushPendingRead(account, dialogId)
        }
        if (GhostModeConfig.autoOffline) {
            scheduleAutoOffline(account)
        }
    }

    private fun flushPendingRead(account: Int, dialogId: Long) {
        val key = "$account:$dialogId"
        val savedReq = pendingReadRequests.remove(key)
        Utilities.stageQueue.postRunnable {
            val reqToSend = savedReq ?: buildFallbackReadRequest(account, dialogId)
            if (reqToSend != null) {
                sendWithBypass(account, reqToSend) { response, error ->
                    if (error == null && response is TLRPC.TL_messages_affectedMessages) {
                        MessagesController.getInstance(account).processNewDifferenceParams(-1, response.pts, -1, response.pts_count)
                    }
                }
            }
        }
    }

    private fun buildFallbackReadRequest(account: Int, dialogId: Long): TLObject? {
        if (DialogObject.isEncryptedDialog(dialogId)) return null
        val mc = MessagesController.getInstance(account)
        val dialog = mc.dialogs_dict.get(dialogId) ?: return null
        val maxId = dialog.top_message
        if (maxId <= 0 || maxId <= dialog.read_inbox_max_id) return null
        val inputPeer = mc.getInputPeer(dialogId) ?: return null
        return if (inputPeer is TLRPC.TL_inputPeerChannel) {
            TLRPC.TL_channels_readHistory().apply {
                channel = mc.getInputChannel(-dialogId) ?: return null
                max_id = maxId
            }
        } else {
            TLRPC.TL_messages_readHistory().apply {
                peer = inputPeer
                max_id = maxId
            }
        }
    }

    private fun sendWithBypass(
        account: Int,
        req: TLObject,
        callback: ((TLObject?, TLRPC.TL_error?) -> Unit)? = null,
    ) {
        val prev = bypassIntercept.get()
        bypassIntercept.set(true)
        try {
            ConnectionsManager.getInstance(account).sendRequestSync(
                req,
                { response, error -> callback?.invoke(response, error) },
                null,
                null,
                0,
                ConnectionsManager.DEFAULT_DATACENTER_ID,
                ConnectionsManager.ConnectionTypeGeneric,
                true,
            )
        } finally {
            bypassIntercept.set(prev)
        }
    }

    private fun isReadMessageRequest(obj: TLObject): Boolean =
        obj is TLRPC.TL_messages_readHistory ||
            obj is TLRPC.TL_channels_readHistory ||
            obj is TLRPC.TL_messages_readMessageContents ||
            obj is TLRPC.TL_channels_readMessageContents ||
            obj is TLRPC.TL_messages_readDiscussion ||
            obj is TLRPC.TL_messages_readSavedHistory ||
            obj is TLRPC.TL_messages_readEncryptedHistory

    private fun rememberBlockedReadRequest(account: Int, obj: TLObject) {
        val dialogId = extractDialogId(account, obj)
        if (dialogId == 0L) return
        when (obj) {
            is TLRPC.TL_messages_readHistory,
            is TLRPC.TL_channels_readHistory,
            is TLRPC.TL_messages_readDiscussion,
            is TLRPC.TL_messages_readSavedHistory,
            is TLRPC.TL_messages_readEncryptedHistory -> {
                val key = "$account:$dialogId"
                pendingReadRequests.compute(key) { _, existing ->
                    if (existing == null || getReadOrderValue(obj) >= getReadOrderValue(existing)) obj else existing
                }
            }
        }
    }

    private fun getReadOrderValue(obj: TLObject): Int = when (obj) {
        is TLRPC.TL_messages_readHistory -> obj.max_id
        is TLRPC.TL_channels_readHistory -> obj.max_id
        is TLRPC.TL_messages_readDiscussion -> obj.read_max_id
        is TLRPC.TL_messages_readSavedHistory -> obj.max_id
        is TLRPC.TL_messages_readEncryptedHistory -> obj.max_date
        else -> 0
    }

    private fun applySilentIfNeeded(obj: TLObject) {
        if (!GhostModeConfig.isActive() || !GhostModeConfig.sendWithoutSound) return
        when (obj) {
            is TLRPC.TL_messages_sendMessage -> obj.silent = true
            is TLRPC.TL_messages_sendMedia -> obj.silent = true
            is TLRPC.TL_messages_sendMultiMedia -> obj.silent = true
        }
    }

    private fun extractDialogId(account: Int, obj: TLObject): Long = when (obj) {
        is TLRPC.TL_messages_readHistory -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_channels_readHistory -> obj.channel?.let { -it.channel_id } ?: 0L
        is TLRPC.TL_messages_readDiscussion -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_messages_readSavedHistory -> resolveInputPeer(account, obj.parent_peer)
        is TLRPC.TL_messages_readEncryptedHistory -> obj.peer?.let { DialogObject.makeEncryptedDialogId(it.chat_id.toLong()) } ?: 0L
        is TLRPC.TL_messages_sendMessage -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_messages_sendMedia -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_messages_sendMultiMedia -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_messages_sendReaction -> resolveInputPeer(account, obj.peer)
        is TLRPC.TL_messages_sendVote -> resolveInputPeer(account, obj.peer)
        else -> 0L
    }

    private fun resolveInputPeer(account: Int, peer: TLRPC.InputPeer?): Long {
        if (peer == null) return 0L
        if (peer is TLRPC.TL_inputPeerSelf) {
            return UserConfig.getInstance(account).clientUserId
        }
        return DialogObject.getPeerDialogId(peer)
    }

    private fun resolveStoryDialogId(
        storyItem: TL_stories.StoryItem?,
        peerIds: ArrayList<Long>?,
        position: Int,
        userStories: TL_stories.PeerStories?,
        fallbackDialogId: Long,
    ): Long {
        if (storyItem != null && storyItem.dialogId != 0L) return storyItem.dialogId
        if (userStories?.peer != null) {
            val id = DialogObject.getPeerDialogId(userStories.peer)
            if (id != 0L) return id
        }
        if (fallbackDialogId != 0L) return fallbackDialogId
        if (peerIds != null && position >= 0 && position < peerIds.size) {
            return peerIds[position]
        }
        return 0L
    }
}
