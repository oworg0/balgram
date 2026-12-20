package com.balgram.badges

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.balgram.ui.BalgramUiConfig
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.api.dto.BadgeDTO
import com.exteragram.messenger.badges.BadgesController
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.BulletinFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer

/**
 * Central controller for balGram custom badges (users and channels/supergroups).
 *
 * Replace [BADGES_URL] below to point to your own Cloudflare Pages / Worker / GitHub raw JSON.
 */
object BalgramBadgesController {

    /**
     * URL of the remote badges registry JSON.
     * Change this single constant to switch to your Cloudflare Worker / Pages / GitHub URL.
     */
    const val BADGES_URL = "https://balgram-badges.oworg00.workers.dev/badges.json"

    private const val CACHE_FILE_NAME = "balgram_badges_cache.json"
    private const val REFRESH_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val STARTUP_DELAY_MS = 3_000L
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 7_000

    private const val CHANNEL_ID_PREFIX = "-100"

    /**
     * Built-in fallback badges for official balGram developer and channels so they are always
     * badged even before the first successful JSON download.
     */
    private val BUILTIN_USERS: Map<Long, BalgramBadge> = mapOf(
        9088022116L to BalgramBadge(5852521569393320808L, "Разработчик balGram"),
    )

    private val BUILTIN_CHATS: Map<Long, BalgramBadge> = mapOf(
        4442449494L to BalgramBadge(5854961286911107438L, "Официальный канал balGram"), // t.me/balgramoff (-1004442449494)
        4371912009L to BalgramBadge(5854815296677749101L, "Канал обновлений balGram"), // t.me/balgramci (-1004371912009)
    )

    private val userBadges = ConcurrentHashMap<Long, BalgramBadge>()
    private val chatBadges = ConcurrentHashMap<Long, BalgramBadge>()
    private val flatBadges = ConcurrentHashMap<Long, BalgramBadge>()

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramBadges").apply { isDaemon = true }
    }
    private val initialized = AtomicBoolean(false)
    private val fetching = AtomicBoolean(false)

    data class RefreshResult(
        val success: Boolean,
        val count: Int,
        val notModified: Boolean = false,
        val errorMessage: String? = null,
    )

    @JvmStatic
    fun init() {
        if (!initialized.compareAndSet(false, true)) return
        executor.execute {
            val loadedFromCache = loadCacheFromDisk()
            if (loadedFromCache) {
                notifyBadgesChanged()
            }
            if (!shouldRefresh()) return@execute
            try {
                Thread.sleep(STARTUP_DELAY_MS)
            } catch (_: InterruptedException) {
                return@execute
            }
            fetchRemote(force = false)
        }
    }

    @JvmStatic
    fun forceRefresh(callback: Consumer<RefreshResult>) {
        executor.execute {
            val result = fetchRemote(force = true)
            AndroidUtilities.runOnUIThread {
                callback.accept(result)
            }
        }
    }

    @JvmStatic
    fun getBadgeEntry(obj: TLObject?): BalgramBadge? {
        if (!BalgramBadgesConfig.enabled || BalgramUiConfig.hideBalgramBadges || obj == null) return null
        return when (obj) {
            is TLRPC.User -> getUserBadge(obj.id)
            is TLRPC.Chat -> getChatBadge(obj.id)
            else -> null
        }
    }

    @JvmStatic
    fun getBadge(obj: TLObject?): BadgeDTO? {
        return getBadgeEntry(obj)?.toBadgeDTO()
    }

    @JvmStatic
    fun hasBadge(obj: TLObject?): Boolean {
        return getBadgeEntry(obj) != null
    }

    @JvmStatic
    fun getTotalLoadedCount(): Int {
        val unique = HashSet<String>()
        userBadges.keys.forEach { unique.add("u:$it") }
        BUILTIN_USERS.keys.forEach { unique.add("u:$it") }
        chatBadges.keys.forEach { unique.add("c:$it") }
        flatBadges.keys.forEach { unique.add("f:$it") }
        BUILTIN_CHATS.keys.forEach { unique.add("c:$it") }
        return unique.size
    }

    @JvmStatic
    fun notifyBadgesChanged() {
        AndroidUtilities.runOnUIThread {
            for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                if (UserConfig.getInstance(account).isClientActivated) {
                    NotificationCenter.getInstance(account).postNotificationName(
                        NotificationCenter.updateInterfaces,
                        MessagesController.UPDATE_MASK_EMOJI_STATUS
                    )
                }
            }
        }
    }

    /**
     * Applies a [BadgeDTO] to a [AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable].
     * Uses the custom emoji document when `documentId != 0`, otherwise falls back to the built-in balGram vector icon.
     */
    @JvmStatic
    @JvmOverloads
    fun applyBadge(
        target: AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable,
        badge: BadgeDTO,
        animated: Boolean,
        particlesForEmoji: Boolean = true,
    ) {
        if (badge.documentId != 0L) {
            target.set(badge.documentId, animated)
            target.setParticles(particlesForEmoji, animated)
        } else {
            val size = target.intrinsicWidth.takeIf { it > 0 } ?: AndroidUtilities.dp(18f)
            val current = target.drawable
            if (current !is BalgramFallbackBadgeDrawable || current.iconSize != size) {
                target.set(BalgramFallbackBadgeDrawable(size), animated)
            }
            target.setParticles(false, animated)
        }
    }

    /**
     * Shows a Bulletin describing the peer's balGram badge, if it has one.
     * Returns `true` when handled by balGram, `false` to let exteraGram handle its native badge.
     */
    @JvmStatic
    @JvmOverloads
    fun tryShowBadgeBulletin(
        fragment: BaseFragment?,
        peer: TLObject?,
        resourcesProvider: Theme.ResourcesProvider? = fragment?.resourceProvider,
        account: Int = fragment?.currentAccount ?: UserConfig.selectedAccount,
        containerLayout: FrameLayout? = null,
    ): Boolean {
        if (fragment == null || peer == null) return false
        val entry = getBadgeEntry(peer) ?: return false
        val isChat = peer is TLRPC.Chat
        val name = when (peer) {
            is TLRPC.Chat -> peer.title.orEmpty()
            is TLRPC.User -> listOfNotNull(peer.first_name, peer.last_name)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            else -> ""
        }
        val defaultText = BalgramStrings.get(
            if (isChat) R.string.BalgramBadgeDefaultChatText else R.string.BalgramBadgeDefaultUserText
        )
        val rawText = entry.text?.takeIf { it.isNotBlank() } ?: defaultText
        val caption = BadgesController.formatBadgeCaption(rawText, name, fragment, null)

        val factory = if (containerLayout != null) {
            BulletinFactory.of(containerLayout, resourcesProvider)
        } else {
            BulletinFactory.of(fragment)
        }
        val document = if (entry.emojiId != 0L) {
            AnimatedEmojiDrawable.findDocument(account, entry.emojiId)
        } else {
            null
        }
        val bulletin = if (document != null) {
            factory.createEmojiBulletin(document, caption)
        } else {
            val icon = BalgramFallbackBadgeDrawable(AndroidUtilities.dp(24f), defaultColorKey = Theme.key_undo_infoColor)
            factory.createSimpleBulletin(icon, caption)
        }
        bulletin.wrapContent()
        bulletin.show()
        return true
    }

    private fun getUserBadge(userId: Long): BalgramBadge? {
        userBadges[userId]?.let { return it }
        flatBadges[userId]?.let { return it }
        BUILTIN_USERS[userId]?.let { return it }
        return null
    }

    private fun getChatBadge(rawChatId: Long): BalgramBadge? {
        val normalized = normalizeChatId(rawChatId)
        chatBadges[normalized]?.let { return it }
        flatBadges[normalized]?.let { return it }
        BUILTIN_CHATS[normalized]?.let { return it }
        return null
    }

    /**
     * Normalizes both `-1004442449494` and `-4442449494` and `4442449494` into positive `4442449494L`.
     */
    internal fun normalizeChatId(rawId: Long): Long {
        if (rawId > 0L) return rawId
        val s = rawId.toString()
        if (s.startsWith(CHANNEL_ID_PREFIX) && s.length > CHANNEL_ID_PREFIX.length) {
            s.substring(CHANNEL_ID_PREFIX.length).toLongOrNull()?.let { return it }
        }
        return -rawId
    }

    private fun parseIdKey(rawKey: String, isChat: Boolean): Long? {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return null
        if (isChat) {
            if (trimmed.startsWith(CHANNEL_ID_PREFIX) && trimmed.length > CHANNEL_ID_PREFIX.length) {
                return trimmed.substring(CHANNEL_ID_PREFIX.length).toLongOrNull()
            }
            val parsed = trimmed.toLongOrNull() ?: return null
            return normalizeChatId(parsed)
        }
        return trimmed.toLongOrNull()?.let { if (it < 0L) normalizeChatId(it) else it }
    }

    private fun shouldRefresh(): Boolean {
        val elapsed = System.currentTimeMillis() - BalgramBadgesConfig.lastFetchMs
        return elapsed < 0L || elapsed >= REFRESH_TTL_MS
    }

    private fun cacheFile(): File? {
        val ctx = ApplicationLoader.applicationContext ?: return null
        return File(ctx.filesDir, CACHE_FILE_NAME)
    }

    private fun loadCacheFromDisk(): Boolean {
        return try {
            val file = cacheFile() ?: return false
            if (!file.isFile) return false
            val json = file.readText(Charsets.UTF_8)
            if (json.isBlank()) return false
            parseAndApplyJson(json) > 0
        } catch (t: Throwable) {
            FileLog.e("BalgramBadgesController: failed to load cache", t)
            false
        }
    }

    private fun saveCacheToDisk(json: String) {
        try {
            val file = cacheFile() ?: return
            val tmp = File(file.parentFile, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (t: Throwable) {
            FileLog.e("BalgramBadgesController: failed to save cache", t)
        }
    }

    private fun fetchRemote(force: Boolean): RefreshResult {
        if (!fetching.compareAndSet(false, true)) {
            return RefreshResult(success = true, count = getTotalLoadedCount(), notModified = true)
        }
        var connection: HttpURLConnection? = null
        try {
            if (force) {
                BalgramBadgesConfig.resetFetchMeta()
            }
            val url = URL(BADGES_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "balGram-Android")
                val etag = BalgramBadgesConfig.etag
                if (!force && !etag.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", etag)
                }
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                BalgramBadgesConfig.lastFetchMs = System.currentTimeMillis()
                return RefreshResult(
                    success = true,
                    count = getTotalLoadedCount(),
                    notModified = true,
                )
            }
            if (code !in 200..299) {
                return RefreshResult(
                    success = false,
                    count = getTotalLoadedCount(),
                    errorMessage = "HTTP $code",
                )
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) {
                return RefreshResult(
                    success = false,
                    count = getTotalLoadedCount(),
                    errorMessage = "Empty response",
                )
            }

            val parsedCount = parseAndApplyJson(body)
            saveCacheToDisk(body)
            connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }?.let {
                BalgramBadgesConfig.etag = it
            }
            BalgramBadgesConfig.lastFetchMs = System.currentTimeMillis()
            notifyBadgesChanged()
            return RefreshResult(success = true, count = getTotalLoadedCount().coerceAtLeast(parsedCount))
        } catch (t: Throwable) {
            FileLog.e("BalgramBadgesController: fetch failed", t)
            return RefreshResult(
                success = false,
                count = getTotalLoadedCount(),
                errorMessage = t.message,
            )
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Throwable) {
            }
            fetching.set(false)
        }
    }

    /**
     * Parses both structured format:
     * `{ "users": { "123": { "emoji_id": "...", "text": "..." } }, "chats": { "-100456": { ... } } }`
     * and flat root format:
     * `{ "123": { "emoji_id": "...", "text": "..." }, "-100456": { ... } }`.
     *
     * Throws on invalid JSON so the caller keeps the previous cache intact.
     */
    private fun parseAndApplyJson(rawJson: String): Int {
        val root = JSONObject(rawJson)
        val newUsers = HashMap<Long, BalgramBadge>()
        val newChats = HashMap<Long, BalgramBadge>()
        val newFlat = HashMap<Long, BalgramBadge>()

        val usersObj = root.optJSONObject("users")
        if (usersObj != null) {
            val keys = usersObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = parseBadgeObject(usersObj.optJSONObject(key)) ?: continue
                val id = parseIdKey(key, isChat = false) ?: continue
                newUsers[id] = entry
            }
        }

        val chatsObj = root.optJSONObject("chats")
        if (chatsObj != null) {
            val keys = chatsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = parseBadgeObject(chatsObj.optJSONObject(key)) ?: continue
                val id = parseIdKey(key, isChat = true) ?: continue
                newChats[id] = entry
            }
        }

        // Also support flat root entries (numeric / -100... IDs placed directly at root)
        val rootKeys = root.keys()
        while (rootKeys.hasNext()) {
            val key = rootKeys.next()
            if (key == "users" || key == "chats") continue
            val obj = root.optJSONObject(key) ?: continue
            val entry = parseBadgeObject(obj) ?: continue
            val trimmed = key.trim()
            if (trimmed.startsWith("-")) {
                val id = parseIdKey(trimmed, isChat = true) ?: continue
                newChats[id] = entry
            } else {
                val id = parseIdKey(trimmed, isChat = false) ?: continue
                newFlat[id] = entry
            }
        }

        userBadges.clear()
        userBadges.putAll(newUsers)
        chatBadges.clear()
        chatBadges.putAll(newChats)
        flatBadges.clear()
        flatBadges.putAll(newFlat)

        return newUsers.size + newChats.size + newFlat.size
    }

    private fun parseBadgeObject(obj: JSONObject?): BalgramBadge? {
        obj ?: return null
        val emojiRaw = when {
            obj.has("emoji_id") && !obj.isNull("emoji_id") -> obj.optString("emoji_id", "")
            obj.has("document_id") && !obj.isNull("document_id") -> obj.optString("document_id", "")
            obj.has("documentId") && !obj.isNull("documentId") -> obj.optString("documentId", "")
            else -> ""
        }.trim()
        val emojiId = emojiRaw.toLongOrNull()?.takeIf { it > 0L } ?: 0L
        val text = if (obj.has("text") && !obj.isNull("text")) {
            obj.optString("text", "").trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return BalgramBadge(emojiId = emojiId, text = text)
    }

    /**
     * Compact vector fallback icon using `R.drawable.balgram_logo`.
     * Respects any `ColorFilter` applied by `SwapAnimatedEmojiDrawable`, falling back to theme accent color.
     */
    private class BalgramFallbackBadgeDrawable(
        val iconSize: Int,
        private val defaultColorKey: Int = Theme.key_chats_verifiedBackground,
    ) : Drawable() {

        private val inner: Drawable? = ApplicationLoader.applicationContext?.let { ctx ->
            ContextCompat.getDrawable(ctx, R.drawable.balgram_logo)?.mutate()
        }
        private var currentAlpha = 255
        private var explicitFilter: ColorFilter? = null

        override fun getIntrinsicWidth(): Int = iconSize
        override fun getIntrinsicHeight(): Int = iconSize

        override fun draw(canvas: Canvas) {
            val d = inner ?: return
            d.bounds = bounds
            d.alpha = currentAlpha
            d.colorFilter = explicitFilter
                ?: PorterDuffColorFilter(Theme.getColor(defaultColorKey), PorterDuff.Mode.SRC_IN)
            d.draw(canvas)
        }

        override fun setAlpha(alpha: Int) {
            currentAlpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            explicitFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
