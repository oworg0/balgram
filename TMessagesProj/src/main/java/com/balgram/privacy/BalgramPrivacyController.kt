package com.balgram.privacy

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.view.View
import android.widget.TextView
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AccountInstance
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessageSuggestionParams
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.TextStyleSpan
import org.telegram.ui.LaunchActivity
import java.io.File
import java.util.ArrayList

object BalgramPrivacyController {

    private const val BYPASS_TTL_MS = 10_000L

    @Volatile
    private var bypassTargetAccount = -1
    @Volatile
    private var bypassUserId = 0L
    @Volatile
    private var bypassUsername: String? = null
    @Volatile
    private var bypassUntilMs = 0L

    // region Last seen

    @JvmStatic
    fun onUserUpdated(account: Int, user: TLRPC.User?) {
        if (!BalgramPrivacyConfig.saveLastSeen || user == null) return
        if (user.min || user.bot || user.self || UserObject.isDeleted(user) || UserObject.isService(user.id)) return
        if (user.id == UserConfig.getInstance(account).getClientUserId()) return
        recordUserStatus(account, user.id, user.status)
    }

    @JvmStatic
    fun onUserStatusUpdate(account: Int, userId: Long, status: TLRPC.UserStatus?) {
        if (!BalgramPrivacyConfig.saveLastSeen || userId <= 0L || status == null) return
        if (userId == UserConfig.getInstance(account).getClientUserId()) return
        val user = MessagesController.getInstance(account).getUser(userId)
        if (user != null && (user.bot || user.self || UserObject.isDeleted(user) || UserObject.isService(userId))) return
        recordUserStatus(account, userId, status)
    }

    private fun recordUserStatus(account: Int, userId: Long, status: TLRPC.UserStatus?) {
        if (status == null) return
        val ts = when (status) {
            is TLRPC.TL_userStatusOffline -> status.expires
            is TLRPC.TL_userStatusOnline -> {
                val now = try {
                    ConnectionsManager.getInstance(account).currentTime
                } catch (_: Throwable) {
                    0
                }
                if (now > 0) now else (System.currentTimeMillis() / 1000L).toInt()
            }
            else -> 0
        }
        if (ts > 0) {
            BalgramPrivacyDb.saveLastSeen(userId, ts)
        }
    }

    @JvmStatic
    fun formatSavedLastSeenIfHidden(
        account: Int,
        user: TLRPC.User?,
        madeShorter: BooleanArray?,
        relative: BooleanArray?,
    ): String? {
        if (!BalgramPrivacyConfig.saveLastSeen || user == null) return null
        if (user.bot || user.self || UserObject.isDeleted(user) || UserObject.isService(user.id) || user is TLRPC.TL_userEmpty) {
            return null
        }
        if (user.id == UserConfig.getInstance(account).getClientUserId()) return null
        val saved = BalgramPrivacyDb.getLastSeenCached(user.id)
        if (saved <= 0) return null
        val formatted = LocaleController.formatDateOnline(saved.toLong(), madeShorter, relative)
        val tag = BalgramStrings.get(R.string.BalgramSavedStatusTag)
        return "$formatted ($tag)"
    }

    // endregion

    // region Read dates

    @JvmStatic
    fun onOutboxReadUpdate(account: Int, dialogId: Long, maxId: Int, updateDate: Int, fromGetDifference: Boolean) {
        if (!BalgramPrivacyConfig.saveReadDate || dialogId == 0L || maxId <= 0) return
        val ts = if (updateDate > 0) {
            updateDate
        } else if (!fromGetDifference) {
            val now = try {
                ConnectionsManager.getInstance(account).currentTime
            } catch (_: Throwable) {
                0
            }
            if (now > 0) now else (System.currentTimeMillis() / 1000L).toInt()
        } else {
            0
        }
        if (ts > 0) {
            BalgramPrivacyDb.saveReadDate(account, dialogId, maxId, ts, overwrite = false)
        }
    }

    @JvmStatic
    fun onOutboxReadDateResponse(account: Int, dialogId: Long, messageId: Int, readDate: Int) {
        if (!BalgramPrivacyConfig.saveReadDate || dialogId == 0L || messageId <= 0 || readDate <= 0) return
        BalgramPrivacyDb.saveReadDate(account, dialogId, messageId, readDate, overwrite = true)
    }

    @JvmStatic
    fun applySavedReadDateFallback(
        account: Int,
        dialogId: Long,
        messageId: Int,
        valueTextView: TextView?,
        premiumTextView: TextView?,
    ): Boolean {
        if (!BalgramPrivacyConfig.saveReadDate || valueTextView == null) return false
        val tag = BalgramStrings.get(R.string.BalgramSavedStatusTag)
        val cached = BalgramPrivacyDb.getReadDateCached(account, dialogId, messageId)
        if (cached > 0) {
            valueTextView.text = "${LocaleController.formatPmSeenDate(cached.toLong())} ($tag)"
            premiumTextView?.visibility = View.GONE
            return true
        }
        BalgramPrivacyDb.getReadDateAsync(account, dialogId, messageId) { saved ->
            if (saved > 0) {
                valueTextView.text = "${LocaleController.formatPmSeenDate(saved.toLong())} ($tag)"
                premiumTextView?.visibility = View.GONE
            }
        }
        return false
    }

    // endregion

    // region Forward from noforwards chats

    @JvmStatic
    fun canBypassNoForwards(): Boolean = BalgramPrivacyConfig.allowForwardProtected

    @JvmStatic
    fun forwardProtectedMessagesIfNeeded(
        account: Int,
        messages: ArrayList<MessageObject>?,
        peer: Long,
        notify: Boolean,
        scheduleDate: Int,
        scheduleRepeatPeriod: Int,
        replyToTopMsg: MessageObject?,
        monoForumPeerId: Long,
        suggestionParams: MessageSuggestionParams?,
    ): Boolean {
        if (!BalgramPrivacyConfig.allowForwardProtected || messages.isNullOrEmpty() || peer == 0L) {
            return false
        }
        val mc = MessagesController.getInstance(account)
        val hasProtected = messages.any { msg ->
            msg != null && (msg.messageOwner?.noforwards == true || mc.isPeerNoForwards(msg.dialogId))
        }
        if (!hasProtected) return false

        val snapshot = ArrayList(messages)
        AndroidUtilities.runOnUIThread {
            val accountInstance = AccountInstance.getInstance(account)
            val sendHelper = SendMessagesHelper.getInstance(account)
            val fileLoader = FileLoader.getInstance(account)
            var skippedUndownloaded = 0

            for (msgObj in snapshot) {
                if (msgObj == null || msgObj.messageOwner == null) continue
                try {
                    val owner = msgObj.messageOwner
                    val rawText = owner.message
                    val entities = if (!owner.entities.isNullOrEmpty()) ArrayList(owner.entities) else null
                    val media = owner.media

                    val sentMedia = when {
                        media is TLRPC.TL_messageMediaPhoto -> {
                            val localFile = resolveLocalMediaFile(fileLoader, owner)
                            if (localFile != null) {
                                SendMessagesHelper.prepareSendingPhoto(
                                    accountInstance,
                                    localFile.absolutePath,
                                    null,
                                    null,
                                    peer,
                                    null,
                                    replyToTopMsg,
                                    null,
                                    null,
                                    entities,
                                    null,
                                    null,
                                    0,
                                    null,
                                    null,
                                    notify,
                                    scheduleDate,
                                    scheduleRepeatPeriod,
                                    0,
                                    false,
                                    rawText,
                                    null,
                                    0L,
                                    0L,
                                    monoForumPeerId,
                                    suggestionParams,
                                )
                                true
                            } else {
                                false
                            }
                        }

                        media is TLRPC.TL_messageMediaDocument -> {
                            val localFile = resolveLocalMediaFile(fileLoader, owner)
                            if (localFile != null) {
                                val doc = media.document
                                if (msgObj.isVideo && !msgObj.isGif && !msgObj.isRoundVideo) {
                                    SendMessagesHelper.prepareSendingVideo(
                                        accountInstance,
                                        localFile.absolutePath,
                                        null,
                                        null,
                                        null,
                                        peer,
                                        null,
                                        replyToTopMsg,
                                        null,
                                        null,
                                        entities,
                                        0,
                                        null,
                                        notify,
                                        scheduleDate,
                                        scheduleRepeatPeriod,
                                        false,
                                        media.spoiler,
                                        rawText,
                                        null,
                                        0L,
                                        0L,
                                        monoForumPeerId,
                                        suggestionParams,
                                    )
                                } else {
                                    val mime = doc?.mime_type ?: msgObj.mimeType ?: "application/octet-stream"
                                    SendMessagesHelper.prepareSendingDocument(
                                        accountInstance,
                                        localFile.absolutePath,
                                        localFile.absolutePath,
                                        null,
                                        rawText,
                                        mime,
                                        peer,
                                        null,
                                        replyToTopMsg,
                                        null,
                                        null,
                                        null,
                                        notify,
                                        scheduleDate,
                                        null,
                                        null,
                                        false,
                                    )
                                }
                                true
                            } else {
                                false
                            }
                        }

                        else -> false
                    }

                    if (!sentMedia) {
                        val isRealMedia = media is TLRPC.TL_messageMediaPhoto || media is TLRPC.TL_messageMediaDocument
                        if (isRealMedia) {
                            skippedUndownloaded++
                        }
                        val webPage = if (media is TLRPC.TL_messageMediaWebPage) media.webpage else null
                        if (!TextUtils.isEmpty(rawText)) {
                            val params = SendMessagesHelper.SendMessageParams.of(
                                rawText,
                                peer,
                                null,
                                replyToTopMsg,
                                webPage,
                                webPage != null,
                                entities,
                                null,
                                null,
                                notify,
                                scheduleDate,
                                scheduleRepeatPeriod,
                                null,
                                false,
                            )
                            params.monoForumPeer = monoForumPeerId
                            params.suggestionParams = suggestionParams
                            sendHelper.sendMessage(params)
                        }
                    }
                } catch (e: Throwable) {
                    FileLog.e(e)
                }
            }

            if (skippedUndownloaded > 0) {
                LaunchActivity.getLastFragment()?.let { frag ->
                    BulletinFactory.of(frag).createSimpleBulletin(
                        R.drawable.msg_info,
                        BalgramStrings.get(R.string.BalgramProtectedMediaNotDownloaded),
                    ).show()
                }
            }
        }
        return true
    }

    private fun resolveLocalMediaFile(fileLoader: FileLoader, message: TLRPC.Message): File? {
        try {
            if (!TextUtils.isEmpty(message.attachPath)) {
                val attached = File(message.attachPath)
                if (attached.exists() && attached.length() > 0L) {
                    return attached
                }
            }
        } catch (_: Throwable) {
        }
        return try {
            val path = fileLoader.getPathToMessage(message)
            if (path != null && path.exists() && path.length() > 0L) path else null
        } catch (_: Throwable) {
            null
        }
    }

    // endregion

    // region Hide phone number under spoiler

    @JvmStatic
    fun applyPhoneSpoiler(phone: String?): CharSequence? {
        if (phone.isNullOrEmpty() || !BalgramPrivacyConfig.hidePhoneSpoiler) return phone
        val span = SpannableString(phone)
        val run = TextStyleSpan.TextStyleRun().apply {
            flags = flags or TextStyleSpan.FLAG_STYLE_SPOILER
        }
        span.setSpan(TextStyleSpan(run), 0, phone.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return span
    }

    @JvmStatic
    fun applyPhoneSpoilerInText(fullText: CharSequence, phone: String?): CharSequence {
        if (phone.isNullOrEmpty() || !BalgramPrivacyConfig.hidePhoneSpoiler) return fullText
        val textStr = fullText.toString()
        val idx = textStr.indexOf(phone)
        if (idx < 0) return fullText
        val builder = SpannableStringBuilder(fullText)
        val run = TextStyleSpan.TextStyleRun().apply {
            flags = flags or TextStyleSpan.FLAG_STYLE_SPOILER
        }
        builder.setSpan(TextStyleSpan(run), idx, idx + phone.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return builder
    }

    // endregion

    // region Account for bots

    @JvmStatic
    fun getAuthorizedAccounts(): List<Int> {
        val list = ArrayList<Int>(UserConfig.MAX_ACCOUNT_COUNT)
        for (i in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            if (UserConfig.getInstance(i).isClientActivated) {
                list.add(i)
            }
        }
        return list
    }

    @JvmStatic
    fun formatAccountLabel(user: TLRPC.User?): String {
        if (user == null) return ""
        val name = UserObject.getUserName(user).trim().ifEmpty { "Account" }
        val username = UserObject.getPublicUsername(user)
        return if (!username.isNullOrEmpty()) "$name (@$username)" else name
    }

    @JvmStatic
    fun getCurrentBotAccountDisplayLabel(): String {
        return when (val mode = BalgramPrivacyConfig.resolveEffectiveBotAccountMode()) {
            BalgramPrivacyConfig.BOT_ACCOUNT_CURRENT -> BalgramStrings.get(R.string.BalgramBotAccountCurrent)
            BalgramPrivacyConfig.BOT_ACCOUNT_ASK -> BalgramStrings.get(R.string.BalgramBotAccountAsk)
            else -> {
                val user = UserConfig.getInstance(mode).currentUser
                if (user != null) formatAccountLabel(user) else BalgramStrings.get(R.string.BalgramBotAccountCurrent)
            }
        }
    }

    @JvmStatic
    fun interceptBotOpen(
        account: Int,
        user: TLRPC.User?,
        startParam: String?,
        activity: Activity?,
        fragment: BaseFragment?,
        onBeforeDialog: Runnable?,
    ): Boolean {
        if (user == null || !user.bot || activity == null) return false
        if (consumeBypass(account, user)) return false

        val hasStartParam = !startParam.isNullOrEmpty()
        val hasExistingDialog = MessagesController.getInstance(account).dialogs_dict.get(user.id) != null
        if (!hasStartParam && hasExistingDialog) return false

        val mode = BalgramPrivacyConfig.resolveEffectiveBotAccountMode()
        if (mode == BalgramPrivacyConfig.BOT_ACCOUNT_CURRENT) {
            return false
        }

        if (mode >= 0) {
            if (mode == account || !UserConfig.getInstance(mode).isClientActivated) {
                return false
            }
            onBeforeDialog?.run()
            openBotInAccount(activity, fragment, account, mode, user, startParam)
            return true
        }

        // BOT_ACCOUNT_ASK
        onBeforeDialog?.run()
        val resourcesProvider = fragment?.resourceProvider
        BalgramBotAccountDialog.show(
            context = activity,
            resourcesProvider = resourcesProvider,
            selectedMode = BalgramPrivacyConfig.BOT_ACCOUNT_ASK,
            selectedUserId = 0L,
        ) { chosenMode, _ ->
            val targetAccount = if (chosenMode >= 0 && UserConfig.getInstance(chosenMode).isClientActivated) {
                chosenMode
            } else {
                account
            }
            openBotInAccount(activity, fragment, account, targetAccount, user, startParam)
        }
        return true
    }

    private fun consumeBypass(account: Int, user: TLRPC.User): Boolean {
        val now = System.currentTimeMillis()
        if (now > bypassUntilMs) {
            clearBypass()
            return false
        }
        if (bypassTargetAccount != account) return false
        val username = UserObject.getPublicUsername(user)
        val matchesId = bypassUserId != 0L && bypassUserId == user.id
        val matchesUsername = !username.isNullOrEmpty() && username.equals(bypassUsername, ignoreCase = true)
        if (matchesId || matchesUsername) {
            clearBypass()
            return true
        }
        return false
    }

    private fun setBypass(targetAccount: Int, userId: Long, username: String?) {
        bypassTargetAccount = targetAccount
        bypassUserId = userId
        bypassUsername = username
        bypassUntilMs = System.currentTimeMillis() + BYPASS_TTL_MS
    }

    private fun clearBypass() {
        bypassTargetAccount = -1
        bypassUserId = 0L
        bypassUsername = null
        bypassUntilMs = 0L
    }

    private fun openBotInAccount(
        activity: Activity,
        originFragment: BaseFragment?,
        currentAccount: Int,
        targetAccount: Int,
        botUser: TLRPC.User,
        startParam: String?,
    ) {
        val username = UserObject.getPublicUsername(botUser)
        setBypass(targetAccount, botUser.id, username)

        if (targetAccount == currentAccount) {
            val args = Bundle().apply {
                putLong("user_id", botUser.id)
                if (!startParam.isNullOrEmpty()) {
                    putString("botUser", startParam)
                }
            }
            val host = originFragment ?: LaunchActivity.getLastFragment()
            if (host != null) {
                host.presentFragment(ChatActivity(args))
            } else if (activity is LaunchActivity) {
                activity.presentFragment(ChatActivity(args))
            }
            return
        }

        if (activity !is LaunchActivity) {
            clearBypass()
            return
        }

        activity.switchToAccount(targetAccount, true)
        AndroidUtilities.runOnUIThread({
            val mc = MessagesController.getInstance(targetAccount)
            val presentForPeer: (Long) -> Unit = { resolvedPeerId ->
                if (resolvedPeerId > 0L) {
                    val args = Bundle().apply {
                        putLong("user_id", resolvedPeerId)
                        if (!startParam.isNullOrEmpty()) {
                            putString("botUser", startParam)
                        }
                    }
                    activity.presentFragment(ChatActivity(args))
                }
            }

            if (!username.isNullOrEmpty()) {
                val progressDialog = AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER)
                AndroidUtilities.runOnUIThread({
                    try {
                        if (!activity.isFinishing) progressDialog.show()
                    } catch (_: Throwable) {
                    }
                }, 400L)
                mc.getUserNameResolver().resolve(username) { peerId ->
                    try {
                        progressDialog.dismiss()
                    } catch (_: Throwable) {
                    }
                    if (peerId != null && peerId > 0L) {
                        presentForPeer(peerId)
                    } else {
                        val last = LaunchActivity.getLastFragment()
                        if (last != null) {
                            BulletinFactory.of(last).createErrorBulletin(LocaleController.getString(R.string.NoUsernameFound)).show()
                        }
                    }
                }
            } else {
                presentForPeer(botUser.id)
            }
        }, 120L)
    }

    // endregion
}
