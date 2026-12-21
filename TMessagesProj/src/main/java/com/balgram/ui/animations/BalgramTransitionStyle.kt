package com.balgram.ui.animations

import com.balgram.utils.BalgramStrings
import org.telegram.messenger.R

enum class BalgramTransitionStyle(val id: Int) {
    DEFAULT(0),
    IOS(1),
    FADE(2),
    ZOOM(3),
    SLIDE_UP(4),
    NONE(5);

    fun label(): String = when (this) {
        DEFAULT -> BalgramStrings.get(R.string.BalgramAnimStyleDefault)
        IOS -> BalgramStrings.get(R.string.BalgramAnimStyleIos)
        FADE -> BalgramStrings.get(R.string.BalgramAnimStyleFade)
        ZOOM -> BalgramStrings.get(R.string.BalgramAnimStyleZoom)
        SLIDE_UP -> BalgramStrings.get(R.string.BalgramAnimStyleSlideUp)
        NONE -> BalgramStrings.get(R.string.BalgramAnimStyleNone)
    }

    companion object {
        @JvmStatic
        fun fromId(id: Int): BalgramTransitionStyle =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

enum class BalgramCurveMode(val id: Int) {
    POLYLINE(0),
    SMOOTH(1);

    fun label(): String = when (this) {
        POLYLINE -> BalgramStrings.get(R.string.BalgramCurveModePolyline)
        SMOOTH -> BalgramStrings.get(R.string.BalgramCurveModeSmooth)
    }

    companion object {
        @JvmStatic
        fun fromId(id: Int): BalgramCurveMode =
            entries.firstOrNull { it.id == id } ?: SMOOTH
    }
}

data class BalgramCurvePoint(val x: Float, val y: Float)

enum class BalgramCurvePreset(
    val id: Int,
    val defaultPointsRaw: String,
    val defaultMode: BalgramCurveMode,
) {
    STANDARD(0, "0.25,0.10;0.55,0.85", BalgramCurveMode.SMOOTH),
    EASE_IN_OUT(1, "0.25,0.08;0.50,0.50;0.75,0.92", BalgramCurveMode.SMOOTH),
    FAST_OUT(2, "0.18,0.62;0.45,0.92", BalgramCurveMode.SMOOTH),
    OVERSHOOT(3, "0.25,0.65;0.60,1.14;0.82,1.02", BalgramCurveMode.SMOOTH),
    LINEAR(4, "0.50,0.50", BalgramCurveMode.POLYLINE),
    CUSTOM(5, "0.30,0.20;0.70,0.85", BalgramCurveMode.SMOOTH);

    fun label(): String = when (this) {
        STANDARD -> BalgramStrings.get(R.string.BalgramCurvePresetStandard)
        EASE_IN_OUT -> BalgramStrings.get(R.string.BalgramCurvePresetEaseInOut)
        FAST_OUT -> BalgramStrings.get(R.string.BalgramCurvePresetFastOut)
        OVERSHOOT -> BalgramStrings.get(R.string.BalgramCurvePresetOvershoot)
        LINEAR -> BalgramStrings.get(R.string.BalgramCurvePresetLinear)
        CUSTOM -> BalgramStrings.get(R.string.BalgramCurvePresetCustom)
    }

    companion object {
        @JvmStatic
        fun fromId(id: Int): BalgramCurvePreset =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}
