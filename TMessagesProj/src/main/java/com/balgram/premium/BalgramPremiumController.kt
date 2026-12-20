package com.balgram.premium

import android.view.Gravity
import android.view.View
import androidx.core.math.MathUtils
import com.balgram.badges.BalgramBadgesController
import com.balgram.ui.BalgramUiController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.DialogObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_stars
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.SelectAnimatedEmojiDialog
import java.util.concurrent.ConcurrentHashMap

object BalgramPremiumController {

    private data class ServerUserSnapshot(
        val emojiStatus: TLRPC.EmojiStatus?,
        val color: TLRPC.PeerColor?,
        val profileColor: TLRPC.PeerColor?,
        val flags: Int,
        val flags2: Int,
    )

    private val serverSnapshots = ConcurrentHashMap<Int, ServerUserSnapshot>()
    private val locallyModifiedUsers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<TLRPC.User, Boolean>())

    private fun cloneEmojiStatus(src: TLRPC.EmojiStatus?): TLRPC.EmojiStatus? {
        return when (src) {
            is TLRPC.TL_emojiStatus -> TLRPC.TL_emojiStatus().also {
                it.flags = src.flags
                it.document_id = src.document_id
                it.until = src.until
            }
            is TLRPC.TL_emojiStatusCollectible -> TLRPC.TL_emojiStatusCollectible().also {
                it.flags = src.flags
                it.collectible_id = src.collectible_id
                it.document_id = src.document_id
                it.title = src.title
                it.slug = src.slug
                it.pattern_document_id = src.pattern_document_id
                it.center_color = src.center_color
                it.edge_color = src.edge_color
                it.pattern_color = src.pattern_color
                it.text_color = src.text_color
                it.until = src.until
            }
            is TLRPC.TL_emojiStatusEmpty -> TLRPC.TL_emojiStatusEmpty()
            else -> null
        }
    }

    private fun clonePeerColor(src: TLRPC.PeerColor?): TLRPC.PeerColor? {
        return when (src) {
            is TLRPC.TL_peerColor -> TLRPC.TL_peerColor().also {
                it.flags = src.flags
                it.color = src.color
                it.background_emoji_id = src.background_emoji_id
            }
            is TLRPC.TL_peerColorCollectible -> TLRPC.TL_peerColorCollectible().also {
                it.flags = src.flags
                it.collectible_id = src.collectible_id
                it.gift_emoji_id = src.gift_emoji_id
                it.background_emoji_id = src.background_emoji_id
                it.accent_color = src.accent_color
                it.colors = src.colors?.let { arr -> ArrayList(arr) }
                it.dark_accent_color = src.dark_accent_color
                it.dark_colors = src.dark_colors?.let { arr -> ArrayList(arr) }
            }
            else -> null
        }
    }

    private fun isSelf(account: Int, user: TLRPC.User?): Boolean {
        if (user == null || user.id == 0L) return false
        return user.id == UserConfig.getInstance(account).getClientUserId()
    }

    /**
     * Checks the account's genuine server Telegram Premium flag without any local spoofing.
     */
    @JvmStatic
    fun isRealPremium(account: Int): Boolean {
        val user = try {
            UserConfig.getInstance(account).getCurrentUser()
        } catch (_: Throwable) {
            null
        }
        return user != null && user.premium
    }

    @JvmStatic
    fun isModuleEnabled(account: Int): Boolean = BalgramPremiumConfig.isEnabled(account)

    @JvmStatic
    fun shouldUnlockEmojiStatusPicker(account: Int): Boolean {
        return !isRealPremium(account) &&
            BalgramPremiumConfig.isEnabled(account) &&
            BalgramPremiumConfig.isLocalEmojiStatusEnabled(account)
    }

    @JvmStatic
    fun shouldUnlockPeerColor(account: Int): Boolean {
        return !isRealPremium(account) &&
            BalgramPremiumConfig.isEnabled(account) &&
            BalgramPremiumConfig.isLocalPeerColorEnabled(account)
    }

    @JvmStatic
    fun shouldShowLocalPremiumBadge(account: Int, user: TLRPC.User?): Boolean {
        if (user == null || user.premium || !isSelf(account, user)) return false
        if (!BalgramPremiumConfig.isEnabled(account) || !BalgramPremiumConfig.isLocalPremiumBadgeEnabled(account)) {
            return false
        }
        if (BalgramUiController.shouldHideEmojiStatuses()) return false
        if (DialogObject.getEmojiStatusDocumentId(user.emoji_status) != 0L) return false
        if (BalgramBadgesController.getBadge(user) != null) return false
        return true
    }

    @JvmStatic
    fun hasLocalStatusOrBadge(account: Int, user: TLRPC.User?): Boolean {
        if (user == null || user.premium || !isSelf(account, user)) return false
        if (!BalgramPremiumConfig.isEnabled(account)) return false
        if (BalgramPremiumConfig.isLocalEmojiStatusEnabled(account) &&
            BalgramPremiumConfig.getEmojiStatusDocId(account) != 0L
        ) {
            return true
        }
        return shouldShowLocalPremiumBadge(account, user)
    }

    @JvmStatic
    fun shouldHideChannelAds(account: Int): Boolean {
        return BalgramPremiumConfig.isEnabled(account) && BalgramPremiumConfig.isHideChannelAdsEnabled(account)
    }

    @JvmStatic
    fun shouldHideVideoAds(account: Int): Boolean {
        return BalgramPremiumConfig.isEnabled(account) && BalgramPremiumConfig.isHideVideoAdsEnabled(account)
    }

    @JvmStatic
    fun captureServerSnapshot(account: Int, user: TLRPC.User?) {
        if (!isSelf(account, user) || user == null) return
        if (user.premium) {
            serverSnapshots.remove(account)
            return
        }
        synchronized(locallyModifiedUsers) {
            if (locallyModifiedUsers.contains(user)) return
        }
        serverSnapshots[account] = ServerUserSnapshot(
            emojiStatus = cloneEmojiStatus(user.emoji_status),
            color = clonePeerColor(user.color),
            profileColor = clonePeerColor(user.profile_color),
            flags = user.flags,
            flags2 = user.flags2,
        )
    }

    /**
     * Applies saved local emoji status and peer/profile colors to the current account's [TLRPC.User]
     * without mutating `user.premium`.
     */
    @JvmStatic
    @JvmOverloads
    fun applyLocalUserOverrides(account: Int, user: TLRPC.User?, captureSnapshotIfMissing: Boolean = false) {
        if (!isSelf(account, user) || user == null) return
        if (user.premium) {
            serverSnapshots.remove(account)
            return
        }
        if (captureSnapshotIfMissing && !serverSnapshots.containsKey(account)) {
            captureServerSnapshot(account, user)
        }
        if (!BalgramPremiumConfig.isEnabled(account)) return

        if (BalgramPremiumConfig.isLocalEmojiStatusEnabled(account)) {
            val docId = BalgramPremiumConfig.getEmojiStatusDocId(account)
            if (docId != 0L) {
                val until = BalgramPremiumConfig.getEmojiStatusUntil(account)
                if (until == 0 || until > (System.currentTimeMillis() / 1000L).toInt()) {
                    val status = TLRPC.TL_emojiStatus()
                    status.document_id = docId
                    if (until > 0) {
                        status.flags = status.flags or 1
                        status.until = until
                    }
                    user.emoji_status = status
                    user.flags = user.flags or (1 shl 30)
                    synchronized(locallyModifiedUsers) { locallyModifiedUsers.add(user) }
                } else {
                    BalgramPremiumConfig.clearEmojiStatus(account)
                }
            }
        }

        if (BalgramPremiumConfig.isLocalPeerColorEnabled(account)) {
            if (BalgramPremiumConfig.hasLocalNameColor(account)) {
                val colorId = BalgramPremiumConfig.getNameColorId(account)
                val bgEmojiId = BalgramPremiumConfig.getNameBackgroundEmojiId(account)
                val color = TLRPC.TL_peerColor()
                if (colorId >= 0) {
                    color.flags = color.flags or 1
                    color.color = colorId
                }
                if (bgEmojiId != 0L) {
                    color.flags = color.flags or 2
                    color.background_emoji_id = bgEmojiId
                }
                user.color = color
                user.flags2 = user.flags2 or 256
                synchronized(locallyModifiedUsers) { locallyModifiedUsers.add(user) }
            }
            if (BalgramPremiumConfig.hasLocalProfileColor(account)) {
                val profileColorId = BalgramPremiumConfig.getProfileColorId(account)
                val profileBgEmojiId = BalgramPremiumConfig.getProfileBackgroundEmojiId(account)
                val profileColor = TLRPC.TL_peerColor()
                if (profileColorId >= 0) {
                    profileColor.flags = profileColor.flags or 1
                    profileColor.color = profileColorId
                }
                if (profileBgEmojiId != 0L) {
                    profileColor.flags = profileColor.flags or 2
                    profileColor.background_emoji_id = profileBgEmojiId
                }
                user.profile_color = profileColor
                user.flags2 = user.flags2 or 512
                synchronized(locallyModifiedUsers) { locallyModifiedUsers.add(user) }
            }
        }
    }

    /**
     * Intercepts [MessagesController.updateEmojiStatus] for the current user when no real Premium is active.
     * Returns `true` if handled locally (caller must skip sending the TL request).
     */
    @JvmStatic
    fun interceptUpdateEmojiStatus(account: Int, dialogId: Long, newStatus: TLRPC.EmojiStatus?): Boolean {
        val myself = dialogId == 0L || dialogId == UserConfig.getInstance(account).getClientUserId()
        if (!myself || !shouldUnlockEmojiStatusPicker(account)) return false

        when (newStatus) {
            is TLRPC.TL_emojiStatus -> {
                val until = if ((newStatus.flags and 1) != 0) newStatus.until else 0
                BalgramPremiumConfig.setEmojiStatus(account, newStatus.document_id, until)
            }
            is TLRPC.TL_emojiStatusCollectible -> {
                val until = if ((newStatus.flags and 1) != 0) newStatus.until else 0
                BalgramPremiumConfig.setEmojiStatus(account, newStatus.document_id, until)
            }
            is TLRPC.TL_inputEmojiStatusCollectible -> {
                // Local mode cannot resolve collectible ownership on server; do not send to server.
                return true
            }
            else -> {
                BalgramPremiumConfig.clearEmojiStatus(account)
            }
        }

        val user = UserConfig.getInstance(account).getCurrentUser()
        if (user != null) {
            applyLocalUserOverrides(account, user)
            MessagesController.getInstance(account).getUser(user.id)?.let { cached ->
                if (cached !== user) {
                    applyLocalUserOverrides(account, cached)
                }
            }
        }
        notifyUserAppearanceChanged(account)
        return true
    }

    /**
     * Saves chosen name and/or profile color locally when applying in PeerColorActivity without real Premium.
     */
    @JvmStatic
    fun saveLocalNameColor(account: Int, colorId: Int, backgroundEmojiId: Long) {
        if (!shouldUnlockPeerColor(account)) return
        BalgramPremiumConfig.setLocalNameColor(account, colorId, backgroundEmojiId)
        refreshCurrentUserState(account, restoreEmoji = false, restoreColor = false)
    }

    @JvmStatic
    fun saveLocalProfileColor(account: Int, colorId: Int, backgroundEmojiId: Long) {
        if (!shouldUnlockPeerColor(account)) return
        BalgramPremiumConfig.setLocalProfileColor(account, colorId, backgroundEmojiId)
        refreshCurrentUserState(account, restoreEmoji = false, restoreColor = false)
    }

    @JvmStatic
    fun resetLocalEmojiStatus(account: Int) {
        BalgramPremiumConfig.clearEmojiStatus(account)
        refreshCurrentUserState(account, restoreEmoji = true, restoreColor = false)
    }

    @JvmStatic
    fun resetLocalPeerColor(account: Int) {
        BalgramPremiumConfig.clearPeerColor(account)
        refreshCurrentUserState(account, restoreEmoji = false, restoreColor = true)
    }

    @JvmStatic
    fun onToggleChanged(account: Int, restoreEmoji: Boolean, restoreColor: Boolean) {
        refreshCurrentUserState(account, restoreEmoji = restoreEmoji, restoreColor = restoreColor)
    }

    private fun refreshCurrentUserState(account: Int, restoreEmoji: Boolean, restoreColor: Boolean) {
        val userConfig = UserConfig.getInstance(account)
        val mc = MessagesController.getInstance(account)
        val user = userConfig.getCurrentUser()
        val cachedUser = if (user != null) mc.getUser(user.id) else null
        val snapshot = serverSnapshots[account]

        val targets = listOfNotNull(user, if (cachedUser !== user) cachedUser else null)
        var needReload = false
        for (target in targets) {
            if (!target.premium) {
                if (restoreEmoji) {
                    if (snapshot != null) {
                        target.emoji_status = cloneEmojiStatus(snapshot.emojiStatus)
                        target.flags = (target.flags and (1 shl 30).inv()) or (snapshot.flags and (1 shl 30))
                    } else {
                        target.emoji_status = null
                        target.flags = target.flags and (1 shl 30).inv()
                        needReload = true
                    }
                }
                if (restoreColor) {
                    if (snapshot != null) {
                        target.color = clonePeerColor(snapshot.color)
                        target.profile_color = clonePeerColor(snapshot.profileColor)
                        target.flags2 = (target.flags2 and (256 or 512).inv()) or (snapshot.flags2 and (256 or 512))
                    } else {
                        target.color = null
                        target.profile_color = null
                        target.flags2 = target.flags2 and (256 or 512).inv()
                        needReload = true
                    }
                }
                applyLocalUserOverrides(account, target)
            }
        }
        if (needReload && user != null) {
            mc.reloadUser(user.id)
        }
        notifyUserAppearanceChanged(account)
    }

    @JvmStatic
    fun notifyUserAppearanceChanged(account: Int) {
        AndroidUtilities.runOnUIThread {
            val nc = NotificationCenter.getInstance(account)
            val user = UserConfig.getInstance(account).getCurrentUser()
            if (user != null) {
                nc.postNotificationName(NotificationCenter.userEmojiStatusUpdated, user)
            }
            nc.postNotificationName(
                NotificationCenter.updateInterfaces,
                MessagesController.UPDATE_MASK_EMOJI_STATUS or MessagesController.UPDATE_MASK_NAME,
            )
            nc.postNotificationName(NotificationCenter.mainUserInfoChanged)
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged)
        }
    }

    @JvmStatic
    fun onAdsToggleChanged(account: Int) {
        AndroidUtilities.runOnUIThread {
            val mc = MessagesController.getInstance(account)
            if (shouldHideChannelAds(account)) {
                mc.checkPromoInfo(true)
            }
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateSearchSettings)
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.didLoadSponsoredMessages)
        }
    }

    /**
     * Opens the native [SelectAnimatedEmojiDialog] picker directly from a settings screen,
     * working even when the account has a balGram badge or no Premium star.
     */
    @JvmStatic
    fun openEmojiStatusPicker(
        fragment: BaseFragment,
        anchorView: View?,
        onApplied: (Long) -> Unit,
    ) {
        val context = fragment.context ?: return
        val fragmentView = fragment.fragmentView ?: return
        val account = fragment.currentAccount
        val popup = arrayOfNulls<SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow>(1)
        val popupWidth = Math.min(AndroidUtilities.dp(340f - 16f), (AndroidUtilities.displaySize.x * 0.95f).toInt())

        val loc = IntArray(2)
        val targetView = anchorView ?: fragmentView
        targetView.getLocationInWindow(loc)
        val centerX = loc[0] + targetView.width / 2
        val xoff = MathUtils.clamp(centerX - popupWidth / 2, 0, (AndroidUtilities.displaySize.x - popupWidth).coerceAtLeast(0))
        val bubbleX = (centerX - xoff).coerceAtLeast(0)

        val popupLayout = object : SelectAnimatedEmojiDialog(
            fragment,
            context,
            true,
            bubbleX,
            TYPE_EMOJI_STATUS,
            true,
            fragment.resourceProvider,
            16,
        ) {
            override fun onEmojiSelected(
                emojiView: View?,
                documentId: Long?,
                document: TLRPC.Document?,
                gift: TL_stars.TL_starGiftUnique?,
                until: Int?,
            ) {
                val emojiStatus: TLRPC.EmojiStatus = if (documentId == null || documentId == 0L) {
                    TLRPC.TL_emojiStatusEmpty()
                } else {
                    TLRPC.TL_emojiStatus().apply {
                        document_id = documentId
                        if (until != null && until > 0) {
                            flags = flags or 1
                            this.until = until
                        }
                    }
                }
                MessagesController.getInstance(account).updateEmojiStatus(0, emojiStatus, null)
                popup[0]?.dismiss()
                popup[0] = null
                onApplied(documentId ?: 0L)
            }
        }

        val currentDocId = BalgramPremiumConfig.getEmojiStatusDocId(account)
        if (currentDocId != 0L) {
            popupLayout.setSelected(currentDocId)
        }
        popupLayout.setSaveState(3)

        val window = object : SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow(
            popupLayout,
            LayoutHelper.WRAP_CONTENT,
            LayoutHelper.WRAP_CONTENT,
        ) {
            override fun dismiss() {
                super.dismiss()
                popup[0] = null
            }
        }
        popup[0] = window

        val yoff = if (anchorView != null) {
            val fLoc = IntArray(2)
            fragmentView.getLocationInWindow(fLoc)
            (loc[1] - fLoc[1]) + anchorView.height - AndroidUtilities.dp(8f)
        } else {
            AndroidUtilities.dp(80f)
        }
        window.showAsDropDown(fragmentView, xoff, (yoff - fragmentView.height).coerceAtMost(0), Gravity.TOP or Gravity.LEFT)
        window.dimBehind()
    }
}
