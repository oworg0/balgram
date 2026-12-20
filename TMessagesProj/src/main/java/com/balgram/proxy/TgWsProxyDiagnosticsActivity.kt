package com.balgram.proxy

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale

class TgWsProxyDiagnosticsActivity : BasePreferencesActivity(), TgWsProxyManager.Listener {

    enum class Item {
        TECH_DETAILS,
        CHECK_CONNECTION,
        LOG_VIEW,
        COPY_LOG,
        EXPORT_LOG,
        CLEAR_LOG;

        val id: Int = ordinal + 1
    }

    private var logContainer: FrameLayout? = null
    private var logTextView: TextView? = null

    override fun getTitle(): String = BalgramStrings.get(R.string.TgWsProxySectionDiagnostics)

    override fun onFragmentCreate(): Boolean {
        TgWsProxyManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        TgWsProxyManager.removeListener(this)
        logTextView = null
        logContainer = null
        super.onFragmentDestroy()
    }

    override fun createView(context: Context): View {
        val textView = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText))
            setTextIsSelectable(true)
            setLineSpacing(AndroidUtilities.dp(2f).toFloat(), 1f)
            setPadding(
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(12f),
            )
            text = currentLogText()
        }
        logTextView = textView
        logContainer = FrameLayout(context).apply {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
            addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        }
        return super.createView(context)
    }

    override fun onTgWsProxyStatusChanged(status: TgWsProxyStatus) {
        logTextView?.text = currentLogText()
        if (fragmentView != null) {
            listView.adapter?.update(false)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(
            TgWsProxyRow.InfoFactory.of(
                Item.TECH_DETAILS.id,
                R.drawable.msg_stats,
                BalgramStrings.get(R.string.TgWsProxyTechDetails),
                buildTechDetails(TgWsProxyManager.getStatus()),
                boldTitle = true,
            )
        )
        items.add(
            uButton(
                Item.CHECK_CONNECTION,
                BalgramStrings.get(R.string.TgWsProxyCheckConnection),
                R.drawable.msg_retry,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(BalgramStrings.get(R.string.TgWsProxyLogs)))
        logContainer?.let { container ->
            logTextView?.text = currentLogText()
            items.add(UItem.asCustom(Item.LOG_VIEW.id, container))
        }
        items.add(
            uButton(
                Item.COPY_LOG,
                BalgramStrings.get(R.string.TgWsProxyCopyLog),
                R.drawable.msg_copy,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.EXPORT_LOG,
                BalgramStrings.get(R.string.TgWsProxyExportLog),
                R.drawable.msg_share,
                searchable = false,
            )
        )
        items.add(
            uButton(
                Item.CLEAR_LOG,
                BalgramStrings.get(R.string.TgWsProxyClearLog),
                R.drawable.msg_delete,
                red = true,
                searchable = false,
            )
        )
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > Item.entries.size) return
        when (Item.entries[item.id - 1]) {
            Item.CHECK_CONNECTION -> TgWsProxyManager.checkLoopbackConnection { ok, ms, endpoint ->
                if (fragmentView == null) return@checkLoopbackConnection
                val msg = if (ok) {
                    "${BalgramStrings.get(R.string.TgWsProxyCheckOk)} ($endpoint, ${ms}ms)"
                } else {
                    "${BalgramStrings.get(R.string.TgWsProxyCheckFailed)} ($endpoint)"
                }
                BulletinFactory.of(this).createSimpleBulletin(
                    if (ok) R.drawable.outline_shield_check else R.drawable.msg_info,
                    msg,
                ).show()
            }

            Item.COPY_LOG -> {
                val full = buildExportContent()
                AndroidUtilities.addToClipboard(full)
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_copy,
                    BalgramStrings.get(R.string.TgWsProxyLogCopied),
                ).show()
            }

            Item.EXPORT_LOG -> exportLogFile()

            Item.CLEAR_LOG -> {
                TgWsProxyManager.clearLogs()
                logTextView?.text = currentLogText()
                BulletinFactory.of(this).createSimpleBulletin(
                    R.drawable.msg_delete,
                    BalgramStrings.get(R.string.TgWsProxyLogCleared),
                ).show()
            }

            Item.TECH_DETAILS, Item.LOG_VIEW -> Unit
        }
    }

    private fun exportLogFile() {
        val act = parentActivity ?: return
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(act.cacheDir, "balgram_tgwsproxy_$stamp.log")
            file.writeText(buildExportContent(), StandardCharsets.UTF_8)
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(intent, BalgramStrings.get(R.string.TgWsProxyExportLog)))
        } catch (_: Throwable) {
            BulletinFactory.of(this).createSimpleBulletin(
                R.drawable.msg_info,
                BalgramStrings.get(R.string.TgWsProxyExportFailed),
            ).show()
        }
    }

    private fun currentLogText(): String =
        TgWsProxyManager.getRecentLogsText(80).ifEmpty {
            BalgramStrings.get(R.string.TgWsProxyLogsEmpty)
        }

    private fun buildExportContent(): String {
        val st = TgWsProxyManager.getStatus()
        val sb = StringBuilder()
        sb.appendLine("=== balGram TgWsProxy diagnostics ===")
        sb.appendLine(buildTechDetails(st))
        sb.appendLine("=== log ===")
        val logs = TgWsProxyManager.getRecentLogs()
        if (logs.isEmpty()) {
            sb.appendLine(BalgramStrings.get(R.string.TgWsProxyLogsEmpty))
        } else {
            for (line in logs) sb.appendLine(line)
        }
        return sb.toString()
    }

    private fun buildTechDetails(st: TgWsProxyStatus): String {
        val russian = BalgramStrings.isRussian()
        val lines = ArrayList<String>(6)
        lines.add("state=${st.state.name}  profile=${st.networkProfile}  restarts=${st.restartAttempt}")
        val ep = st.endpoint()
        if (ep.isNotEmpty()) lines.add("endpoint=$ep")
        if (st.route.isNotEmpty()) lines.add("route=${st.route}")
        lines.add(
            "conn=${st.activeConnections}  tx=${TgWsProxyStatus.formatBytes(st.txBytes, russian)}  " +
                "rx=${TgWsProxyStatus.formatBytes(st.rxBytes, russian)}"
        )
        if (st.lastError.isNotEmpty()) {
            lines.add("lastError=${st.lastError}")
        }
        return lines.joinToString("\n")
    }
}
