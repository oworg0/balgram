package com.balgram.ui.animations

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.balgram.ui.BalgramAnimationsConfig
import com.balgram.utils.BalgramStrings
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper

/**
 * Full-screen interactive animation curve editor in balGram's Emerald theme.
 * Supports presets, polyline vs smooth spline mode, live transition preview, and direct drag editing.
 */
class BalgramCurveEditorActivity : BaseFragment(), BalgramCurveEditorView.Listener {

    private lateinit var editorView: BalgramCurveEditorView
    private lateinit var coordsView: TextView
    private lateinit var addBtn: TextView
    private lateinit var removeBtn: TextView
    private lateinit var resetBtn: TextView
    private lateinit var playBtn: TextView
    private lateinit var previewStage: FrameLayout
    private lateinit var previewBackCard: View
    private lateinit var previewFrontCard: View
    private lateinit var previewDot: View
    private lateinit var modePolylineBtn: TextView
    private lateinit var modeSmoothBtn: TextView

    private val presetChips = LinkedHashMap<BalgramCurvePreset, TextView>()
    private var previewAnimator: ValueAnimator? = null
    private var previewOpening = true

    override fun createView(context: Context): View {
        actionBar.apply {
            setBackButtonImage(R.drawable.ic_ab_back)
            setAllowOverlayTitle(true)
            setTitle(BalgramStrings.get(R.string.BalgramCurveEditorTitle))
            setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
                override fun onItemClick(id: Int) {
                    if (id == -1) finishFragment()
                }
            })
        }

        val root = FrameLayout(context).apply {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider))
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(24f))
        }

        // 1. Horizontal preset chips
        val chipsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val chipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2f), 0, dp(6f))
        }
        for (preset in BalgramCurvePreset.entries) {
            val chip = TextView(context).apply {
                text = preset.label()
                typeface = AndroidUtilities.bold()
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
                gravity = Gravity.CENTER
                setOnClickListener { onPresetSelected(preset) }
            }
            presetChips[preset] = chip
            chipsRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 8f, 0f))
        }
        chipsScroll.addView(chipsRow)
        content.addView(chipsScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 8f))

        // 2. Mode toggle (Polyline vs Smooth spline)
        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        modePolylineBtn = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramCurveModePolyline)
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(9f), dp(10f), dp(9f))
            setOnClickListener {
                BalgramAnimationsConfig.curveMode = BalgramCurveMode.POLYLINE
                editorView.setSmoothMode(false)
                updateUiStyles()
            }
        }
        modeSmoothBtn = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramCurveModeSmooth)
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(9f), dp(10f), dp(9f))
            setOnClickListener {
                BalgramAnimationsConfig.curveMode = BalgramCurveMode.SMOOTH
                editorView.setSmoothMode(true)
                updateUiStyles()
            }
        }
        modeRow.addView(modePolylineBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 6, 0))
        modeRow.addView(modeSmoothBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 6, 0, 0, 0))
        content.addView(modeRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 12f))

        // 3. Live Preview Card
        val previewCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = createCardDrawable()
        }
        val previewHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val previewTitle = TextView(context).apply {
            text = buildPreviewTitle()
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider))
        }
        playBtn = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramCurvePreviewPlay)
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            setOnClickListener { playPreview() }
        }
        previewHeader.addView(previewTitle, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f))
        previewHeader.addView(playBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT))
        previewCard.addView(previewHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val accent = getEmeraldAccent()
        previewStage = FrameLayout(context).apply {
            clipChildren = true
            clipToPadding = true
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider))
            }
        }
        previewBackCard = View(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourceProvider), 0.22f))
            }
        }
        previewFrontCard = View(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(Theme.multAlpha(accent, 0.26f))
                setStroke(dp(1.2f), accent)
            }
        }
        previewDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accent)
            }
        }
        previewStage.addView(previewBackCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat(), Gravity.CENTER, 10f, 10f, 10f, 10f))
        previewStage.addView(previewFrontCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat(), Gravity.CENTER, 10f, 10f, 10f, 10f))
        previewStage.addView(previewDot, LayoutHelper.createFrame(14, 14f, Gravity.START or Gravity.BOTTOM, 16f, 0f, 0f, 8f))
        previewCard.addView(previewStage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 78))
        content.addView(previewCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 12f))

        // 4. Interactive Canvas Graph
        editorView = BalgramCurveEditorView(context, resourceProvider).apply {
            listener = this@BalgramCurveEditorActivity
            setState(
                BalgramAnimationsConfig.getCurvePoints(),
                BalgramAnimationsConfig.curveMode == BalgramCurveMode.SMOOTH,
                notify = false,
            )
        }
        content.addView(editorView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 280, 0f, 0f, 0f, 8f))

        // 5. Coordinates + Point controls
        coordsView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourceProvider))
            gravity = Gravity.CENTER
            text = BalgramCurveEditorView.formatPointCoords(editorView.getActivePoint())
        }
        content.addView(coordsView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        addBtn = createActionPill(context, BalgramStrings.get(R.string.BalgramCurveAddPoint)) {
            editorView.addPoint()
            updatePointButtons()
        }
        removeBtn = createActionPill(context, BalgramStrings.get(R.string.BalgramCurveRemovePoint)) {
            editorView.removeActivePoint()
            updatePointButtons()
        }
        resetBtn = createActionPill(context, BalgramStrings.get(R.string.BalgramCurveReset)) {
            BalgramAnimationsConfig.resetCurve()
            editorView.setState(
                BalgramAnimationsConfig.getCurvePoints(),
                BalgramAnimationsConfig.curveMode == BalgramCurveMode.SMOOTH,
                notify = false,
            )
            updateUiStyles()
            playPreview()
        }
        actionsRow.addView(addBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 4, 0))
        actionsRow.addView(removeBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 4, 0, 4, 0))
        actionsRow.addView(resetBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 4, 0, 0, 0))
        content.addView(actionsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val hintView = TextView(context).apply {
            text = BalgramStrings.get(R.string.BalgramCurveEditorHint)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourceProvider))
            gravity = Gravity.CENTER
        }
        content.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        scroll.addView(content)
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        fragmentView = root

        updateUiStyles()
        root.post { playPreview() }
        return root
    }

    override fun onFragmentDestroy() {
        previewAnimator?.cancel()
        previewAnimator = null
        super.onFragmentDestroy()
    }

    override fun onCurveChanged(points: List<BalgramCurvePoint>, activeIndex: Int, fromUser: Boolean) {
        if (fromUser) {
            BalgramAnimationsConfig.setCustomCurvePoints(points)
            updatePresetChipStyles()
        }
        coordsView.text = BalgramCurveEditorView.formatPointCoords(points.getOrNull(activeIndex))
        updatePointButtons()
    }

    override fun onCurveReleased() {
        playPreview()
    }

    private fun onPresetSelected(preset: BalgramCurvePreset) {
        if (preset == BalgramCurvePreset.CUSTOM) {
            BalgramAnimationsConfig.curvePreset = BalgramCurvePreset.CUSTOM
        } else {
            BalgramAnimationsConfig.applyCurvePreset(preset)
            editorView.setState(
                BalgramAnimationsConfig.getCurvePoints(),
                BalgramAnimationsConfig.curveMode == BalgramCurveMode.SMOOTH,
                notify = false,
            )
        }
        updateUiStyles()
        playPreview()
    }

    private fun playPreview() {
        previewAnimator?.cancel()
        val width = previewStage.width.toFloat().coerceAtLeast(dp(180f).toFloat())
        val height = previewStage.height.toFloat().coerceAtLeast(dp(64f).toFloat())
        val dotTravel = (width - dp(46f)).coerceAtLeast(dp(40f).toFloat())
        val style = BalgramAnimationsConfig.transitionStyle
            .takeIf { it != BalgramTransitionStyle.NONE }
            ?: BalgramTransitionStyle.DEFAULT
        val duration = BalgramTransitionHelper.getTransitionDurationMs().toLong().coerceIn(180L, 900L) * 2L
        val interpolator = BalgramAnimationsConfig.getCurveInterpolator()
        val opening = previewOpening
        previewOpening = !previewOpening

        previewAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            this.interpolator = interpolator
            addUpdateListener { anim ->
                val raw = anim.animatedValue as Float
                BalgramTransitionHelper.applyStyleProgress(
                    style = style,
                    front = previewFrontCard,
                    back = previewBackCard,
                    open = opening,
                    interpolated = raw,
                    width = width * 0.65f,
                    height = height,
                )
                previewDot.translationX = (if (opening) raw else 1f - raw) * dotTravel
            }
            start()
        }
    }

    private fun updateUiStyles() {
        updatePresetChipStyles()
        val isSmooth = BalgramAnimationsConfig.curveMode == BalgramCurveMode.SMOOTH
        styleSegmentPill(modePolylineBtn, !isSmooth)
        styleSegmentPill(modeSmoothBtn, isSmooth)
        val accent = getEmeraldAccent()
        playBtn.setTextColor(accent)
        playBtn.background = GradientDrawable().apply {
            cornerRadius = dp(100f).toFloat()
            setColor(Theme.multAlpha(accent, 0.14f))
            setStroke(dp(0.8f), Theme.multAlpha(accent, 0.35f))
        }
        coordsView.text = BalgramCurveEditorView.formatPointCoords(editorView.getActivePoint())
        updatePointButtons()
    }

    private fun updatePresetChipStyles() {
        val active = BalgramAnimationsConfig.curvePreset
        val accent = getEmeraldAccent()
        val isDark = Theme.isCurrentThemeDark()
        val inactiveBg = Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider)
        val inactiveText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider)
        val divider = Theme.getColor(Theme.key_divider, resourceProvider)
        for ((preset, chip) in presetChips) {
            val selected = preset == active
            chip.background = GradientDrawable().apply {
                cornerRadius = dp(100f).toFloat()
                if (selected) {
                    setColor(accent)
                } else {
                    setColor(inactiveBg)
                    setStroke(dp(0.8f), Theme.multAlpha(divider, if (isDark) 0.9f else 0.7f))
                }
            }
            chip.setTextColor(if (selected) 0xFFFFFFFF.toInt() else inactiveText)
        }
    }

    private fun styleSegmentPill(view: TextView, selected: Boolean) {
        val accent = getEmeraldAccent()
        val isDark = Theme.isCurrentThemeDark()
        view.background = GradientDrawable().apply {
            cornerRadius = dp(12f).toFloat()
            if (selected) {
                setColor(Theme.multAlpha(accent, if (isDark) 0.24f else 0.15f))
                setStroke(dp(1.2f), accent)
            } else {
                setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider))
                setStroke(dp(0.8f), Theme.multAlpha(Theme.getColor(Theme.key_divider, resourceProvider), 0.7f))
            }
        }
        view.setTextColor(
            if (selected) accent else Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider)
        )
    }

    private fun updatePointButtons() {
        val canAdd = editorView.canAddPoint()
        val canRemove = editorView.canRemovePoint()
        addBtn.isEnabled = canAdd
        addBtn.alpha = if (canAdd) 1f else 0.4f
        removeBtn.isEnabled = canRemove
        removeBtn.alpha = if (canRemove) 1f else 0.4f
    }

    private fun createActionPill(context: Context, label: String, onClick: () -> Unit): TextView {
        val accent = getEmeraldAccent()
        return TextView(context).apply {
            text = label
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(9f), dp(8f), dp(9f))
            setTextColor(accent)
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider))
                setStroke(dp(0.8f), Theme.multAlpha(accent, 0.35f))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createCardDrawable(): GradientDrawable {
        val isDark = Theme.isCurrentThemeDark()
        return GradientDrawable().apply {
            cornerRadius = dp(18f).toFloat()
            setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider))
            setStroke(dp(1f), Theme.multAlpha(Theme.getColor(Theme.key_divider, resourceProvider), if (isDark) 0.9f else 0.7f))
        }
    }

    private fun buildPreviewTitle(): String {
        val styleLabel = BalgramAnimationsConfig.transitionStyle.label()
        val speedLabel = BalgramAnimationsConfig.speedLabel()
        return "${BalgramStrings.get(R.string.BalgramCurvePreviewTitle)} · $styleLabel · $speedLabel"
    }

    private fun getEmeraldAccent(): Int =
        Theme.getColor(Theme.key_featuredStickers_addButton, resourceProvider)
            .takeIf { it != 0 } ?: 0xFF10B981.toInt()
}
