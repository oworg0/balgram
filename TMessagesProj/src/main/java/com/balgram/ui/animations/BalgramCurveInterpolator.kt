package com.balgram.ui.animations

import android.animation.TimeInterpolator
import kotlin.math.abs

/**
 * Lock-free, allocation-free [TimeInterpolator] supporting both:
 * - Piecewise-linear polyline interpolation through user control points
 * - Smooth cubic Hermite (Catmull-Rom tangent) interpolation through the same points
 *
 * Control points are always wrapped with fixed anchors (0, 0) and (1, 1) and sorted by X ascending.
 */
class BalgramCurveInterpolator(
    interiorPoints: List<BalgramCurvePoint>,
    val smooth: Boolean,
) : TimeInterpolator {

    private val xs: FloatArray
    private val ys: FloatArray
    private val tangents: FloatArray

    init {
        val sorted = interiorPoints
            .map { BalgramCurvePoint(it.x.coerceIn(MIN_X, MAX_X), it.y.coerceIn(MIN_Y, MAX_Y)) }
            .sortedBy { it.x }

        val n = sorted.size + 2
        xs = FloatArray(n)
        ys = FloatArray(n)
        xs[0] = 0f
        ys[0] = 0f
        for (i in sorted.indices) {
            val prevX = xs[i]
            xs[i + 1] = sorted[i].x.coerceAtLeast(prevX + MIN_GAP)
            ys[i + 1] = sorted[i].y
        }
        // Ensure strictly ascending X before final anchor (1, 1)
        if (xs[n - 2] >= 1f - MIN_GAP) {
            val maxLast = 1f - MIN_GAP
            xs[n - 2] = maxLast
            for (i in n - 3 downTo 1) {
                if (xs[i] >= xs[i + 1] - MIN_GAP) {
                    xs[i] = (xs[i + 1] - MIN_GAP).coerceAtLeast(MIN_GAP)
                }
            }
        }
        xs[n - 1] = 1f
        ys[n - 1] = 1f

        tangents = FloatArray(n)
        if (smooth && n >= 2) {
            // Compute Catmull-Rom slopes m[i] = dy/dx with gentle clamping to avoid extreme spikes.
            val secants = FloatArray(n - 1)
            for (i in 0 until n - 1) {
                val dx = xs[i + 1] - xs[i]
                secants[i] = if (dx > EPS) (ys[i + 1] - ys[i]) / dx else 0f
            }
            tangents[0] = secants[0].coerceIn(-MAX_SLOPE, MAX_SLOPE)
            tangents[n - 1] = secants[n - 2].coerceIn(-MAX_SLOPE, MAX_SLOPE)
            for (i in 1 until n - 1) {
                val dxTotal = xs[i + 1] - xs[i - 1]
                val m = if (dxTotal > EPS) (ys[i + 1] - ys[i - 1]) / dxTotal else 0f
                tangents[i] = m.coerceIn(-MAX_SLOPE, MAX_SLOPE)
            }
        }
    }

    override fun getInterpolation(input: Float): Float {
        if (input <= 0f) return 0f
        if (input >= 1f) return 1f

        val n = xs.size
        var idx = 0
        for (i in 0 until n - 1) {
            if (input <= xs[i + 1]) {
                idx = i
                break
            }
        }

        val x0 = xs[idx]
        val x1 = xs[idx + 1]
        val y0 = ys[idx]
        val y1 = ys[idx + 1]
        val dx = x1 - x0
        if (dx <= EPS) return y1

        val t = (input - x0) / dx
        if (!smooth) {
            return y0 + (y1 - y0) * t
        }

        val t2 = t * t
        val t3 = t2 * t
        val h00 = 2f * t3 - 3f * t2 + 1f
        val h10 = t3 - 2f * t2 + t
        val h01 = -2f * t3 + 3f * t2
        val h11 = t3 - t2
        val value = h00 * y0 + h10 * dx * tangents[idx] + h01 * y1 + h11 * dx * tangents[idx + 1]
        return value.coerceIn(OUT_MIN_Y, OUT_MAX_Y)
    }

    companion object {
        const val MIN_X = 0.04f
        const val MAX_X = 0.96f
        const val MIN_Y = -0.20f
        const val MAX_Y = 1.20f
        const val MIN_GAP = 0.04f
        private const val OUT_MIN_Y = -0.28f
        private const val OUT_MAX_Y = 1.28f
        private const val MAX_SLOPE = 6.0f
        private const val EPS = 1e-5f

        @JvmStatic
        fun parsePoints(raw: String?): List<BalgramCurvePoint> {
            if (raw.isNullOrBlank()) return defaultPoints()
            val result = ArrayList<BalgramCurvePoint>(5)
            val parts = raw.split(';')
            for (part in parts) {
                if (result.size >= 5) break
                val comma = part.indexOf(',')
                if (comma <= 0 || comma >= part.lastIndex) continue
                val x = part.substring(0, comma).trim().toFloatOrNull() ?: continue
                val y = part.substring(comma + 1).trim().toFloatOrNull() ?: continue
                if (x.isFinite() && y.isFinite()) {
                    result.add(BalgramCurvePoint(x.coerceIn(MIN_X, MAX_X), y.coerceIn(MIN_Y, MAX_Y)))
                }
            }
            if (result.isEmpty()) return defaultPoints()
            result.sortBy { it.x }
            return result
        }

        @JvmStatic
        fun serializePoints(points: List<BalgramCurvePoint>): String {
            val sorted = points.sortedBy { it.x }.take(5)
            val sb = StringBuilder(sorted.size * 12)
            for (i in sorted.indices) {
                if (i > 0) sb.append(';')
                val p = sorted[i]
                sb.append(formatCoord(p.x.coerceIn(MIN_X, MAX_X)))
                sb.append(',')
                sb.append(formatCoord(p.y.coerceIn(MIN_Y, MAX_Y)))
            }
            return sb.toString()
        }

        private fun formatCoord(v: Float): String {
            val rounded = kotlin.math.round(v * 100f) / 100f
            val neg = rounded < 0f && abs(rounded) >= 0.005f
            val hundredths = kotlin.math.round(abs(rounded) * 100f).toInt()
            val whole = hundredths / 100
            val frac = hundredths % 100
            return buildString(6) {
                if (neg) append('-')
                append(whole)
                append('.')
                if (frac < 10) append('0')
                append(frac)
            }
        }

        private fun defaultPoints(): List<BalgramCurvePoint> = listOf(
            BalgramCurvePoint(0.25f, 0.10f),
            BalgramCurvePoint(0.55f, 0.85f),
        )
    }
}
