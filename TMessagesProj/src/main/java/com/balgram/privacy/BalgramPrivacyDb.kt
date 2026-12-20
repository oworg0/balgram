package com.balgram.privacy

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object BalgramPrivacyDb {

    const val DB_NAME = "balgram_privacy.db"
    private const val DB_VERSION = 1

    private const val TABLE_LAST_SEEN = "last_seen"
    private const val TABLE_READ_DATES = "read_dates"

    private const val MAX_CACHE_SIZE = 4096
    private const val MISS_SENTINEL = 0

    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    private data class ReadDateKey(
        val accountId: Int,
        val dialogId: Long,
        val messageId: Int,
    )

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "balgram-privacy-db").apply {
            isDaemon = true
        }
    }

    private val dbLock = Any()
    @Volatile
    private var helper: PrivacySqliteHelper? = null
    @Volatile
    private var preloaded = false

    private val lastSeenCache = ConcurrentHashMap<Long, Int>()
    private val readDateCache = ConcurrentHashMap<ReadDateKey, Int>()
    private val pendingLastSeenReads = ConcurrentHashMap.newKeySet<Long>()

    private class PrivacySqliteHelper(context: Context) :
        SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            try {
                db.enableWriteAheadLogging()
            } catch (e: Throwable) {
                FileLog.e(e)
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            createSchema(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            createSchema(db)
        }

        private fun createSchema(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_LAST_SEEN (
                    user_id INTEGER PRIMARY KEY,
                    was_online INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_READ_DATES (
                    account_id INTEGER NOT NULL,
                    dialog_id INTEGER NOT NULL,
                    message_id INTEGER NOT NULL,
                    read_date INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY (account_id, dialog_id, message_id)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS idx_read_dates_lookup
                ON $TABLE_READ_DATES (account_id, dialog_id, message_id)
                """.trimIndent()
            )
        }
    }

    private fun appContext(): Context? = try {
        ApplicationLoader.applicationContext
    } catch (_: Throwable) {
        null
    }

    private fun getOrCreateHelper(): PrivacySqliteHelper? {
        helper?.let { return it }
        val ctx = appContext() ?: return null
        return synchronized(dbLock) {
            helper ?: PrivacySqliteHelper(ctx).also { helper = it }
        }
    }

    private fun dbFile(): File? = appContext()?.getDatabasePath(DB_NAME)

    private fun ensurePreloadedAsync() {
        if (preloaded) return
        synchronized(dbLock) {
            if (preloaded) return
            preloaded = true
        }
        executor.execute {
            try {
                val db = getOrCreateHelper()?.readableDatabase ?: return@execute
                db.rawQuery(
                    "SELECT user_id, was_online FROM $TABLE_LAST_SEEN ORDER BY updated_at DESC LIMIT 2000",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val userId = c.getLong(0)
                        val wasOnline = c.getInt(1)
                        if (userId != 0L && wasOnline > 0) {
                            lastSeenCache.putIfAbsent(userId, wasOnline)
                        }
                    }
                }
                db.rawQuery(
                    "SELECT account_id, dialog_id, message_id, read_date FROM $TABLE_READ_DATES ORDER BY updated_at DESC LIMIT 2000",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val key = ReadDateKey(c.getInt(0), c.getLong(1), c.getInt(2))
                        val readDate = c.getInt(3)
                        if (readDate > 0) {
                            readDateCache.putIfAbsent(key, readDate)
                        }
                    }
                }
            } catch (e: Throwable) {
                FileLog.e(e)
            }
        }
    }

    @JvmStatic
    fun warmup() {
        ensurePreloadedAsync()
    }

    @JvmStatic
    fun saveLastSeen(userId: Long, wasOnline: Int) {
        if (userId <= 0L || wasOnline <= 0) return
        ensurePreloadedAsync()
        val cached = lastSeenCache[userId]
        if (cached != null && cached >= wasOnline) return
        putLastSeenCache(userId, wasOnline)
        val nowMs = System.currentTimeMillis()
        executor.execute {
            try {
                val db = getOrCreateHelper()?.writableDatabase ?: return@execute
                val values = ContentValues(3).apply {
                    put("user_id", userId)
                    put("was_online", wasOnline)
                    put("updated_at", nowMs)
                }
                db.insertWithOnConflict(TABLE_LAST_SEEN, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            } catch (e: Throwable) {
                FileLog.e(e)
            }
        }
    }

    /**
     * Non-blocking hot lookup from memory cache. On a cache miss, schedules an asynchronous
     * fetch from SQLite so subsequent renders display the saved timestamp without jank.
     */
    @JvmStatic
    fun getLastSeenCached(userId: Long): Int {
        if (userId <= 0L) return 0
        ensurePreloadedAsync()
        val cached = lastSeenCache[userId]
        if (cached != null) {
            return if (cached > 0) cached else 0
        }
        if (pendingLastSeenReads.add(userId)) {
            executor.execute {
                try {
                    val db = getOrCreateHelper()?.readableDatabase ?: return@execute
                    var found = 0
                    db.rawQuery(
                        "SELECT was_online FROM $TABLE_LAST_SEEN WHERE user_id = ? LIMIT 1",
                        arrayOf(userId.toString()),
                    ).use { c ->
                        if (c.moveToFirst()) {
                            found = c.getInt(0)
                        }
                    }
                    putLastSeenCache(userId, if (found > 0) found else MISS_SENTINEL)
                } catch (e: Throwable) {
                    FileLog.e(e)
                } finally {
                    pendingLastSeenReads.remove(userId)
                }
            }
        }
        return 0
    }

    @JvmStatic
    fun saveReadDate(accountId: Int, dialogId: Long, messageId: Int, readDate: Int, overwrite: Boolean) {
        if (dialogId == 0L || messageId <= 0 || readDate <= 0) return
        ensurePreloadedAsync()
        val key = ReadDateKey(accountId, dialogId, messageId)
        val cached = readDateCache[key]
        if (!overwrite && cached != null && cached > 0) return
        if (cached == readDate) return
        putReadDateCache(key, readDate)
        val nowMs = System.currentTimeMillis()
        executor.execute {
            try {
                val db = getOrCreateHelper()?.writableDatabase ?: return@execute
                val values = ContentValues(5).apply {
                    put("account_id", accountId)
                    put("dialog_id", dialogId)
                    put("message_id", messageId)
                    put("read_date", readDate)
                    put("updated_at", nowMs)
                }
                val conflictAlgorithm = if (overwrite) {
                    SQLiteDatabase.CONFLICT_REPLACE
                } else {
                    SQLiteDatabase.CONFLICT_IGNORE
                }
                db.insertWithOnConflict(TABLE_READ_DATES, null, values, conflictAlgorithm)
            } catch (e: Throwable) {
                FileLog.e(e)
            }
        }
    }

    @JvmStatic
    fun getReadDateCached(accountId: Int, dialogId: Long, messageId: Int): Int {
        if (dialogId == 0L || messageId <= 0) return 0
        ensurePreloadedAsync()
        val cached = readDateCache[ReadDateKey(accountId, dialogId, messageId)]
        return if (cached != null && cached > 0) cached else 0
    }

    @JvmStatic
    fun getReadDateAsync(accountId: Int, dialogId: Long, messageId: Int, callback: (Int) -> Unit) {
        if (dialogId == 0L || messageId <= 0) {
            callback(0)
            return
        }
        ensurePreloadedAsync()
        val exactKey = ReadDateKey(accountId, dialogId, messageId)
        val cached = readDateCache[exactKey]
        if (cached != null && cached > 0) {
            callback(cached)
            return
        }
        executor.execute {
            var found = 0
            try {
                val db = getOrCreateHelper()?.readableDatabase
                if (db != null) {
                    db.rawQuery(
                        "SELECT read_date FROM $TABLE_READ_DATES WHERE account_id = ? AND dialog_id = ? AND message_id = ? LIMIT 1",
                        arrayOf(accountId.toString(), dialogId.toString(), messageId.toString()),
                    ).use { c ->
                        if (c.moveToFirst()) {
                            found = c.getInt(0)
                        }
                    }
                    if (found <= 0) {
                        db.rawQuery(
                            "SELECT read_date FROM $TABLE_READ_DATES WHERE account_id = ? AND dialog_id = ? AND message_id >= ? ORDER BY message_id ASC LIMIT 1",
                            arrayOf(accountId.toString(), dialogId.toString(), messageId.toString()),
                        ).use { c ->
                            if (c.moveToFirst()) {
                                found = c.getInt(0)
                            }
                        }
                    }
                    if (found > 0) {
                        putReadDateCache(exactKey, found)
                    } else {
                        putReadDateCache(exactKey, MISS_SENTINEL)
                    }
                }
            } catch (e: Throwable) {
                FileLog.e(e)
            }
            val result = found
            AndroidUtilities.runOnUIThread { callback(result) }
        }
    }

    @JvmStatic
    fun getDatabaseSizeBytes(): Long {
        val main = dbFile() ?: return 0L
        var total = 0L
        if (main.exists()) total += main.length()
        val wal = File(main.path + "-wal")
        if (wal.exists()) total += wal.length()
        val shm = File(main.path + "-shm")
        if (shm.exists()) total += shm.length()
        return total
    }

    @JvmStatic
    fun getDatabaseSizeBytesAsync(callback: (Long) -> Unit) {
        executor.execute {
            val bytes = getDatabaseSizeBytes()
            AndroidUtilities.runOnUIThread { callback(bytes) }
        }
    }

    @JvmStatic
    fun clearAll(callback: (() -> Unit)? = null) {
        executor.execute {
            try {
                lastSeenCache.clear()
                readDateCache.clear()
                pendingLastSeenReads.clear()
                val db = getOrCreateHelper()?.writableDatabase
                if (db != null) {
                    db.beginTransaction()
                    try {
                        db.delete(TABLE_LAST_SEEN, null, null)
                        db.delete(TABLE_READ_DATES, null, null)
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                    try {
                        db.execSQL("VACUUM")
                    } catch (e: Throwable) {
                        FileLog.e(e)
                    }
                    checkpointTruncate(db)
                }
            } catch (e: Throwable) {
                FileLog.e(e)
            }
            if (callback != null) {
                AndroidUtilities.runOnUIThread { callback() }
            }
        }
    }

    @JvmStatic
    fun exportTo(context: Context, destUri: Uri, callback: (Boolean) -> Unit) {
        val resolver = context.applicationContext.contentResolver
        executor.execute {
            var ok = false
            try {
                val h = getOrCreateHelper()
                if (h != null) {
                    checkpointTruncate(h.writableDatabase)
                }
                val source = dbFile()
                if (source != null && source.exists()) {
                    resolver.openOutputStream(destUri, "w")?.use { out ->
                        FileInputStream(source).use { inp ->
                            inp.copyTo(out)
                        }
                        out.flush()
                        ok = true
                    }
                }
            } catch (e: Throwable) {
                FileLog.e(e)
            }
            val result = ok
            AndroidUtilities.runOnUIThread { callback(result) }
        }
    }

    @JvmStatic
    fun importFrom(context: Context, srcUri: Uri, callback: (Boolean) -> Unit) {
        val appCtx = context.applicationContext
        val resolver = appCtx.contentResolver
        executor.execute {
            val tempFile = File(appCtx.cacheDir, "balgram_privacy_import_${System.currentTimeMillis()}.db")
            val backupFile = File(appCtx.cacheDir, "balgram_privacy_backup_${System.currentTimeMillis()}.db")
            var ok = false
            try {
                resolver.openInputStream(srcUri)?.use { inp ->
                    FileOutputStream(tempFile).use { out ->
                        inp.copyTo(out)
                        out.flush()
                    }
                }
                if (isValidPrivacyDatabase(tempFile)) {
                    val target = appCtx.getDatabasePath(DB_NAME)
                    target.parentFile?.mkdirs()
                    synchronized(dbLock) {
                        try {
                            helper?.close()
                        } catch (_: Throwable) {
                        }
                        helper = null

                        if (target.exists()) {
                            FileInputStream(target).use { inp ->
                                FileOutputStream(backupFile).use { out ->
                                    inp.copyTo(out)
                                }
                            }
                        }

                        File(target.path + "-wal").delete()
                        File(target.path + "-shm").delete()
                        File(target.path + "-journal").delete()

                        try {
                            FileInputStream(tempFile).use { inp ->
                                FileOutputStream(target, false).use { out ->
                                    inp.copyTo(out)
                                    out.flush()
                                }
                            }
                            ok = true
                        } catch (copyError: Throwable) {
                            FileLog.e(copyError)
                            if (backupFile.exists()) {
                                FileInputStream(backupFile).use { inp ->
                                    FileOutputStream(target, false).use { out ->
                                        inp.copyTo(out)
                                        out.flush()
                                    }
                                }
                            }
                        }

                        lastSeenCache.clear()
                        readDateCache.clear()
                        pendingLastSeenReads.clear()
                        preloaded = false
                        helper = PrivacySqliteHelper(appCtx)
                        helper?.readableDatabase
                    }
                    ensurePreloadedAsync()
                }
            } catch (e: Throwable) {
                FileLog.e(e)
            } finally {
                tempFile.delete()
                backupFile.delete()
            }
            val result = ok
            AndroidUtilities.runOnUIThread { callback(result) }
        }
    }

    private fun checkpointTruncate(db: SQLiteDatabase) {
        try {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c ->
                c.moveToFirst()
            }
        } catch (e: Throwable) {
            FileLog.e(e)
        }
    }

    private fun isValidPrivacyDatabase(file: File): Boolean {
        if (!file.exists() || file.length() < 100L) return false
        val header = ByteArray(SQLITE_MAGIC.size)
        FileInputStream(file).use { inp ->
            if (inp.read(header) != header.size) return false
        }
        if (!header.contentEquals(SQLITE_MAGIC)) return false

        var checkDb: SQLiteDatabase? = null
        return try {
            checkDb = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val integrityOk = checkDb.rawQuery("PRAGMA quick_check", null).use { c ->
                c.moveToFirst() && "ok".equals(c.getString(0), ignoreCase = true)
            }
            if (!integrityOk) return false
            val tables = HashSet<String>()
            checkDb.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table'",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    tables.add(c.getString(0))
                }
            }
            tables.contains(TABLE_LAST_SEEN) && tables.contains(TABLE_READ_DATES)
        } catch (e: Throwable) {
            FileLog.e(e)
            false
        } finally {
            try {
                checkDb?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun putLastSeenCache(userId: Long, value: Int) {
        if (lastSeenCache.size > MAX_CACHE_SIZE && !lastSeenCache.containsKey(userId)) {
            val it = lastSeenCache.entries.iterator()
            var removed = 0
            while (it.hasNext() && removed < MAX_CACHE_SIZE / 4) {
                it.next()
                it.remove()
                removed++
            }
        }
        lastSeenCache[userId] = value
    }

    private fun putReadDateCache(key: ReadDateKey, value: Int) {
        if (readDateCache.size > MAX_CACHE_SIZE && !readDateCache.containsKey(key)) {
            val it = readDateCache.entries.iterator()
            var removed = 0
            while (it.hasNext() && removed < MAX_CACHE_SIZE / 4) {
                it.next()
                it.remove()
                removed++
            }
        }
        readDateCache[key] = value
    }

    @JvmStatic
    fun formatSize(bytes: Long): String {
        val ru = com.balgram.utils.BalgramStrings.isRussian()
        if (bytes < 1024L) {
            return if (ru) "$bytes Б" else "$bytes B"
        }
        val kb = bytes / 1024.0
        if (kb < 1024.0) {
            val num = if (ru) String.format(java.util.Locale.US, "%.1f", kb).replace('.', ',') else String.format(java.util.Locale.US, "%.1f", kb)
            return if (ru) "$num КБ" else "$num KB"
        }
        val mb = kb / 1024.0
        val num = if (ru) String.format(java.util.Locale.US, "%.2f", mb).replace('.', ',') else String.format(java.util.Locale.US, "%.2f", mb)
        return if (ru) "$num МБ" else "$num MB"
    }
}
