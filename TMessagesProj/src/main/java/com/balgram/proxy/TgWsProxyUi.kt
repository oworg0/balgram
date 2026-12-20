package com.balgram.proxy

import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView

/**
 * Reusable multiline row with left icon, title, wrapping subtitle, and divider,
 * integrated with UniversalAdapter via UItem.UItemFactory so rows support native
 * click ripples, RecyclerView recycling, and zero text clipping/overlap.
 */
internal class TgWsProxyRow(context: Context) : LinearLayout(context) {

    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private var needDivider = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            AndroidUtilities.dp(20f),
            AndroidUtilities.dp(12f),
            AndroidUtilities.dp(20f),
            AndroidUtilities.dp(12f),
        )
        setWillNotDraw(false)

        iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            colorFilter = PorterDuffColorFilter(
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon),
                PorterDuff.Mode.SRC_IN,
            )
        }
        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText))
        }
        subtitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2))
            setLineSpacing(AndroidUtilities.dp(2f).toFloat(), 1f)
        }
        val textCol = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 3f, 0f, 0f))
        }
        addView(iconView, LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, 0, 0, 20, 0))
        addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f))
    }

    fun bind(iconRes: Int, title: CharSequence?, subtitle: CharSequence?, boldTitle: Boolean, divider: Boolean) {
        iconView.setImageResource(iconRes)
        iconView.colorFilter = PorterDuffColorFilter(
            Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon),
            PorterDuff.Mode.SRC_IN,
        )
        titleView.typeface = if (boldTitle) AndroidUtilities.bold() else null
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText))
        subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2))
        titleView.text = title ?: ""
        val hasSub = !subtitle.isNullOrEmpty()
        subtitleView.visibility = if (hasSub) VISIBLE else GONE
        subtitleView.text = subtitle ?: ""
        needDivider = divider
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (needDivider) {
            val left = AndroidUtilities.dp(64f).toFloat()
            val y = height - 1f
            canvas.drawLine(left, y, width.toFloat(), y, Theme.dividerPaint)
        }
    }

    class ClickableFactory : UItem.UItemFactory<TgWsProxyRow>() {
        override fun createView(
            context: Context,
            listView: RecyclerListView,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): TgWsProxyRow = TgWsProxyRow(context)

        override fun bindView(
            view: android.view.View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter,
            listView: UniversalRecyclerView,
        ) {
            (view as TgWsProxyRow).bind(item.iconResId, item.text, item.subtext, item.checked, divider)
        }

        override fun isClickable(): Boolean = true

        companion object {
            init {
                setup(ClickableFactory())
            }

            fun of(
                id: Int,
                @DrawableRes iconRes: Int,
                title: CharSequence,
                subtitle: CharSequence,
                boldTitle: Boolean = false,
            ): UItem = UItem.ofFactory(ClickableFactory::class.java).apply {
                this.id = id
                this.iconResId = iconRes
                this.text = title
                this.subtext = subtitle
                this.checked = boldTitle
            }
        }
    }

    class InfoFactory : UItem.UItemFactory<TgWsProxyRow>() {
        override fun createView(
            context: Context,
            listView: RecyclerListView,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): TgWsProxyRow = TgWsProxyRow(context)

        override fun bindView(
            view: android.view.View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter,
            listView: UniversalRecyclerView,
        ) {
            (view as TgWsProxyRow).bind(item.iconResId, item.text, item.subtext, item.checked, divider)
        }

        override fun isClickable(): Boolean = false

        companion object {
            init {
                setup(InfoFactory())
            }

            fun of(
                id: Int,
                @DrawableRes iconRes: Int,
                title: CharSequence,
                subtitle: CharSequence,
                boldTitle: Boolean = false,
            ): UItem = UItem.ofFactory(InfoFactory::class.java).apply {
                this.id = id
                this.iconResId = iconRes
                this.text = title
                this.subtext = subtitle
                this.checked = boldTitle
            }
        }
    }
}

internal object TgWsProxyUi {

    fun showTextInputDialog(
        fragment: BaseFragment,
        title: String,
        hint: String,
        initialValue: String,
        inputHint: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        maxLines: Int = 1,
        onSave: (String) -> Unit,
    ) {
        val act = fragment.parentActivity ?: return
        val container = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(8f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(4f),
            )
        }
        if (hint.isNotEmpty()) {
            val hintView = TextView(act).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(Theme.getColor(Theme.key_dialogTextGray2, fragment.resourceProvider))
                text = hint
            }
            container.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))
        }
        val input = EditTextBoldCursor(act).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack, fragment.resourceProvider))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint, fragment.resourceProvider))
            this.hint = inputHint
            this.inputType = inputType
            setSingleLine(maxLines == 1)
            this.maxLines = maxLines
            setText(initialValue)
            setSelection(text?.length ?: 0)
        }
        container.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val builder = AlertDialog.Builder(act, fragment.resourceProvider)
        builder.setTitle(title)
        builder.setView(container)
        builder.setPositiveButton(BalgramStrings.get(R.string.TgWsProxySave)) { _, _ ->
            onSave(input.text?.toString() ?: "")
        }
        builder.setNegativeButton(BalgramStrings.get(R.string.TgWsProxyCancel), null)
        fragment.showDialog(builder.create())
    }

    val ROUTE_PRESETS: List<Pair<Int, List<String>>> = listOf(
        R.string.TgWsProxyPresetDefault to listOf(
            TgWsProxyConfig.ROUTE_CF_WORKER,
            TgWsProxyConfig.ROUTE_WSS,
            TgWsProxyConfig.ROUTE_CF_PROXY,
            TgWsProxyConfig.ROUTE_WS80,
            TgWsProxyConfig.ROUTE_TCP,
        ),
        R.string.TgWsProxyPresetCfFirst to listOf(
            TgWsProxyConfig.ROUTE_CF_WORKER,
            TgWsProxyConfig.ROUTE_CF_PROXY,
            TgWsProxyConfig.ROUTE_WSS,
            TgWsProxyConfig.ROUTE_WS80,
            TgWsProxyConfig.ROUTE_TCP,
        ),
        R.string.TgWsProxyPresetCfOnly to listOf(
            TgWsProxyConfig.ROUTE_CF_WORKER,
            TgWsProxyConfig.ROUTE_CF_PROXY,
        ),
        R.string.TgWsProxyPresetWssOnly to listOf(
            TgWsProxyConfig.ROUTE_WSS,
            TgWsProxyConfig.ROUTE_WS80,
        ),
    )

    fun routeOrderLabel(order: List<String>): String {
        val matched = ROUTE_PRESETS.firstOrNull { it.second == order }
        return if (matched != null) {
            BalgramStrings.get(matched.first)
        } else {
            order.joinToString(" → ")
        }
    }
}
