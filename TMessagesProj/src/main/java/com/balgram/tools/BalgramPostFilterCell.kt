package com.balgram.tools

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper

class BalgramPostFilterHiddenView(context: Context) : View(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 0)
    }
}

class BalgramPostFilterPlaceholderCell(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
) : FrameLayout(context) {

    private val pill = TextView(context)
    private val pillBg = GradientDrawable().apply {
        cornerRadius = dp(14f).toFloat()
    }

    init {
        setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
        pill.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            text = BalgramStrings.get(R.string.BalgramToolsPostHiddenBanner)
            background = pillBg
        }
        addView(
            pill,
            LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT,
                LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        updateColors()
    }

    fun updateColors() {
        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val bgColor = Theme.getColor(Theme.key_chat_serviceBackground, resourcesProvider)
        pillBg.setColor(Theme.multAlpha(bgColor, if (isDark) 0.72f else 0.65f))
        pill.setTextColor(Theme.getColor(Theme.key_chat_serviceText, resourcesProvider))
    }

    fun bind(messageObject: MessageObject, onExpand: Runnable) {
        updateColors()
        pill.text = BalgramStrings.get(R.string.BalgramToolsPostHiddenBanner)
        setOnClickListener {
            BalgramPostFilter.expand(messageObject)
            onExpand.run()
        }
    }
}
