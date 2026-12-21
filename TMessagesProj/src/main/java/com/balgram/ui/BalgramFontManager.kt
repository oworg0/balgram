package com.balgram.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.exteragram.messenger.useSystemFonts
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object BalgramFontManager {

    const val MODE_TELEGRAM_DEFAULT = 0
    const val MODE_SYSTEM = 1
    const val MODE_CUSTOM = 2

    private const val PREFS_NAME = "balgram_fonts"
    private const val KEY_MODE = "font_mode"
    private const val KEY_CUSTOM_FONT_NAME = "custom_font_name"
    private const val CUSTOM_FONT_FILE = "balgram_custom_font.ttf"
    private const val TEMP_FONT_FILE = "balgram_custom_font_tmp.ttf"
    private const val MAX_FONT_SIZE_BYTES = 32L * 1024L * 1024L

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedMode = MODE_SYSTEM

    @Volatile
    private var cachedFontName = ""

    @Volatile
    private var baseCustomTypeface: Typeface? = null

    @Volatile
    private var customTypefaceLoadAttempted = false

    @Volatile
    private var customFontFileExists: Boolean? = null

    private val styledCache = ConcurrentHashMap<Int, Typeface>()
    private val lock = Any()

    private fun prefs(context: Context? = ApplicationLoader.applicationContext): SharedPreferences? {
        return try {
            context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val p = prefs() ?: return
            if (p.contains(KEY_MODE)) {
                cachedMode = p.getInt(KEY_MODE, MODE_SYSTEM).coerceIn(MODE_TELEGRAM_DEFAULT, MODE_CUSTOM)
            } else {
                // Respect existing ExteraConfig.useSystemFonts choice on first run.
                cachedMode = if (useSystemFonts) MODE_SYSTEM else MODE_TELEGRAM_DEFAULT
            }
            cachedFontName = p.getString(KEY_CUSTOM_FONT_NAME, "") ?: ""
            customFontFileExists = checkCustomFontFileOnDisk()
            loaded = true
        }
    }

    private fun checkCustomFontFileOnDisk(): Boolean {
        val ctx = ApplicationLoader.applicationContext ?: return false
        return try {
            val file = File(ctx.filesDir, CUSTOM_FONT_FILE)
            file.exists() && file.length() > 0L
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun getFontMode(): Int {
        ensureLoaded()
        return if (cachedMode == MODE_CUSTOM && !hasCustomFontFile()) {
            MODE_TELEGRAM_DEFAULT
        } else {
            cachedMode
        }
    }

    @JvmStatic
    fun getCustomFontName(): String {
        ensureLoaded()
        return cachedFontName
    }

    @JvmStatic
    fun isCustomFontActive(): Boolean {
        ensureLoaded()
        return cachedMode == MODE_CUSTOM && hasCustomFontFile()
    }

    @JvmStatic
    fun hasCustomFontFile(): Boolean {
        customFontFileExists?.let { return it }
        synchronized(lock) {
            customFontFileExists?.let { return it }
            return checkCustomFontFileOnDisk().also { customFontFileExists = it }
        }
    }

    @JvmStatic
    fun setMode(mode: Int) {
        ensureLoaded()
        val normalized = mode.coerceIn(MODE_TELEGRAM_DEFAULT, MODE_CUSTOM)
        synchronized(lock) {
            cachedMode = normalized
            prefs()?.edit()?.putInt(KEY_MODE, normalized)?.apply()
        }
        when (normalized) {
            MODE_TELEGRAM_DEFAULT -> useSystemFonts = false
            MODE_SYSTEM -> useSystemFonts = true
        }
        clearCache()
    }

    @JvmStatic
    fun resetCustomFont() {
        val ctx = ApplicationLoader.applicationContext
        if (ctx != null) {
            try {
                File(ctx.filesDir, CUSTOM_FONT_FILE).delete()
            } catch (_: Throwable) {
            }
        }
        synchronized(lock) {
            cachedFontName = ""
            cachedMode = MODE_TELEGRAM_DEFAULT
            customFontFileExists = false
            prefs()?.edit()
                ?.putInt(KEY_MODE, MODE_TELEGRAM_DEFAULT)
                ?.remove(KEY_CUSTOM_FONT_NAME)
                ?.apply()
        }
        useSystemFonts = false
        clearCache()
    }

    @JvmStatic
    fun clearCache() {
        synchronized(lock) {
            baseCustomTypeface = null
            customTypefaceLoadAttempted = false
            styledCache.clear()
        }
        AndroidUtilities.clearTypefaceCache()
    }

    /**
     * Hook called from AndroidUtilities.getTypeface(String assetPath).
     * Returns null when custom font is inactive or when the requested font must not be overridden.
     */
    @JvmStatic
    fun getCustomTypeface(assetPath: String?): Typeface? {
        if (assetPath.isNullOrEmpty()) return null
        ensureLoaded()
        if (cachedMode != MODE_CUSTOM) return null

        val lower = assetPath.lowercase(Locale.ROOT)
        if (lower.contains("rmono") || lower.contains("mono") || lower.contains("emoji")) {
            return null
        }

        val base = loadBaseCustomTypeface() ?: return null
        val isBold = lower.contains("medium") || lower.contains("bold") || lower.contains("semibold")
        val isItalic = lower.contains("italic")
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        if (style == Typeface.NORMAL) {
            return base
        }
        return styledCache.getOrPut(style) {
            try {
                Typeface.create(base, style) ?: base
            } catch (_: Throwable) {
                base
            }
        }
    }

    private fun loadBaseCustomTypeface(): Typeface? {
        baseCustomTypeface?.let { return it }
        if (customTypefaceLoadAttempted) return null
        synchronized(lock) {
            baseCustomTypeface?.let { return it }
            if (customTypefaceLoadAttempted) return null
            customTypefaceLoadAttempted = true
            val ctx = ApplicationLoader.applicationContext ?: return null
            val file = File(ctx.filesDir, CUSTOM_FONT_FILE)
            if (!file.exists() || file.length() == 0L) return null
            return try {
                Typeface.createFromFile(file)?.also { baseCustomTypeface = it }
            } catch (e: Throwable) {
                FileLog.e("BalgramFontManager failed to load custom font", e)
                null
            }
        }
    }

    /**
     * Copies and validates a font file chosen via ACTION_OPEN_DOCUMENT.
     * Returns the display file name on success, or null on failure.
     */
    @JvmStatic
    fun importFontFromUri(context: Context, uri: Uri): String? {
        val tempFile = File(context.filesDir, TEMP_FONT_FILE)
        val targetFile = File(context.filesDir, CUSTOM_FONT_FILE)
        return try {
            val displayName = queryDisplayName(context, uri) ?: "custom_font.ttf"
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_FONT_SIZE_BYTES) {
                            tempFile.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                    if (total == 0L) {
                        tempFile.delete()
                        return null
                    }
                }
            } ?: return null

            // Validate the font file before committing it.
            val validated = Typeface.createFromFile(tempFile) ?: run {
                tempFile.delete()
                return null
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            synchronized(lock) {
                cachedFontName = displayName
                cachedMode = MODE_CUSTOM
                baseCustomTypeface = validated
                customTypefaceLoadAttempted = true
                customFontFileExists = true
                styledCache.clear()
                prefs()?.edit()
                    ?.putInt(KEY_MODE, MODE_CUSTOM)
                    ?.putString(KEY_CUSTOM_FONT_NAME, displayName)
                    ?.apply()
            }
            AndroidUtilities.clearTypefaceCache()
            displayName
        } catch (e: Throwable) {
            FileLog.e("BalgramFontManager import failed", e)
            try {
                tempFile.delete()
            } catch (_: Throwable) {
            }
            null
        }
    }

    @JvmStatic
    fun createOpenFontDocumentIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "font/ttf",
                    "font/otf",
                    "application/x-font-ttf",
                    "application/x-font-truetype",
                    "application/x-font-opentype",
                    "application/font-sfnt",
                    "application/octet-stream",
                ),
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @JvmStatic
    fun softRestartActivity(activity: Activity?) {
        activity ?: return
        AndroidUtilities.runOnUIThread({
            if (!activity.isFinishing && !activity.isDestroyed) {
                activity.recreate()
            }
        }, 120)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }
}
