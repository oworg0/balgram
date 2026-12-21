package com.balgram.stt

import org.json.JSONObject
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import java.io.File
import java.util.LinkedHashMap
import java.util.concurrent.Executors

/**
 * In-memory LRU + lightweight JSON disk cache for transcripts so scrolling or reopening chats
 * never triggers duplicate API requests.
 */
object BalgramSttCache {

    private const val CACHE_FILE_NAME = "balgram_stt_cache.json"
    private const val MAX_ENTRIES = 300

    private val lock = Any()
    private val map = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Volatile
    private var loaded = false

    private val diskExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramSttCache").apply { isDaemon = true }
    }

    private fun cacheFile(): File? {
        val ctx = ApplicationLoader.applicationContext ?: return null
        return File(ctx.filesDir, CACHE_FILE_NAME)
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            loaded = true
            try {
                val file = cacheFile() ?: return
                if (!file.exists() || file.length() <= 0L) return
                val raw = file.readText(Charsets.UTF_8)
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val text = obj.optString(key)
                    if (text.isNotEmpty()) {
                        map[key] = text
                    }
                }
            } catch (e: Throwable) {
                FileLog.e("BalgramSttCache load failed", e)
            }
        }
    }

    @JvmStatic
    fun get(key: String): String? {
        ensureLoaded()
        synchronized(lock) {
            return map[key]
        }
    }

    @JvmStatic
    fun put(key: String, text: String) {
        if (text.isEmpty()) return
        ensureLoaded()
        val snapshot: String
        synchronized(lock) {
            map[key] = text
            val obj = JSONObject()
            for ((k, v) in map) {
                obj.put(k, v)
            }
            snapshot = obj.toString()
        }
        diskExecutor.execute {
            try {
                val file = cacheFile() ?: return@execute
                file.writeText(snapshot, Charsets.UTF_8)
            } catch (e: Throwable) {
                FileLog.e("BalgramSttCache save failed", e)
            }
        }
    }
}
