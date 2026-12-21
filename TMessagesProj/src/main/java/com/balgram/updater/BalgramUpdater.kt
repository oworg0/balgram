package com.balgram.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.balgram.preferences.BalgramHeaderCell
import com.balgram.utils.BalgramStrings
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildVars
import org.telegram.messenger.FileLog
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object BalgramUpdater {

    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/oworg0/balgram/releases/latest"
    private const val PREFS_NAME = "balgram_updater"
    private const val KEY_AUTO_CHECK = "auto_check_enabled"
    private const val KEY_LAST_CHECK = "last_check_time"
    private const val KEY_SKIPPED_VERSION = "skipped_version"
    private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val UPDATE_CACHE_DIR = "balgram_update"

    private val checking = AtomicBoolean(false)
    private val downloading = AtomicBoolean(false)
    private var dialogShownForVersion: String? = null
    private var pendingInstallFile: File? = null

    data class ReleaseInfo(
        val version: String,
        val tagName: String,
        val body: String,
        val htmlUrl: String,
        val apkName: String?,
        val apkUrl: String?,
        val apkSize: Long,
    )

    private fun prefs(): SharedPreferences? = try {
        ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    } catch (_: Throwable) {
        null
    }

    @JvmStatic
    var autoCheckEnabled: Boolean
        get() = prefs()?.getBoolean(KEY_AUTO_CHECK, true) ?: true
        set(value) {
            prefs()?.edit()?.putBoolean(KEY_AUTO_CHECK, value)?.apply()
        }

    @JvmStatic
    var lastCheckTime: Long
        get() = prefs()?.getLong(KEY_LAST_CHECK, 0L) ?: 0L
        set(value) {
            prefs()?.edit()?.putLong(KEY_LAST_CHECK, value)?.apply()
        }

    @JvmStatic
    var skippedVersion: String?
        get() = prefs()?.getString(KEY_SKIPPED_VERSION, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs()?.edit()?.apply {
                if (value.isNullOrBlank()) remove(KEY_SKIPPED_VERSION) else putString(KEY_SKIPPED_VERSION, value)
            }?.apply()
        }

    @JvmStatic
    fun maybeCheckOnLaunch(activity: Activity?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        if (!autoCheckEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastCheckTime < AUTO_CHECK_INTERVAL_MS) return
        checkForUpdates(activity = activity, fragment = null, force = false)
    }

    @JvmStatic
    @JvmOverloads
    fun checkForUpdates(
        activity: Activity?,
        fragment: BaseFragment? = null,
        force: Boolean = true,
        onComplete: Runnable? = null,
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onComplete?.run()
            return
        }
        if (!checking.compareAndSet(false, true)) {
            onComplete?.run()
            return
        }

        val activityRef = WeakReference(activity)
        val fragmentRef = if (fragment != null) WeakReference(fragment) else null

        var progressDialog: AlertDialog? = null
        if (force) {
            try {
                progressDialog = AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER)
                progressDialog.setCanCancel(false)
                progressDialog.showDelayed(200)
            } catch (_: Throwable) {
                progressDialog = null
            }
        }
        val loadingDialog = progressDialog

        Utilities.globalQueue.postRunnable {
            var release: ReleaseInfo? = null
            var errorMessage: String? = null
            try {
                release = fetchLatestRelease()
                lastCheckTime = System.currentTimeMillis()
            } catch (t: Throwable) {
                FileLog.e("BalgramUpdater check failed", t)
                errorMessage = t.message ?: t.javaClass.simpleName
            } finally {
                checking.set(false)
            }

            AndroidUtilities.runOnUIThread {
                try {
                    loadingDialog?.dismiss()
                } catch (_: Throwable) {
                }
                onComplete?.run()

                val act = activityRef.get()
                if (act == null || act.isFinishing || act.isDestroyed) return@runOnUIThread
                val frag = fragmentRef?.get()

                if (release == null) {
                    if (force) {
                        val msg = if (!errorMessage.isNullOrBlank()) {
                            BalgramStrings.get(R.string.BalgramUpdaterCheckFailed)
                        } else {
                            BalgramStrings.get(R.string.BalgramUpdaterCheckFailed)
                        }
                        showFeedback(act, frag, msg)
                    }
                    return@runOnUIThread
                }

                val currentVersion = BalgramHeaderCell.BALGRAM_VERSION_NAME
                val isNewer = compareVersions(release.version, currentVersion) > 0
                if (!isNewer) {
                    if (force) {
                        showFeedback(act, frag, BalgramStrings.get(R.string.BalgramUpdaterUpToDate))
                    }
                    return@runOnUIThread
                }

                if (!force) {
                    if (skippedVersion == release.version) return@runOnUIThread
                    if (dialogShownForVersion == release.version) return@runOnUIThread
                }

                dialogShownForVersion = release.version
                showUpdateDialog(act, frag, release)
            }
        }
    }

    @JvmStatic
    fun resumePendingInstallIfPermitted(activity: Activity?) {
        val file = pendingInstallFile ?: return
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            return
        }
        pendingInstallFile = null
        launchInstallerIntent(activity, file)
    }

    private fun showFeedback(activity: Activity, fragment: BaseFragment?, message: String) {
        try {
            if (fragment != null && fragment.parentActivity != null) {
                BulletinFactory.of(fragment)
                    .createSimpleBulletin(R.raw.info, message)
                    .show()
                return
            }
        } catch (_: Throwable) {
        }
        try {
            AlertDialog.Builder(activity)
                .setTitle(BalgramStrings.get(R.string.BalgramAppName))
                .setMessage(message)
                .setPositiveButton(BalgramStrings.get(R.string.BalgramCrashClose), null)
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun fetchLatestRelease(): ReleaseInfo {
        val conn = (URL(GITHUB_LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "balGram/${BalgramHeaderCell.BALGRAM_VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val text = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(text)
            val tagName = json.optString("tag_name").trim()
            val version = normalizeVersion(tagName)
            val body = json.optString("body").trim()
            val htmlUrl = json.optString("html_url").trim()
            val asset = pickBestApkAsset(json)
            return ReleaseInfo(
                version = version,
                tagName = tagName.ifEmpty { "v$version" },
                body = body,
                htmlUrl = htmlUrl,
                apkName = asset?.first,
                apkUrl = asset?.second,
                apkSize = asset?.third ?: 0L,
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun pickBestApkAsset(releaseJson: JSONObject): Triple<String, String, Long>? {
        val assets = releaseJson.optJSONArray("assets") ?: return null
        val wantLite = BuildVars.IS_LITE_VERSION
        var best: Triple<String, String, Long>? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until assets.length()) {
            val obj = assets.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val url = obj.optString("browser_download_url").trim()
            val size = obj.optLong("size", 0L)
            if (!name.lowercase(Locale.ROOT).endsWith(".apk") || url.isEmpty()) continue

            val lower = name.lowercase(Locale.ROOT)
            val isLiteAsset = lower.contains("lite")
            val isFullAsset = lower.contains("full")
            val isArm64 = lower.contains("arm64") || lower.contains("aarch64")
            val isArm32 = lower.contains("armeabi") || lower.contains("armv7") || lower.contains("arm32")
            val isX86 = lower.contains("x86")

            var score = 0
            if (wantLite) {
                score += if (isLiteAsset) 100 else if (isFullAsset) -100 else 0
            } else {
                score += if (isFullAsset) 100 else if (isLiteAsset) -100 else 10
            }
            if (isArm64) score += 50
            if (isArm32 || isX86) score -= 40

            if (score > bestScore) {
                bestScore = score
                best = Triple(name, url, size)
            }
        }
        return best
    }

    private fun normalizeVersion(raw: String): String {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        return trimmed.substringBefore('-').substringBefore('+').trim()
    }

    @JvmStatic
    fun compareVersions(a: String, b: String): Int {
        val pa = normalizeVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
        val pb = normalizeVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun showUpdateDialog(
        activity: Activity,
        fragment: BaseFragment?,
        release: ReleaseInfo,
    ) {
        val resourcesProvider = fragment?.resourceProvider
        val flavorLabel = if (BuildVars.IS_LITE_VERSION) "Lite" else "Full"
        val title = String.format(
            Locale.ROOT,
            BalgramStrings.get(R.string.BalgramUpdaterAvailableTitle),
            release.version,
        )

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(4f), dp(24f), dp(4f))
        }

        val metaText = buildString {
            append(
                String.format(
                    Locale.ROOT,
                    BalgramStrings.get(R.string.BalgramUpdaterVersionInfo),
                    BalgramHeaderCell.BALGRAM_VERSION_NAME,
                    release.version,
                    flavorLabel,
                )
            )
            if (release.apkSize > 0L) {
                append(" · ")
                append(AndroidUtilities.formatFileSize(release.apkSize))
            }
        }
        container.addView(
            TextView(activity).apply {
                text = metaText
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider))
            },
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f),
        )

        val changelog = release.body.ifBlank { BalgramStrings.get(R.string.BalgramUpdaterNoChangelog) }
        val scrollView = ScrollView(activity).apply {
            addView(
                TextView(activity).apply {
                    text = changelog
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                    setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider))
                    setLineSpacing(dp(2f).toFloat(), 1.0f)
                }
            )
        }
        container.addView(
            scrollView,
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT),
        )

        val builder = AlertDialog.Builder(activity, resourcesProvider)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(BalgramStrings.get(R.string.BalgramUpdaterUpdateNow)) { _, _ ->
                if (!release.apkUrl.isNullOrBlank()) {
                    downloadAndInstall(activity, fragment, release)
                } else if (release.htmlUrl.isNotBlank()) {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                    } catch (_: Throwable) {
                    }
                }
            }
            .setNegativeButton(BalgramStrings.get(R.string.BalgramUpdaterLater), null)
            .setNeutralButton(BalgramStrings.get(R.string.BalgramUpdaterSkipVersion)) { _, _ ->
                skippedVersion = release.version
            }
        try {
            builder.create().show()
        } catch (t: Throwable) {
            FileLog.e("BalgramUpdater failed to show dialog", t)
        }
    }

    private fun downloadAndInstall(
        activity: Activity,
        fragment: BaseFragment?,
        release: ReleaseInfo,
    ) {
        val url = release.apkUrl ?: return
        if (!downloading.compareAndSet(false, true)) return

        val resourcesProvider = fragment?.resourceProvider
        val fileName = (release.apkName ?: "balgram-${release.version}.apk")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")

        val cancelled = AtomicBoolean(false)
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(12f), dp(24f), dp(8f))
        }
        val statusText = TextView(activity).apply {
            text = BalgramStrings.get(R.string.BalgramUpdaterDownloading)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider))
            gravity = Gravity.START
        }
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = release.apkSize <= 0L
        }
        val sizeText = TextView(activity).apply {
            text = if (release.apkSize > 0L) "0% · 0 B / ${AndroidUtilities.formatFileSize(release.apkSize)}" else ""
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider))
        }
        layout.addView(statusText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))
        layout.addView(progressBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 8f))
        layout.addView(sizeText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val dialog = AlertDialog.Builder(activity, resourcesProvider)
            .setTitle(String.format(Locale.ROOT, BalgramStrings.get(R.string.BalgramUpdaterAvailableTitle), release.version))
            .setView(layout)
            .setNegativeButton(BalgramStrings.get(R.string.BalgramUpdaterCancel)) { _, _ ->
                cancelled.set(true)
            }
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()

        val activityRef = WeakReference(activity)
        val fragmentRef = if (fragment != null) WeakReference(fragment) else null

        Utilities.globalQueue.postRunnable {
            var outputFile: File? = null
            var error: Throwable? = null
            var conn: HttpURLConnection? = null
            try {
                val cacheFolder = File(ApplicationLoader.applicationContext.cacheDir, UPDATE_CACHE_DIR)
                if (cacheFolder.exists()) {
                    cacheFolder.listFiles()?.forEach { runCatching { it.delete() } }
                } else {
                    cacheFolder.mkdirs()
                }
                val targetFile = File(cacheFolder, fileName)
                val tempFile = File(cacheFolder, "$fileName.part")

                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", "balGram/${BalgramHeaderCell.BALGRAM_VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSize
                var downloaded = 0L
                var lastUiUpdate = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (cancelled.get()) {
                                tempFile.delete()
                                return@postRunnable
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate >= 100L || (total > 0L && downloaded >= total)) {
                                lastUiUpdate = now
                                val dlSnapshot = downloaded
                                AndroidUtilities.runOnUIThread {
                                    if (total > 0L) {
                                        val pct = ((dlSnapshot * 100L) / total).toInt().coerceIn(0, 100)
                                        progressBar.isIndeterminate = false
                                        progressBar.progress = pct
                                        sizeText.text = "$pct% · ${AndroidUtilities.formatFileSize(dlSnapshot)} / ${AndroidUtilities.formatFileSize(total)}"
                                    } else {
                                        sizeText.text = AndroidUtilities.formatFileSize(dlSnapshot)
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                outputFile = targetFile
            } catch (t: Throwable) {
                FileLog.e("BalgramUpdater download failed", t)
                error = t
            } finally {
                conn?.disconnect()
                downloading.set(false)
            }

            AndroidUtilities.runOnUIThread {
                try {
                    dialog.dismiss()
                } catch (_: Throwable) {
                }
                if (cancelled.get()) return@runOnUIThread
                val act = activityRef.get()
                if (act == null || act.isFinishing || act.isDestroyed) return@runOnUIThread
                val frag = fragmentRef?.get()

                if (outputFile == null || error != null) {
                    showFeedback(act, frag, BalgramStrings.get(R.string.BalgramUpdaterDownloadFailed))
                    return@runOnUIThread
                }

                installApk(act, outputFile)
            }
        }
    }

    private fun installApk(activity: Activity, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = apkFile
            AlertDialog.Builder(activity)
                .setTitle(BalgramStrings.get(R.string.BalgramUpdaterPermissionTitle))
                .setMessage(BalgramStrings.get(R.string.BalgramUpdaterPermissionMessage))
                .setPositiveButton(BalgramStrings.get(R.string.BalgramUpdaterOpenSettings)) { _, _ ->
                    try {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}"),
                        )
                        activity.startActivity(intent)
                    } catch (t: Throwable) {
                        FileLog.e("BalgramUpdater failed to open unknown sources settings", t)
                    }
                }
                .setNegativeButton(BalgramStrings.get(R.string.BalgramUpdaterCancel)) { _, _ ->
                    pendingInstallFile = null
                }
                .show()
            return
        }
        launchInstallerIntent(activity, apkFile)
    }

    private fun launchInstallerIntent(activity: Activity, apkFile: File) {
        try {
            val authority = "${ApplicationLoader.getApplicationId()}.provider"
            val apkUri = FileProvider.getUriForFile(activity, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (t: Throwable) {
            FileLog.e("BalgramUpdater install launch failed", t)
            showFeedback(activity, null, BalgramStrings.get(R.string.BalgramUpdaterDownloadFailed))
        }
    }
}
