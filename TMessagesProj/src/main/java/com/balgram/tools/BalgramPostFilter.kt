package com.balgram.tools

import android.content.Context
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ChatObject
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object BalgramPostFilter {

    const val VIEW_TYPE_FILTERED_HIDDEN = 29
    const val VIEW_TYPE_FILTERED_COLLAPSED = 30

    private val expandedKeys = ConcurrentHashMap.newKeySet<String>()

    private fun expandKey(message: MessageObject): String {
        val groupId = message.groupId
        return if (groupId != 0L) {
            "g_${message.dialogId}_$groupId"
        } else {
            "m_${message.dialogId}_${message.id}"
        }
    }

    @JvmStatic
    fun clearExpanded() {
        expandedKeys.clear()
    }

    @JvmStatic
    fun expand(message: MessageObject) {
        expandedKeys.add(expandKey(message))
    }

    @JvmStatic
    fun isBroadcastChannel(chat: TLRPC.Chat?): Boolean {
        return chat != null && ChatObject.isChannel(chat) && !chat.megagroup
    }

    /**
     * Returns custom ChatActivityAdapter viewType (29/30) if this channel post should be filtered,
     * or -1 if it should render normally.
     */
    @JvmStatic
    fun getFilteredViewType(
        chat: TLRPC.Chat?,
        message: MessageObject?,
        groupedMessages: MessageObject.GroupedMessages?,
    ): Int {
        if (!BalgramToolsConfig.postFilterEnabled) return -1
        if (!isBroadcastChannel(chat)) return -1
        if (message == null || message.messageOwner == null) return -1
        if (message.type == MessageObject.TYPE_DATE) return -1
        if (message.messageOwner.action != null) return -1

        val words = BalgramToolsConfig.getStopWords()
        if (words.isEmpty()) return -1

        if (expandedKeys.contains(expandKey(message))) return -1

        if (!matchesAnyStopWord(message, groupedMessages, words)) return -1

        return if (BalgramToolsConfig.postFilterMode == BalgramToolsConfig.POST_FILTER_MODE_HIDE) {
            VIEW_TYPE_FILTERED_HIDDEN
        } else {
            VIEW_TYPE_FILTERED_COLLAPSED
        }
    }

    private fun matchesAnyStopWord(
        message: MessageObject,
        groupedMessages: MessageObject.GroupedMessages?,
        words: List<String>,
    ): Boolean {
        val sb = StringBuilder()
        appendText(sb, message.caption)
        appendText(sb, message.messageOwner?.message)
        if (message.type == MessageObject.TYPE_TEXT) {
            appendText(sb, message.messageText)
        }
        if (groupedMessages != null) {
            for (m in groupedMessages.messages) {
                if (m == null) continue
                appendText(sb, m.caption)
                appendText(sb, m.messageOwner?.message)
            }
        }
        if (sb.isEmpty()) return false
        val haystack = sb.toString().lowercase(Locale.getDefault())
        for (word in words) {
            val needle = word.trim().lowercase(Locale.getDefault())
            if (needle.isNotEmpty() && haystack.contains(needle)) {
                return true
            }
        }
        return false
    }

    private fun appendText(sb: StringBuilder, cs: CharSequence?) {
        if (cs.isNullOrEmpty()) return
        if (sb.isNotEmpty()) sb.append('\n')
        sb.append(cs)
    }

    @JvmStatic
    fun showStopWordsDialog(
        context: Context,
        resourcesProvider: Theme.ResourcesProvider?,
        onUpdated: () -> Unit,
    ) {
        val working = ArrayList(BalgramToolsConfig.getStopWords())
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
        }

        val input = EditTextBoldCursor(context).apply {
            hint = BalgramStrings.get(R.string.BalgramToolsStopWordsHint)
            setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider))
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider))
            setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider))
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            minLines = 1
            imeOptions = EditorInfo.IME_ACTION_NONE
            background = Theme.createEditTextDrawable(context, true)
        }

        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scrollView = ScrollView(context).apply {
            addView(listLayout)
        }

        lateinit var rebuildList: () -> Unit
        rebuildList = {
            listLayout.removeAllViews()
            if (working.isEmpty()) {
                val empty = TextView(context).apply {
                    text = BalgramStrings.get(R.string.BalgramToolsStopWordsEmpty)
                    setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider))
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                    gravity = Gravity.CENTER
                    setPadding(dp(8f), dp(16f), dp(8f), dp(16f))
                }
                listLayout.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            } else {
                for ((idx, word) in working.withIndex()) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8f), dp(10f), dp(8f), dp(10f))
                        background = Theme.createSelectorDrawable(
                            Theme.getColor(Theme.key_listSelector, resourcesProvider),
                            Theme.RIPPLE_MASK_ALL,
                        )
                        setOnClickListener {
                            if (idx in working.indices) {
                                working.removeAt(idx)
                                BalgramToolsConfig.setStopWords(working)
                                onUpdated()
                                rebuildList()
                            }
                        }
                    }
                    val label = TextView(context).apply {
                        text = word
                        setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider))
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    val remove = TextView(context).apply {
                        text = "×"
                        setTextColor(Theme.getColor(Theme.key_text_RedBold, resourcesProvider))
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
                        setPadding(dp(10f), 0, dp(4f), 0)
                    }
                    row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f))
                    row.addView(remove, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT))
                    listLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
                }
            }
        }

        val addBtn = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramToolsStopWordsAdd)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider))
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            typeface = org.telegram.messenger.AndroidUtilities.bold()
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = Theme.createSelectorDrawable(
                Theme.getColor(Theme.key_listSelector, resourcesProvider),
                Theme.RIPPLE_MASK_ALL,
            )
            setOnClickListener {
                val raw = input.text?.toString() ?: ""
                val tokens = raw.split(',', '\n', ';')
                var added = false
                for (t in tokens) {
                    val clean = t.trim()
                    if (clean.isNotEmpty() && working.none { it.equals(clean, ignoreCase = true) }) {
                        working.add(clean)
                        added = true
                    }
                }
                if (added) {
                    BalgramToolsConfig.setStopWords(working)
                    onUpdated()
                    rebuildList()
                }
                input.setText("")
            }
        }

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f))
            addView(addBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8f, 0f, 0f, 0f))
        }

        root.addView(inputRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 220, 0f, 10f, 0f, 0f))

        val hintView = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramToolsPostHiddenBannerHint)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider))
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setPadding(dp(4f), dp(8f), dp(4f), 0)
        }
        root.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        rebuildList()

        val builder = AlertDialog.Builder(context, resourcesProvider)
        builder.setTitle(BalgramStrings.get(R.string.BalgramToolsStopWords))
        builder.setView(root)
        builder.setNeutralButton(BalgramStrings.get(R.string.BalgramToolsStopWordsClear)) { _, _ ->
            working.clear()
            BalgramToolsConfig.setStopWords(emptyList())
            onUpdated()
        }
        builder.setPositiveButton(BalgramStrings.get(R.string.OK), null)
        builder.create().show()
    }
}
