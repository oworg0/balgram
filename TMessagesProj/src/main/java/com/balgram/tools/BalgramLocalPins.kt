package com.balgram.tools

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores unlimited local dialog pins per (accountId, folderId / filterId).
 *
 * Server pins are never modified or overwritten when local pins are added/removed.
 * Order list is stored newest-first (index 0 = top-most local pin, right after server pins).
 */
object BalgramLocalPins {

    private const val PREFS_NAME = "balgram_local_pins"

    // Map<scopeKey, LinkedHashMap<dialogId, rank>> where smaller rank = higher in list.
    private val cache = ConcurrentHashMap<String, LinkedHashMap<Long, Int>>()
    private val lock = Any()

    private fun prefs(): SharedPreferences? {
        return try {
            ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun folderKey(accountId: Int, folderId: Int): String = "a${accountId}_folder_${folderId}"

    private fun filterKey(accountId: Int, filterId: Int): String = "a${accountId}_filter_${filterId}"

    private fun getMap(key: String): LinkedHashMap<Long, Int> {
        cache[key]?.let { return it }
        synchronized(lock) {
            cache[key]?.let { return it }
            val loaded = LinkedHashMap<Long, Int>()
            val raw = prefs()?.getString(key, null)
            if (!raw.isNullOrBlank()) {
                try {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val did = arr.optLong(i, 0L)
                        if (did != 0L && !loaded.containsKey(did)) {
                            loaded[did] = loaded.size
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            cache[key] = loaded
            return loaded
        }
    }

    private fun saveMapLocked(key: String, map: LinkedHashMap<Long, Int>) {
        val arr = JSONArray()
        for (did in map.keys) {
            arr.put(did)
        }
        prefs()?.edit()?.putString(key, arr.toString())?.apply()
    }

    @JvmStatic
    fun isEnabled(): Boolean = BalgramToolsConfig.unlimitedLocalPins

    @JvmStatic
    fun isFolderPinned(accountId: Int, folderId: Int, dialogId: Long): Boolean {
        if (!isEnabled()) return false
        return getMap(folderKey(accountId, folderId)).containsKey(dialogId)
    }

    @JvmStatic
    fun isFilterPinned(accountId: Int, filterId: Int, dialogId: Long): Boolean {
        if (!isEnabled()) return false
        return getMap(filterKey(accountId, filterId)).containsKey(dialogId)
    }

    /**
     * Returns rank (>= 0, smaller = higher) if locally pinned, or -1 if not locally pinned.
     */
    @JvmStatic
    fun getFolderPinRank(accountId: Int, folderId: Int, dialogId: Long): Int {
        if (!isEnabled()) return -1
        return getMap(folderKey(accountId, folderId))[dialogId] ?: -1
    }

    @JvmStatic
    fun getFilterPinRank(accountId: Int, filterId: Int, dialogId: Long): Int {
        if (!isEnabled()) return -1
        return getMap(filterKey(accountId, filterId))[dialogId] ?: -1
    }

    @JvmStatic
    fun setFolderPinned(accountId: Int, folderId: Int, dialogId: Long, pin: Boolean): Boolean {
        val key = folderKey(accountId, folderId)
        synchronized(lock) {
            val current = getMap(key)
            val updated = LinkedHashMap<Long, Int>()
            if (pin) {
                updated[dialogId] = 0
                for (existing in current.keys) {
                    if (existing != dialogId) {
                        updated[existing] = updated.size
                    }
                }
            } else {
                if (!current.containsKey(dialogId)) return false
                for (existing in current.keys) {
                    if (existing != dialogId) {
                        updated[existing] = updated.size
                    }
                }
            }
            cache[key] = updated
            saveMapLocked(key, updated)
        }
        refreshAccount(accountId)
        return true
    }

    @JvmStatic
    fun setFilterPinned(accountId: Int, filterId: Int, dialogId: Long, pin: Boolean): Boolean {
        val key = filterKey(accountId, filterId)
        synchronized(lock) {
            val current = getMap(key)
            val updated = LinkedHashMap<Long, Int>()
            if (pin) {
                updated[dialogId] = 0
                for (existing in current.keys) {
                    if (existing != dialogId) {
                        updated[existing] = updated.size
                    }
                }
            } else {
                if (!current.containsKey(dialogId)) return false
                for (existing in current.keys) {
                    if (existing != dialogId) {
                        updated[existing] = updated.size
                    }
                }
            }
            cache[key] = updated
            saveMapLocked(key, updated)
        }
        refreshAccount(accountId)
        return true
    }

    @JvmStatic
    fun compareFolderDialogs(accountId: Int, folderId: Int, dialogId1: Long, dialogId2: Long): Int {
        if (!isEnabled()) return 0
        val map = getMap(folderKey(accountId, folderId))
        if (map.isEmpty()) return 0
        val r1 = map[dialogId1] ?: -1
        val r2 = map[dialogId2] ?: -1
        if (r1 < 0 && r2 < 0) return 0
        if (r1 >= 0 && r2 < 0) return -1
        if (r1 < 0 && r2 >= 0) return 1
        return r1.compareTo(r2)
    }

    @JvmStatic
    fun compareFilterDialogs(accountId: Int, filterId: Int, dialogId1: Long, dialogId2: Long): Int {
        if (!isEnabled()) return 0
        val map = getMap(filterKey(accountId, filterId))
        if (map.isEmpty()) return 0
        val r1 = map[dialogId1] ?: -1
        val r2 = map[dialogId2] ?: -1
        if (r1 < 0 && r2 < 0) return 0
        if (r1 >= 0 && r2 < 0) return -1
        if (r1 < 0 && r2 >= 0) return 1
        return r1.compareTo(r2)
    }

    @JvmStatic
    fun shouldUseLocalPinForFolder(accountId: Int, folderId: Int, dialogId: Long): Boolean {
        if (!isEnabled()) return false
        val mc = MessagesController.getInstance(accountId)
        val uc = UserConfig.getInstance(accountId)
        val isSecret = org.telegram.messenger.DialogObject.isEncryptedDialog(dialogId)
        val maxPinned = if (folderId != 0) {
            if (uc.isPremium) mc.maxFolderPinnedDialogsCountPremium else mc.maxFolderPinnedDialogsCountDefault
        } else {
            if (uc.isPremium) mc.maxPinnedDialogsCountPremium else mc.maxPinnedDialogsCountDefault
        }
        var count = 0
        val dialogs = mc.getDialogs(folderId)
        for (i in 0 until dialogs.size) {
            val d = dialogs[i] ?: continue
            if (d is org.telegram.tgnet.TLRPC.TL_dialogFolder) continue
            if (!d.pinned) {
                if (!mc.isPromoDialog(d.id, false)) break
                continue
            }
            if (org.telegram.messenger.DialogObject.isEncryptedDialog(d.id) == isSecret) {
                count++
            }
        }
        return count >= maxPinned
    }

    @JvmStatic
    fun shouldUseLocalPinForFilter(accountId: Int, filter: MessagesController.DialogFilter?, dialogId: Long): Boolean {
        if (!isEnabled() || filter == null) return false
        val mc = MessagesController.getInstance(accountId)
        val uc = UserConfig.getInstance(accountId)
        val isSecret = org.telegram.messenger.DialogObject.isEncryptedDialog(dialogId)
        val maxPinned = if (uc.isPremium) mc.maxFolderPinnedDialogsCountPremium else mc.maxFolderPinnedDialogsCountDefault
        var count = 0
        for (i in 0 until filter.pinnedDialogs.size()) {
            val key = filter.pinnedDialogs.keyAt(i)
            if (org.telegram.messenger.DialogObject.isEncryptedDialog(key) == isSecret) {
                count++
            }
        }
        return count >= maxPinned
    }

    @JvmStatic
    fun refreshAccount(accountId: Int) {
        AndroidUtilities.runOnUIThread {
            try {
                val mc = MessagesController.getInstance(accountId)
                mc.sortDialogs(null)
                NotificationCenter.getInstance(accountId).postNotificationName(NotificationCenter.dialogsNeedReload)
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun refreshAllAccounts() {
        AndroidUtilities.runOnUIThread {
            for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                try {
                    if (!UserConfig.getInstance(a).isClientActivated) continue
                    val mc = MessagesController.getInstance(a)
                    mc.sortDialogs(null)
                    NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.dialogsNeedReload)
                } catch (_: Throwable) {
                }
            }
        }
    }
}
