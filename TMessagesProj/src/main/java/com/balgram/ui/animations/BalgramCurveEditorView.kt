package com.balgram.ui.animations

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.ui.ActionBar.Theme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Interactive Canvas editor for animation timing curves (polyline or smooth Catmull-Rom spline).
 * Anchors (0, 0) and (1, 1) are fixed; 1..5 interior points can be dragged, added, or removed.
 * Reuses all drawing objects to avoid allocations during drag / redraw.
 */
class BalgramCurveEditorView(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider? = null,
) : View(context) {

    interface Listener {
        fun onCurveChanged(points: List<BalgramCurvePoint>, activeIndex: Int, fromUser: Boolean)
        fun onCurveReleased()
    }

    var listener: Listener? = null

    private val points = ArrayList<BalgramCurvePoint>(5)
    private var smooth = true
    private var activeIndex = 0
    private var draggingIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var longPressTriggered = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val handler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (draggingIndex in points.indices && points.size > 1) {
            longPressTriggered = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            points.removeAt(draggingIndex)
            activeIndex = (draggingIndex - 1).coerceIn(0, points.lastIndex)
            draggingIndex = -1
            rebuildCurveCache()
            invalidate()
            listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
            listener?.onCurveReleased()
        }
    }

    private var cachedInterpolator = BalgramCurveInterpolator(emptyList(), true)
    private val plotRect = RectF()
    private val cardRect = RectF()
    private val curvePath = Path()
    private val fillPath = Path()
    private val refLinePath = Path()

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f).toFloat()
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f.coerceAtLeast(dp(0.6f).toFloat())
    }
    private val boundLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(dp(4f).toFloat(), dp(4f).toFloat()), 0f)
    }
    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f).toFloat()
    }
    private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.8f).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val nodeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f).toFloat()
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(10.5f).toFloat()
    }

    private var accentColor = 0xFF10B981.toInt()
    private var lastFillBottom = -1f
    private var lastFillTop = -1f
    private var lastFillAccent = 0

    init {
        isClickable = true
        points.add(BalgramCurvePoint(0.25f, 0.10f))
        points.add(BalgramCurvePoint(0.55f, 0.85f))
        updateColors()
        rebuildCurveCache()
    }

    fun updateColors() {
        val isDark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
        accentColor = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)
            .takeIf { it != 0 } ?: 0xFF10B981.toInt()
        val cardBg = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider)
        val divider = Theme.getColor(Theme.key_divider, resourcesProvider)
        val grayText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider)

        cardPaint.color = cardBg
        cardBorderPaint.color = Theme.multAlpha(divider, if (isDark) 0.9f else 0.7f)
        gridPaint.color = Theme.multAlpha(divider, if (isDark) 0.55f else 0.45f)
        baselinePaint.color = Theme.multAlpha(grayText, 0.45f)
        boundLinePaint.color = Theme.multAlpha(grayText, 0.35f)
        curvePaint.color = accentColor
        nodeFillPaint.color = cardBg
        nodeStrokePaint.color = accentColor
        haloPaint.color = Theme.multAlpha(accentColor, if (isDark) 0.30f else 0.22f)
        labelPaint.color = grayText
        lastFillAccent = 0 // force shader refresh
        invalidate()
    }

    fun setState(newPoints: List<BalgramCurvePoint>, isSmooth: Boolean, notify: Boolean = false) {
        points.clear()
        val cleaned = newPoints
            .take(5)
            .map {
                BalgramCurvePoint(
                    it.x.coerceIn(BalgramCurveInterpolator.MIN_X, BalgramCurveInterpolator.MAX_X),
                    it.y.coerceIn(BalgramCurveInterpolator.MIN_Y, BalgramCurveInterpolator.MAX_Y),
                )
            }
            .sortedBy { it.x }
        if (cleaned.isEmpty()) {
            points.add(BalgramCurvePoint(0.50f, 0.50f))
        } else {
            points.addAll(cleaned)
        }
        smooth = isSmooth
        activeIndex = activeIndex.coerceIn(0, points.lastIndex)
        rebuildCurveCache()
        invalidate()
        if (notify) {
            listener?.onCurveChanged(getPointsSnapshot(), activeIndex, false)
        }
    }

    fun setSmoothMode(isSmooth: Boolean) {
        if (smooth == isSmooth) return
        smooth = isSmooth
        rebuildCurveCache()
        invalidate()
        listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
        listener?.onCurveReleased()
    }

    fun addPoint(): Boolean {
        if (points.size >= 5) return false
        // Find widest X gap between existing anchors (0..points..1)
        var bestIdx = 0
        var bestX0 = 0f
        var bestX1 = if (points.isNotEmpty()) points[0].x else 1f
        var bestY0 = 0f
        var bestY1 = if (points.isNotEmpty()) points[0].y else 1f
        var bestGap = bestX1 - bestX0

        for (i in 0 until points.size) {
            val x0 = points[i].x
            val y0 = points[i].y
            val x1 = if (i == points.lastIndex) 1f else points[i + 1].x
            val y1 = if (i == points.lastIndex) 1f else points[i + 1].y
            val gap = x1 - x0
            if (gap > bestGap) {
                bestGap = gap
                bestIdx = i + 1
                bestX0 = x0
                bestX1 = x1
                bestY0 = y0
                bestY1 = y1
            }
        }
        if (bestGap < BalgramCurveInterpolator.MIN_GAP * 2f) return false
        val newX = ((bestX0 + bestX1) * 0.5f).coerceIn(
            BalgramCurveInterpolator.MIN_X,
            BalgramCurveInterpolator.MAX_X,
        )
        val newY = cachedInterpolator.getInterpolation(newX).coerceIn(
            BalgramCurveInterpolator.MIN_Y,
            BalgramCurveInterpolator.MAX_Y,
        )
        points.add(bestIdx, BalgramCurvePoint(newX, newY))
        activeIndex = bestIdx
        rebuildCurveCache()
        invalidate()
        listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
        listener?.onCurveReleased()
        return true
    }

    fun removeActivePoint(): Boolean {
        if (points.size <= 1) return false
        val idx = activeIndex.coerceIn(0, points.lastIndex)
        points.removeAt(idx)
        activeIndex = (idx - 1).coerceIn(0, points.lastIndex)
        rebuildCurveCache()
        invalidate()
        listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
        listener?.onCurveReleased()
        return true
    }

    fun getPointsSnapshot(): List<BalgramCurvePoint> = ArrayList(points)

    fun getActivePoint(): BalgramCurvePoint? = points.getOrNull(activeIndex)

    fun canAddPoint(): Boolean = points.size < 5

    fun canRemovePoint(): Boolean = points.size > 1

    private fun rebuildCurveCache() {
        cachedInterpolator = BalgramCurveInterpolator(points, smooth)
        if (plotRect.width() > 0f && plotRect.height() > 0f) {
            rebuildPaths()
        }
    }

    private fun normXToPx(x: Float): Float = plotRect.left + x * plotRect.width()

    private fun normYToPx(y: Float): Float {
        val range = BalgramCurveInterpolator.MAX_Y - BalgramCurveInterpolator.MIN_Y
        val frac = (y - BalgramCurveInterpolator.MIN_Y) / range
        return plotRect.bottom - frac * plotRect.height()
    }

    private fun pxToNormX(px: Float): Float =
        ((px - plotRect.left) / plotRect.width().coerceAtLeast(1f))

    private fun pxToNormY(py: Float): Float {
        val range = BalgramCurveInterpolator.MAX_Y - BalgramCurveInterpolator.MIN_Y
        val frac = (plotRect.bottom - py) / plotRect.height().coerceAtLeast(1f)
        return BalgramCurveInterpolator.MIN_Y + frac * range
    }

    private fun rebuildPaths() {
        curvePath.rewind()
        fillPath.rewind()
        refLinePath.rewind()

        val yZeroPx = normYToPx(0f)
        refLinePath.moveTo(normXToPx(0f), yZeroPx)
        refLinePath.lineTo(normXToPx(1f), normYToPx(1f))

        if (!smooth) {
            curvePath.moveTo(normXToPx(0f), normYToPx(0f))
            fillPath.moveTo(normXToPx(0f), yZeroPx)
            fillPath.lineTo(normXToPx(0f), normYToPx(0f))
            for (p in points) {
                val px = normXToPx(p.x)
                val py = normYToPx(p.y)
                curvePath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            val endX = normXToPx(1f)
            val endY = normYToPx(1f)
            curvePath.lineTo(endX, endY)
            fillPath.lineTo(endX, endY)
            fillPath.lineTo(endX, yZeroPx)
            fillPath.close()
        } else {
            val steps = 80
            val startX = normXToPx(0f)
            val startY = normYToPx(0f)
            curvePath.moveTo(startX, startY)
            fillPath.moveTo(startX, yZeroPx)
            fillPath.lineTo(startX, startY)
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val v = cachedInterpolator.getInterpolation(t)
                val px = normXToPx(t)
                val py = normYToPx(v)
                curvePath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            fillPath.lineTo(normXToPx(1f), yZeroPx)
            fillPath.close()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cardRect.set(dp(1f).toFloat(), dp(1f).toFloat(), (w - dp(1f)).toFloat(), (h - dp(1f)).toFloat())
        plotRect.set(
            dp(34f).toFloat(),
            dp(20f).toFloat(),
            (w - dp(20f)).toFloat(),
            (h - dp(26f)).toFloat(),
        )
        rebuildPaths()
    }

    override fun onDraw(canvas: Canvas) {
        if (plotRect.width() <= 0f || plotRect.height() <= 0f) return

        val radius = dp(18f).toFloat()
        canvas.drawRoundRect(cardRect, radius, radius, cardPaint)
        canvas.drawRoundRect(cardRect, radius, radius, cardBorderPaint)

        // Update fill shader only when bounds or accent change
        if (lastFillTop != plotRect.top || lastFillBottom != plotRect.bottom || lastFillAccent != accentColor) {
            lastFillTop = plotRect.top
            lastFillBottom = plotRect.bottom
            lastFillAccent = accentColor
            fillPaint.shader = LinearGradient(
                0f, plotRect.top, 0f, plotRect.bottom,
                Theme.multAlpha(accentColor, 0.22f),
                Theme.multAlpha(accentColor, 0.02f),
                Shader.TileMode.CLAMP,
            )
        }

        // Vertical grid lines (X: 0, 0.25, 0.5, 0.75, 1.0)
        for (i in 0..4) {
            val t = i * 0.25f
            val px = normXToPx(t)
            canvas.drawLine(px, plotRect.top, px, plotRect.bottom, if (i == 0 || i == 4) baselinePaint else gridPaint)
            val label = when (i) {
                0 -> "0"
                2 -> "0.5"
                4 -> "1"
                else -> null
            }
            if (label != null) {
                val tw = labelPaint.measureText(label)
                canvas.drawText(label, px - tw * 0.5f, plotRect.bottom + dp(15f), labelPaint)
            }
        }

        // Horizontal grid lines (Y: -0.2, 0.0, 0.25, 0.5, 0.75, 1.0, 1.2)
        val yLines = floatArrayOf(-0.2f, 0.0f, 0.25f, 0.5f, 0.75f, 1.0f, 1.2f)
        for (yVal in yLines) {
            val py = normYToPx(yVal)
            val p = when (yVal) {
                0.0f, 1.0f -> baselinePaint
                -0.2f, 1.2f -> boundLinePaint
                else -> gridPaint
            }
            canvas.drawLine(plotRect.left, py, plotRect.right, py, p)
        }
        canvas.drawText("1.2", dp(7f).toFloat(), normYToPx(1.2f) + dp(4f), labelPaint)
        canvas.drawText("1.0", dp(7f).toFloat(), normYToPx(1.0f) + dp(4f), labelPaint)
        canvas.drawText("0.5", dp(7f).toFloat(), normYToPx(0.5f) + dp(4f), labelPaint)
        canvas.drawText("0.0", dp(7f).toFloat(), normYToPx(0.0f) + dp(4f), labelPaint)
        canvas.drawText("-0.2", dp(4f).toFloat(), normYToPx(-0.2f) + dp(4f), labelPaint)

        // Dashed diagonal linear guide
        canvas.drawPath(refLinePath, boundLinePaint)

        // Shaded area + curve path
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(curvePath, curvePaint)

        // Fixed anchor nodes (0, 0) and (1, 1)
        val anchorR = dp(4.5f).toFloat()
        canvas.drawCircle(normXToPx(0f), normYToPx(0f), anchorR, nodeFillPaint)
        canvas.drawCircle(normXToPx(0f), normYToPx(0f), anchorR, baselinePaint)
        canvas.drawCircle(normXToPx(1f), normYToPx(1f), anchorR, nodeFillPaint)
        canvas.drawCircle(normXToPx(1f), normYToPx(1f), anchorR, baselinePaint)

        // Draggable interior nodes
        val nodeR = dp(7.5f).toFloat()
        val activeR = dp(9f).toFloat()
        val haloR = dp(16f).toFloat()
        for (i in points.indices) {
            val pt = points[i]
            val px = normXToPx(pt.x)
            val py = normYToPx(pt.y)
            if (i == activeIndex) {
                canvas.drawCircle(px, py, haloR, haloPaint)
                canvas.drawCircle(px, py, activeR, nodeFillPaint)
                canvas.drawCircle(px, py, activeR, nodeStrokePaint)
            } else {
                canvas.drawCircle(px, py, nodeR, nodeFillPaint)
                canvas.drawCircle(px, py, nodeR, nodeStrokePaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                longPressTriggered = false
                val hitIdx = findNearestPoint(x, y, dp(28f).toFloat())
                if (hitIdx >= 0) {
                    draggingIndex = hitIdx
                    activeIndex = hitIdx
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (points.size > 1) {
                        handler.postDelayed(longPressRunnable, longPressTimeout)
                    }
                    invalidate()
                    listener?.onCurveChanged(getPointsSnapshot(), activeIndex, false)
                    return true
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingIndex in points.indices && !longPressTriggered) {
                    if (hypot(x - downX, y - downY) > touchSlop) {
                        handler.removeCallbacks(longPressRunnable)
                    }
                    val minNeighborX = if (draggingIndex == 0) {
                        BalgramCurveInterpolator.MIN_X
                    } else {
                        points[draggingIndex - 1].x + BalgramCurveInterpolator.MIN_GAP
                    }
                    val maxNeighborX = if (draggingIndex == points.lastIndex) {
                        BalgramCurveInterpolator.MAX_X
                    } else {
                        points[draggingIndex + 1].x - BalgramCurveInterpolator.MIN_GAP
                    }
                    val nx = pxToNormX(x).coerceIn(minNeighborX, maxNeighborX)
                    val ny = pxToNormY(y).coerceIn(BalgramCurveInterpolator.MIN_Y, BalgramCurveInterpolator.MAX_Y)
                    points[draggingIndex] = BalgramCurvePoint(nx, ny)
                    rebuildCurveCache()
                    invalidate()
                    listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                parent?.requestDisallowInterceptTouchEvent(false)
                if (longPressTriggered) {
                    longPressTriggered = false
                    return true
                }
                if (draggingIndex >= 0) {
                    draggingIndex = -1
                    listener?.onCurveReleased()
                    return true
                }
                // Tap on empty area near curve -> add a point if under max
                if (hypot(x - downX, y - downY) <= touchSlop && points.size < 5 && plotRect.contains(x, y)) {
                    val nx = pxToNormX(x).coerceIn(BalgramCurveInterpolator.MIN_X, BalgramCurveInterpolator.MAX_X)
                    val ny = pxToNormY(y).coerceIn(BalgramCurveInterpolator.MIN_Y, BalgramCurveInterpolator.MAX_Y)
                    val curveY = normYToPx(cachedInterpolator.getInterpolation(nx))
                    if (abs(y - curveY) <= dp(32f)) {
                        insertPointAt(nx, ny)
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingIndex >= 0) {
                    draggingIndex = -1
                    listener?.onCurveReleased()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun insertPointAt(nx: Float, ny: Float) {
        var insertIdx = 0
        while (insertIdx < points.size && points[insertIdx].x < nx) {
            insertIdx++
        }
        val minAllowed = if (insertIdx == 0) {
            BalgramCurveInterpolator.MIN_X
        } else {
            points[insertIdx - 1].x + BalgramCurveInterpolator.MIN_GAP
        }
        val maxAllowed = if (insertIdx >= points.size) {
            BalgramCurveInterpolator.MAX_X
        } else {
            points[insertIdx].x - BalgramCurveInterpolator.MIN_GAP
        }
        if (minAllowed > maxAllowed) return
        val finalX = nx.coerceIn(minAllowed, maxAllowed)
        points.add(insertIdx, BalgramCurvePoint(finalX, ny))
        activeIndex = insertIdx
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        rebuildCurveCache()
        invalidate()
        listener?.onCurveChanged(getPointsSnapshot(), activeIndex, true)
        listener?.onCurveReleased()
    }

    private fun findNearestPoint(x: Float, y: Float, maxDist: Float): Int {
        var best = -1
        var bestD = maxDist
        for (i in points.indices) {
            val pt = points[i]
            val d = hypot(x - normXToPx(pt.x), y - normYToPx(pt.y))
            if (d <= bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    companion object {
        fun formatPointCoords(point: BalgramCurvePoint?): String {
            if (point == null) return "—"
            return String.format(Locale.US, "X: %.2f   Y: %.2f", point.x, point.y)
        }
    }
}
