package com.balgram.privacy

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedTextView
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.FragmentSearchField
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Stories.DialogStoriesCell
import java.util.WeakHashMap

object GhostModeUiHelper {

    private val searchPills = WeakHashMap<FragmentSearchField, GhostSearchPillView>()
    private val storiesIndicators = WeakHashMap<DialogStoriesCell, ImageView>()
    private val actionBarDrawables = WeakHashMap<ActionBar, Drawable>()

    @JvmStatic
    fun attachSearchPill(
        searchField: FragmentSearchField?,
        actionBar: ActionBar?,
        dialogStoriesCell: DialogStoriesCell?,
        resourcesProvider: Theme.ResourcesProvider?,
        onLongClick: Runnable? = null,
    ) {
        if (searchField == null) return

        val existing = searchPills[searchField]
        if (existing != null) {
            existing.bindHeader(actionBar, dialogStoriesCell)
            existing.setOnPillLongClick(onLongClick)
            existing.updateColors()
            existing.updateVisibility()
            updateHeaderIndicator(actionBar, dialogStoriesCell, resourcesProvider)
            return
        }

        val pill = GhostSearchPillView(searchField.context, searchField, resourcesProvider).apply {
            bindHeader(actionBar, dialogStoriesCell)
            setOnPillLongClick(onLongClick)
        }
        val gravity = Gravity.CENTER_VERTICAL or (if (LocaleController.isRTL) Gravity.LEFT else Gravity.RIGHT)
        val marginLeft = if (LocaleController.isRTL) 6 else 0
        val marginRight = if (LocaleController.isRTL) 0 else 6
        searchField.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 28f, gravity, marginLeft.toFloat(), 0f, marginRight.toFloat(), 0f))
        searchField.setPillHost(pill)
        searchPills[searchField] = pill

        searchField.editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                pill.updateVisibility()
            }
        })

        updateHeaderIndicator(actionBar, dialogStoriesCell, resourcesProvider)
    }

    @JvmStatic
    fun setSearchExpanded(searchField: FragmentSearchField?, expanded: Boolean) {
        if (searchField == null) return
        searchPills[searchField]?.setSearchExpanded(expanded)
    }

    @JvmStatic
    fun updateColors(
        searchField: FragmentSearchField?,
        actionBar: ActionBar?,
        dialogStoriesCell: DialogStoriesCell?,
        resourcesProvider: Theme.ResourcesProvider?,
    ) {
        if (searchField != null) {
            searchPills[searchField]?.updateColors()
        }
        updateHeaderIndicator(actionBar, dialogStoriesCell, resourcesProvider)
    }

    @JvmStatic
    fun updateHeaderIndicator(
        actionBar: ActionBar?,
        dialogStoriesCell: DialogStoriesCell?,
        resourcesProvider: Theme.ResourcesProvider?,
    ) {
        val show = GhostModeConfig.isActive() && GhostModeConfig.showGhostIndicator
        val accent = resolveAccentColor(resourcesProvider)

        if (actionBar != null) {
            val titleView = actionBar.titleTextView
            if (titleView != null) {
                if (show) {
                    val drawable = actionBarDrawables.getOrPut(actionBar) {
                        createSizedGhostDrawable(actionBar.context, 18)
                    }
                    drawable.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
                    titleView.setRightDrawable2(drawable)
                } else if (actionBarDrawables.containsKey(actionBar) &&
                    titleView.rightDrawable2 === actionBarDrawables[actionBar]
                ) {
                    titleView.setRightDrawable2(null)
                }
                titleView.invalidate()
            }
        }

        if (dialogStoriesCell != null) {
            val indicator = getOrCreateStoriesIndicator(dialogStoriesCell)
            indicator.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
            indicator.visibility = if (show) View.VISIBLE else View.GONE
            indicator.invalidate()
            dialogStoriesCell.invalidate()
        }
    }

    @JvmStatic
    fun layoutStoriesTitleIndicator(
        cell: DialogStoriesCell?,
        emojiStatusView: View?,
        titleAnchor: AnimatedTextView?,
        titleScale: Float,
        titleBaseY: Float,
        progress: Float,
    ) {
        if (cell == null || titleAnchor == null) return
        val show = GhostModeConfig.isActive() && GhostModeConfig.showGhostIndicator
        val indicator = storiesIndicators[cell] ?: if (show) getOrCreateStoriesIndicator(cell) else return
        if (!show) {
            indicator.visibility = View.GONE
            return
        }
        indicator.visibility = if (progress > 0.01f) View.VISIBLE else View.GONE
        val hasStatus = emojiStatusView != null && emojiStatusView.visibility == View.VISIBLE && emojiStatusView.alpha > 0.05f
        val extraStatusOffset = if (hasStatus) dp(24f) else dp(4f)
        val x = titleAnchor.translationX + (titleAnchor.drawable?.currentWidth?.toFloat() ?: 0f) * titleScale + extraStatusOffset
        val y = titleBaseY + (titleAnchor.measuredHeight - indicator.measuredHeight) / 2f
        indicator.translationX = x
        indicator.translationY = y
        indicator.alpha = progress
    }

    private fun getOrCreateStoriesIndicator(cell: DialogStoriesCell): ImageView {
        storiesIndicators[cell]?.let { return it }
        val indicator = ImageView(cell.context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setImageResource(R.drawable.balgram_ghost)
            visibility = if (GhostModeConfig.isActive() && GhostModeConfig.showGhostIndicator) View.VISIBLE else View.GONE
            colorFilter = PorterDuffColorFilter(resolveAccentColor(null), PorterDuff.Mode.SRC_IN)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        cell.addView(indicator, LayoutHelper.createFrame(18, 18f))
        storiesIndicators[cell] = indicator
        return indicator
    }

    private fun createSizedGhostDrawable(context: Context, sizeDp: Int): Drawable {
        val base = ContextCompat.getDrawable(context, R.drawable.balgram_ghost)!!.mutate()
        val size = dp(sizeDp.toFloat())
        return object : android.graphics.drawable.DrawableWrapper(base) {
            override fun getIntrinsicWidth(): Int = size
            override fun getIntrinsicHeight(): Int = size
        }.apply {
            setBounds(0, 0, size, size)
        }
    }

    internal fun resolveAccentColor(resourcesProvider: Theme.ResourcesProvider?): Int {
        val blueButton = Theme.getColor(Theme.key_windowBackgroundWhiteBlueButton, resourcesProvider)
        if (blueButton != 0) return blueButton
        return Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
    }

    private fun contrastTextColor(bgColor: Int): Int {
        return if (ColorUtils.calculateLuminance(bgColor) > 0.55) 0xFF0E1412.toInt() else Color.WHITE
    }

    private class GhostSearchPillView(
        context: Context,
        private val searchField: FragmentSearchField,
        private val resourcesProvider: Theme.ResourcesProvider?,
    ) : LinearLayout(context), GhostModeConfig.Listener {

        private val bgDrawable = GradientDrawable().apply {
            cornerRadius = dp(100f).toFloat()
        }
        private val iconView: ImageView
        private val labelView: TextView
        private var actionBar: ActionBar? = null
        private var dialogStoriesCell: DialogStoriesCell? = null
        private var onPillLongClick: Runnable? = null
        private var searchExpanded = false
        private var activeProgress = if (GhostModeConfig.isActive()) 1f else 0f
        private var colorAnimator: ValueAnimator? = null

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bgDrawable
            isClickable = true
            isFocusable = true
            setPadding(dp(10f), 0, dp(11f), 0)

            iconView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setImageResource(R.drawable.balgram_ghost)
            }
            labelView = TextView(context).apply {
                typeface = AndroidUtilities.bold()
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                text = BalgramStrings.get(R.string.BalgramGhostMode)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }

            if (LocaleController.isRTL) {
                addView(labelView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 5, 0))
                addView(iconView, LayoutHelper.createLinear(16, 16, Gravity.CENTER_VERTICAL))
            } else {
                addView(iconView, LayoutHelper.createLinear(16, 16, Gravity.CENTER_VERTICAL))
                addView(labelView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 5, 0, 0, 0))
            }

            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                GhostModeConfig.setAllGhostOptions(!GhostModeConfig.isActive())
            }
            setOnLongClickListener {
                val action = onPillLongClick ?: return@setOnLongClickListener false
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                action.run()
                true
            }

            applyColors(activeProgress)
            updateVisibility()
        }

        fun bindHeader(actionBar: ActionBar?, dialogStoriesCell: DialogStoriesCell?) {
            this.actionBar = actionBar
            this.dialogStoriesCell = dialogStoriesCell
        }

        fun setOnPillLongClick(action: Runnable?) {
            onPillLongClick = action
        }

        fun setSearchExpanded(expanded: Boolean) {
            if (searchExpanded == expanded) return
            searchExpanded = expanded
            updateVisibility()
        }

        fun updateVisibility() {
            val hasQuery = !TextUtils.isEmpty(searchField.editText.text)
            val shouldShow = GhostModeConfig.showGhostShortcuts && !searchExpanded && !hasQuery
            val newVis = if (shouldShow) View.VISIBLE else View.GONE
            if (visibility != newVis) {
                visibility = newVis
                searchField.requestLayout()
            }
        }

        fun updateColors() {
            labelView.text = BalgramStrings.get(R.string.BalgramGhostMode)
            applyColors(if (GhostModeConfig.isActive()) 1f else 0f)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            GhostModeConfig.addListener(this)
            activeProgress = if (GhostModeConfig.isActive()) 1f else 0f
            applyColors(activeProgress)
            updateVisibility()
            updateHeaderIndicator(actionBar, dialogStoriesCell, resourcesProvider)
        }

        override fun onDetachedFromWindow() {
            colorAnimator?.cancel()
            colorAnimator = null
            GhostModeConfig.removeListener(this)
            super.onDetachedFromWindow()
        }

        override fun onGhostModeChanged() {
            val target = if (GhostModeConfig.isActive()) 1f else 0f
            if (target != activeProgress) {
                colorAnimator?.cancel()
                val start = activeProgress
                colorAnimator = ValueAnimator.ofFloat(start, target).apply {
                    duration = 200L
                    interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
                    addUpdateListener {
                        activeProgress = it.animatedValue as Float
                        applyColors(activeProgress)
                    }
                    start()
                }
            } else {
                applyColors(activeProgress)
            }
            updateVisibility()
            updateHeaderIndicator(actionBar, dialogStoriesCell, resourcesProvider)
        }

        private fun applyColors(progress: Float) {
            val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
            val textBase = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider)
            val accent = resolveAccentColor(resourcesProvider)

            val offBg = Theme.multAlpha(textBase, if (isDark) 0.14f else 0.08f)
            val offStroke = Theme.multAlpha(textBase, if (isDark) 0.14f else 0.10f)
            val offFg = Theme.multAlpha(textBase, if (isDark) 0.88f else 0.80f)

            val onFg = contrastTextColor(accent)
            val bg = ColorUtils.blendARGB(offBg, accent, progress)
            val stroke = ColorUtils.blendARGB(offStroke, accent, progress)
            val fg = ColorUtils.blendARGB(offFg, onFg, progress)

            bgDrawable.setColor(bg)
            bgDrawable.setStroke(dp(0.75f), stroke)
            iconView.colorFilter = PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN)
            labelView.setTextColor(fg)
            invalidate()
        }
    }
}
