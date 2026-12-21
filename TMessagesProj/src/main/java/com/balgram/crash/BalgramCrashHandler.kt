package com.balgram.crash

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.balgram.preferences.BalgramHeaderCell
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildVars
import org.telegram.messenger.FileLog
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.LaunchActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BalgramCrashHandler {

    private const val CRASH_FILE_NAME = "balgram_last_crash.txt"
    private const val ARCHIVE_FILE_NAME = "balgram_last_crash_archived.txt"
    private const val BOT_URL = "https://t.me/balgrambot"
    private const val MAX_REPORT_CHARS = 32_000

    @Volatile
    private var installed = false

    @Volatile
    private var dialogShownInSession = false

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @JvmStatic
    fun install() {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val existing = Thread.getDefaultUncaughtExceptionHandler()
            previousHandler = existing
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    writeCrashReport(thread, throwable)
                } catch (_: Throwable) {
                    // Never block process termination while saving crash logs.
                } finally {
                    existing?.uncaughtException(thread, throwable)
                }
            }
            installed = true
        }
    }

    private fun getCrashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)

    private fun getArchiveFile(context: Context): File = File(context.filesDir, ARCHIVE_FILE_NAME)

    private fun writeCrashReport(thread: Thread?, throwable: Throwable) {
        val context = ApplicationLoader.applicationContext ?: return
        val file = getCrashFile(context)
        val report = buildReport(thread, throwable)
        file.writeText(report, Charsets.UTF_8)
    }

    private fun buildReport(thread: Thread?, throwable: Throwable): String {
        val buildFlavor = if (BuildVars.IS_LITE_VERSION) "Lite" else "Full"
        val version = try {
            BalgramHeaderCell.BALGRAM_VERSION_NAME
        } catch (_: Throwable) {
            "1.0.1"
        }
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        val manufacturer = Build.MANUFACTURER ?: "unknown"
        val model = Build.MODEL ?: "unknown"
        val device = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model"
        }
        val rawTrace = Log.getStackTraceString(throwable)
        val trace = if (rawTrace.length > MAX_REPORT_CHARS) {
            rawTrace.substring(0, MAX_REPORT_CHARS) + "\n... (truncated)"
        } else {
            rawTrace
        }

        return buildString {
            appendLine("=== balGram Crash Report ===")
            appendLine("Version: $version")
            appendLine("Build: $buildFlavor")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: $device")
            appendLine("Time: $timestamp")
            appendLine("Thread: ${thread?.name ?: "unknown"}")
            appendLine()
            appendLine(trace.trimEnd())
        }
    }

    @JvmStatic
    fun checkAndShowCrashDialog(activity: Activity?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed || dialogShownInSession) {
            return
        }
        val crashFile = getCrashFile(activity)
        if (!crashFile.exists() || crashFile.length() == 0L) {
            return
        }

        val reportText = try {
            crashFile.readText(Charsets.UTF_8)
        } catch (e: Throwable) {
            FileLog.e("BalgramCrashHandler read error", e)
            return
        }

        // Archive and remove the pending file immediately so the dialog never loops.
        try {
            val archiveFile = getArchiveFile(activity)
            if (archiveFile.exists()) {
                archiveFile.delete()
            }
            if (!crashFile.renameTo(archiveFile)) {
                archiveFile.writeText(reportText, Charsets.UTF_8)
                crashFile.delete()
            }
        } catch (e: Throwable) {
            FileLog.e("BalgramCrashHandler archive error", e)
            try {
                crashFile.delete()
            } catch (_: Throwable) {
            }
        }

        if (reportText.isBlank()) {
            return
        }

        dialogShownInSession = true
        AndroidUtilities.runOnUIThread {
            if (activity.isFinishing || activity.isDestroyed) return@runOnUIThread
            showCrashDialog(activity, reportText)
        }
    }

    private fun showCrashDialog(activity: Activity, reportText: String) {
        val builder = AlertDialog.Builder(activity)
        builder.setTitle(BalgramStrings.get(R.string.BalgramCrashDialogTitle))
        builder.setMessage(BalgramStrings.get(R.string.BalgramCrashDialogMessage))
        builder.setPositiveButton(BalgramStrings.get(R.string.BalgramCrashSendBot)) { _, _ ->
            copyToClipboard(activity, reportText)
            showCopiedBulletin(activity)
            openSupportBot(activity)
        }
        builder.setNeutralButton(BalgramStrings.get(R.string.BalgramCrashCopyLog)) { _, _ ->
            copyToClipboard(activity, reportText)
            showCopiedBulletin(activity)
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.BalgramCrashClose), null)
        builder.show()
    }

    private fun copyToClipboard(context: Context, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("balGram crash log", text))
        } catch (e: Throwable) {
            FileLog.e("BalgramCrashHandler copy error", e)
        }
    }

    private fun showCopiedBulletin(activity: Activity) {
        try {
            val msg = BalgramStrings.get(R.string.BalgramCrashCopiedToBot)
            val fragment = (activity as? LaunchActivity)?.getActionBarLayout()?.lastFragment
            if (fragment != null) {
                BulletinFactory.of(fragment)
                    .createSimpleBulletin(R.raw.copy, msg)
                    .show()
            } else {
                BulletinFactory.global()
                    .createSimpleBulletin(R.raw.copy, msg)
                    .show()
            }
        } catch (e: Throwable) {
            FileLog.e("BalgramCrashHandler bulletin error", e)
        }
    }

    private fun openSupportBot(activity: Activity) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(BOT_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (e: Throwable) {
            FileLog.e("BalgramCrashHandler open bot error", e)
        }
    }
}
