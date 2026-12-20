package com.balgram.preferences

import android.content.Context
import android.content.pm.PackageInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import com.balgram.utils.BalgramStrings
import com.exteragram.messenger.preferences.components.CustomPreferenceCell
import com.exteragram.messenger.utils.ui.MonetUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildVars
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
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

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24f), dp(14f), dp(24f), dp(18f))

        logoContainer = FrameLayout(context).apply {
            background = logoBackground
        }
        logoIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        logoContainer.addView(logoIcon, LayoutHelper.createFrame(52, 52, Gravity.CENTER))
        addView(logoContainer, LayoutHelper.createLinear(76, 76, Gravity.CENTER_HORIZONTAL))

        titleView = TextView(context).apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22f)
            text = BalgramStrings.get(R.string.BalgramAppName)
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
        }
        addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 12, 0, 0))

        subtitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            text = BalgramStrings.get(R.string.BalgramTagline)
            gravity = Gravity.CENTER
        }
        addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 0))

        versionPill = TextView(context).apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
            text = formatBuildVersion()
            gravity = Gravity.CENTER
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
        subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider))

        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
        pillBackground.cornerRadius = dp(100f).toFloat()
        pillBackground.setColor(Theme.multAlpha(accent, if (isDark) 0.18f else 0.12f))
        versionPill.setTextColor(accent)
    }

    override fun addColorKeys(colors: HashSet<Int>) {
        colors.add(Theme.key_windowBackgroundWhiteBlackText)
        colors.add(Theme.key_windowBackgroundWhiteGrayText)
        colors.add(Theme.key_featuredStickers_addButton)
    }

    override fun isSameCell(other: Any?): Boolean = other is BalgramHeaderCell

    companion object {
        fun formatBuildVersion(): String {
            val info: PackageInfo? = try {
                ApplicationLoader.applicationContext.packageManager
                    .getPackageInfo(ApplicationLoader.applicationContext.packageName, 0)
            } catch (_: Throwable) {
                null
            }
            return if (info != null) {
                "${BuildVars.BUILD_VERSION_STRING} (${PackageInfoCompat.getLongVersionCode(info)})"
            } else {
                BuildVars.BUILD_VERSION_STRING
            }
        }
    }
}

internal class BalgramMenuCardCell(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
) : LinearLayout(context), Theme.Colorable {

    private val squircleBg = GradientDrawable().apply {
        cornerRadius = dp(12f).toFloat()
    }
    private val iconBox: FrameLayout
    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val chevronView: ChevronView
    private var currentAccent: Int = 0
    private var needDivider = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        setWillNotDraw(false)

        iconBox = FrameLayout(context).apply {
            background = squircleBg
        }
        iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        iconBox.addView(iconView, LayoutHelper.createFrame(22, 22, Gravity.CENTER))

        titleView = TextView(context).apply {
            typeface = AndroidUtilities.bold()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setLineSpacing(dp(2f).toFloat(), 1f)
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
        updateColors()
        invalidate()
    }

    override fun updateColors() {
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider))
        subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider))
        chevronView.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider))

        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        val accent = if (currentAccent != 0) currentAccent else Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
        squircleBg.setColor(Theme.multAlpha(accent, if (isDark) 0.18f else 0.12f))
        squircleBg.setStroke(dp(0.75f), Theme.multAlpha(accent, if (isDark) 0.25f else 0.18f))
        iconView.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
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
