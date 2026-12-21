package com.balgram.preferences

import android.content.Context
import android.content.pm.PackageInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.recyclerview.widget.RecyclerView
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.components.CustomPreferenceCell
import com.exteragram.messenger.utils.ui.MonetUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildVars
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView

internal class BalgramHeaderCell(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
    onPillClick: (() -> Unit)? = null,
) : LinearLayout(context), CustomPreferenceCell, Theme.Colorable {

    private val logoContainer: FrameLayout
    private val logoBackground = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private val logoIcon: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val versionPill: TextView
    private val pillBackground = GradientDrawable()
    private val pressDownInterpolator = DecelerateInterpolator(1.6f)
    private val pressUpInterpolator = OvershootInterpolator(1.4f)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24f), dp(12f), dp(24f), dp(16f))

        logoContainer = FrameLayout(context).apply {
            background = logoBackground
        }
        logoIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        logoContainer.addView(logoIcon, LayoutHelper.createFrame(50, 50, Gravity.CENTER))
        addView(logoContainer, LayoutHelper.createLinear(74, 74, Gravity.CENTER_HORIZONTAL))

        titleView = TextView(context).apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22f)
            text = BalgramStrings.get(R.string.BalgramAppName)
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 12, 0, 0))

        subtitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            text = BalgramStrings.get(R.string.BalgramTagline)
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 0))

        versionPill = object : TextView(context) {
            override fun dispatchSetPressed(pressed: Boolean) {
                super.dispatchSetPressed(pressed)
                if (!isClickable) return
                animate().cancel()
                val target = if (pressed) 0.94f else 1f
                animate()
                    .scaleX(target)
                    .scaleY(target)
                    .setDuration(if (pressed) 90L else 190L)
                    .setInterpolator(if (pressed) pressDownInterpolator else pressUpInterpolator)
                    .start()
            }
        }.apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setPadding(dp(15f), dp(6f), dp(15f), dp(6f))
            text = formatBuildVersion()
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            background = pillBackground
            if (onPillClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onPillClick() }
            }
        }
        addView(versionPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 12, 0, 0))

        updateColors()
    }

    fun applyScrollCollapse(progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        val fadeAlpha = (1f - p * 1.25f).coerceIn(0f, 1f)
        val scale = AndroidUtilities.lerp(1f, 0.94f, p)
        val shiftY = -dp(6f) * p

        logoContainer.alpha = fadeAlpha
        logoContainer.scaleX = scale
        logoContainer.scaleY = scale
        logoContainer.translationY = shiftY

        titleView.alpha = fadeAlpha
        titleView.translationY = shiftY * 0.7f

        subtitleView.alpha = (1f - p * 1.5f).coerceIn(0f, 1f)
        subtitleView.translationY = shiftY * 0.5f

        versionPill.alpha = (1f - p * 1.7f).coerceIn(0f, 1f)
    }

    override fun updateColors() {
        val theme = Theme.getActiveTheme()
        var bgColor = ContextCompat.getColor(context, R.color.ic_background)
        var fgDrawable = ContextCompat.getDrawable(context, R.drawable.ic_foreground)?.mutate()
        if (theme.isMonet() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            bgColor = MonetUtils.getColor(if (theme.isDark()) "a2_800" else "a1_100")
            fgDrawable = ContextCompat.getDrawable(context, R.drawable.ic_foreground_solid)?.mutate()?.apply {
                colorFilter = PorterDuffColorFilter(
                    MonetUtils.getColor(if (theme.isDark()) "a1_200" else "a1_700"),
                    PorterDuff.Mode.MULTIPLY
                )
            }
        }
        logoBackground.setColor(bgColor)
        logoIcon.setImageDrawable(fgDrawable)

        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider))
        subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider))

        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
        pillBackground.cornerRadius = dp(100f).toFloat()
        pillBackground.setColor(Theme.multAlpha(accent, if (isDark) 0.18f else 0.12f))
        pillBackground.setStroke(dp(0.5f), Theme.multAlpha(accent, if (isDark) 0.28f else 0.18f))
        versionPill.setTextColor(accent)
    }

    override fun addColorKeys(colors: HashSet<Int>) {
        colors.add(Theme.key_windowBackgroundWhiteBlackText)
        colors.add(Theme.key_windowBackgroundWhiteGrayText2)
        colors.add(Theme.key_featuredStickers_addButton)
    }

    override fun isSameCell(other: Any?): Boolean = other is BalgramHeaderCell

    companion object {
        const val BALGRAM_VERSION_NAME = "1.0.2"

        fun formatBuildVersion(): String {
            val info: PackageInfo? = try {
                ApplicationLoader.applicationContext.packageManager
                    .getPackageInfo(ApplicationLoader.applicationContext.packageName, 0)
            } catch (_: Throwable) {
                null
            }
            val version = if (info != null) {
                "$BALGRAM_VERSION_NAME (${PackageInfoCompat.getLongVersionCode(info)})"
            } else {
                BALGRAM_VERSION_NAME
            }
            return if (BuildVars.IS_LITE_VERSION) "$version · Lite" else version
        }
    }
}

internal class BalgramActionBarBackdrop(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
) : View(context), Theme.Colorable {

    private val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fadeHeight = dp(10f)
    private var lastBgColor = 0
    private var lastShaderHeight = -1

    init {
        isClickable = false
        isFocusable = false
        updateColors()
    }

    private fun updateFadeShader(totalHeight: Int) {
        val barBottom = (totalHeight - fadeHeight).coerceAtLeast(0).toFloat()
        val endY = totalHeight.toFloat().coerceAtLeast(barBottom + 1f)
        val transparentColor = Color.argb(0, Color.red(lastBgColor), Color.green(lastBgColor), Color.blue(lastBgColor))
        fadePaint.shader = LinearGradient(
            0f, barBottom, 0f, endY,
            lastBgColor, transparentColor,
            Shader.TileMode.CLAMP,
        )
        lastShaderHeight = totalHeight
    }

    override fun updateColors() {
        lastBgColor = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider)
        solidPaint.color = lastBgColor
        dividerPaint.color = Theme.multAlpha(Theme.getColor(Theme.key_divider, resourcesProvider), 0.7f)
        dividerPaint.strokeWidth = 1f.coerceAtLeast(dp(0.5f).toFloat())
        if (height > 0) {
            updateFadeShader(height)
        }
        invalidate()
    }

    override fun addColorKeys(colors: HashSet<Int>) {
        colors.add(Theme.key_windowBackgroundGray)
        colors.add(Theme.key_divider)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0 && h != lastShaderHeight) {
            updateFadeShader(h)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val barBottom = (height - fadeHeight).coerceAtLeast(0).toFloat()
        if (barBottom > 0f) {
            canvas.drawRect(0f, 0f, width.toFloat(), barBottom, solidPaint)
        }
        if (lastShaderHeight != height) {
            updateFadeShader(height)
        }
        canvas.drawRect(0f, barBottom, width.toFloat(), height.toFloat(), fadePaint)
        if (barBottom > 0f) {
            canvas.drawLine(0f, barBottom, width.toFloat(), barBottom, dividerPaint)
        }
    }

    companion object {
        const val FADE_EDGE_DP = 10f

        fun attach(
            contentView: FrameLayout,
            actionBar: ActionBar,
            listView: RecyclerListView,
            headerCell: BalgramHeaderCell,
            resourcesProvider: Theme.ResourcesProvider?,
        ): Controller {
            val backdrop = BalgramActionBarBackdrop(contentView.context, resourcesProvider)
            val insertIndex = contentView.indexOfChild(actionBar).coerceAtLeast(0)
            contentView.addView(
                backdrop,
                insertIndex,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP),
            )

            val controller = Controller(actionBar, listView, headerCell, backdrop)
            val syncBackdropHeight = {
                val targetHeight = actionBar.measuredHeight + dp(FADE_EDGE_DP)
                val lp = backdrop.layoutParams
                if (lp != null && lp.height != targetHeight && targetHeight > dp(FADE_EDGE_DP)) {
                    lp.height = targetHeight
                    backdrop.layoutParams = lp
                }
                controller.update()
            }
            actionBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncBackdropHeight() }
            listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    controller.update()
                }
            })
            syncBackdropHeight()
            contentView.post { controller.update() }
            return controller
        }
    }

    class Controller(
        private val actionBar: ActionBar,
        private val listView: RecyclerListView,
        private val headerCell: BalgramHeaderCell,
        private val backdrop: BalgramActionBarBackdrop,
    ) {
        private val titleEasing = CubicBezierInterpolator.EASE_OUT_QUINT
        private var lastBackdropAlpha = -1f
        private var lastTitleAlpha = -1f

        fun update() {
            val barHeight = actionBar.height.takeIf { it > 0 }
                ?: (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())

            val headerHolder = listView.findViewHolderForAdapterPosition(0)
            val headerView = headerHolder?.itemView
            val scrollProgress: Float
            val titleProgress: Float

            if (headerView != null) {
                val scrolled = (listView.paddingTop - headerView.top).coerceAtLeast(0).toFloat()
                scrollProgress = (scrolled / dp(28f)).coerceIn(0f, 1f)
                val collapseStart = dp(28f).toFloat()
                val collapseSpan = (headerView.height - dp(40f)).coerceAtLeast(dp(56f)).toFloat()
                val rawTitle = ((scrolled - collapseStart) / collapseSpan).coerceIn(0f, 1f)
                titleProgress = titleEasing.getInterpolation(rawTitle)
                headerCell.applyScrollCollapse((scrolled / (collapseStart + collapseSpan)).coerceIn(0f, 1f))
            } else {
                val hasItems = (listView.adapter?.itemCount ?: 0) > 0 && listView.childCount > 0
                scrollProgress = if (hasItems) 1f else 0f
                titleProgress = if (hasItems) 1f else 0f
                if (barHeight > 0 && !hasItems) {
                    headerCell.applyScrollCollapse(0f)
                }
            }

            if (kotlin.math.abs(lastBackdropAlpha - scrollProgress) > 0.002f) {
                lastBackdropAlpha = scrollProgress
                backdrop.alpha = scrollProgress
            }
            if (kotlin.math.abs(lastTitleAlpha - titleProgress) > 0.002f) {
                lastTitleAlpha = titleProgress
                setActionBarTitleAlpha(titleProgress)
            }
        }

        fun updateColors() {
            lastBackdropAlpha = -1f
            lastTitleAlpha = -1f
            backdrop.updateColors()
            update()
        }

        private fun setActionBarTitleAlpha(alpha: Float) {
            val container = actionBar.titlesContainer
            if (container != null) {
                container.alpha = alpha
                container.visibility = if (alpha > 0.005f) View.VISIBLE else View.INVISIBLE
            } else {
                actionBar.titleTextView?.let { tv ->
                    tv.alpha = alpha
                    tv.visibility = if (alpha > 0.005f) View.VISIBLE else View.INVISIBLE
                }
            }
        }
    }
}

class BalgramMenuCardCell(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
) : LinearLayout(context), Theme.Colorable {

    private val squircleBg = GradientDrawable().apply {
        cornerRadius = dp(12.5f).toFloat()
    }
    private val iconBox: FrameLayout
    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val chevronView: ChevronView
    private var currentAccent: Int = 0
    private var lastAppliedAccent: Int = Int.MIN_VALUE
    private var lastAppliedDark: Boolean? = null
    private var lastTitleColor: Int = 0
    private var lastSubtitleColor: Int = 0
    private var needDivider = false
    private val pressDownInterpolator = DecelerateInterpolator(1.6f)
    private val pressUpInterpolator = OvershootInterpolator(1.25f)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(64f)
        setPadding(dp(16f), dp(11f), dp(16f), dp(11f))
        setWillNotDraw(false)

        iconBox = FrameLayout(context).apply {
            background = squircleBg
        }
        iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconBox.addView(iconView, LayoutHelper.createFrame(22, 22, Gravity.CENTER))

        titleView = TextView(context).apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        val textCol = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 2f, 0f, 0f))
        }

        chevronView = ChevronView(context)

        if (LocaleController.isRTL) {
            addView(chevronView, LayoutHelper.createLinear(14, 14, Gravity.CENTER_VERTICAL, 0, 0, 8, 0))
            addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 14, 0, 14, 0))
            addView(iconBox, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL))
        } else {
            addView(iconBox, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL))
            addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 14, 0, 14, 0))
            addView(chevronView, LayoutHelper.createLinear(14, 14, Gravity.CENTER_VERTICAL))
        }

        updateColors()
    }

    override fun dispatchSetPressed(pressed: Boolean) {
        super.dispatchSetPressed(pressed)
        animate().cancel()
        val targetScale = if (pressed) 0.985f else 1f
        animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(if (pressed) 85L else 190L)
            .setInterpolator(if (pressed) pressDownInterpolator else pressUpInterpolator)
            .start()
    }

    override fun onDetachedFromWindow() {
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        super.onDetachedFromWindow()
    }

    fun bind(
        @DrawableRes iconRes: Int,
        accentColor: Int,
        title: CharSequence?,
        subtitle: CharSequence?,
        divider: Boolean,
    ) {
        currentAccent = accentColor
        iconView.setImageResource(iconRes)
        titleView.text = title ?: ""
        val hasSub = !subtitle.isNullOrEmpty()
        subtitleView.visibility = if (hasSub) VISIBLE else GONE
        subtitleView.text = subtitle ?: ""
        needDivider = divider
        scaleX = 1f
        scaleY = 1f
        updateColorsIfNeeded()
        invalidate()
    }

    private fun updateColorsIfNeeded() {
        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val accent = if (currentAccent != 0) currentAccent else Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
        val titleColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider)
        val subtitleColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider)
        if (accent == lastAppliedAccent && isDark == lastAppliedDark && titleColor == lastTitleColor && subtitleColor == lastSubtitleColor) {
            return
        }
        lastAppliedAccent = accent
        lastAppliedDark = isDark
        lastTitleColor = titleColor
        lastSubtitleColor = subtitleColor

        titleView.setTextColor(titleColor)
        subtitleView.setTextColor(subtitleColor)
        chevronView.setColor(subtitleColor)

        squircleBg.setColor(Theme.multAlpha(accent, if (isDark) 0.18f else 0.12f))
        squircleBg.setStroke(dp(0.5f), Theme.multAlpha(accent, if (isDark) 0.26f else 0.18f))
        iconView.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
    }

    override fun updateColors() {
        lastAppliedAccent = Int.MIN_VALUE
        lastAppliedDark = null
        updateColorsIfNeeded()
    }

    override fun addColorKeys(colors: HashSet<Int>) {
        colors.add(Theme.key_windowBackgroundWhiteBlackText)
        colors.add(Theme.key_windowBackgroundWhiteGrayText2)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (needDivider) {
            val left = if (LocaleController.isRTL) 0f else dp(70f).toFloat()
            val right = if (LocaleController.isRTL) width - dp(70f).toFloat() else width.toFloat()
            val y = height - 1f
            canvas.drawLine(left, y, right, y, Theme.dividerPaint)
        }
    }

    private class ChevronView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1.7f).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()
        private val bounds = RectF()

        fun setColor(color: Int) {
            paint.color = color
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val dx = dp(3f).toFloat()
            val dy = dp(4.5f).toFloat()
            path.reset()
            if (LocaleController.isRTL) {
                path.moveTo(cx + dx * 0.5f, cy - dy)
                path.lineTo(cx - dx * 0.8f, cy)
                path.lineTo(cx + dx * 0.5f, cy + dy)
            } else {
                path.moveTo(cx - dx * 0.5f, cy - dy)
                path.lineTo(cx + dx * 0.8f, cy)
                path.lineTo(cx - dx * 0.5f, cy + dy)
            }
            bounds.set(0f, 0f, w, h)
            canvas.drawPath(path, paint)
        }
    }

    class Factory : UItem.UItemFactory<BalgramMenuCardCell>() {
        override fun createView(
            context: Context,
            listView: RecyclerListView,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): BalgramMenuCardCell = BalgramMenuCardCell(context, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter,
            listView: UniversalRecyclerView,
        ) {
            (view as BalgramMenuCardCell).bind(
                iconRes = item.iconResId,
                accentColor = item.intValue,
                title = item.text,
                subtitle = item.subtext,
                divider = divider,
            )
        }

        override fun isClickable(): Boolean = true

        companion object {
            init {
                setup(Factory())
            }

            fun of(
                id: Int,
                @DrawableRes iconRes: Int,
                accentColor: Int,
                title: CharSequence,
                subtitle: CharSequence,
            ): UItem = UItem.ofFactory(Factory::class.java).apply {
                this.id = id
                this.iconResId = iconRes
                this.intValue = accentColor
                this.text = title
                this.subtext = subtitle
            }
        }
    }
}
