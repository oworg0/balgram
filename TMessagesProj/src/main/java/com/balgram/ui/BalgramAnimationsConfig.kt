package com.balgram.ui

import android.animation.TimeInterpolator
import android.content.Context
import android.content.SharedPreferences
import com.balgram.ui.animations.BalgramCurveInterpolator
import com.balgram.ui.animations.BalgramCurveMode
import com.balgram.ui.animations.BalgramCurvePoint
import com.balgram.ui.animations.BalgramCurvePreset
import com.balgram.ui.animations.BalgramTransitionStyle
import com.exteragram.messenger.TransitionAnimation
import com.exteragram.messenger.transitionAnimation
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LiteMode
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
import kotlin.math.roundToInt

object BalgramAnimationsConfig {

    interface Listener {
        fun onAnimationsConfigChanged()
    }

    const val SPEED_050 = 0.5f
    const val SPEED_075 = 0.75f
    const val SPEED_100 = 1.0f
    const val SPEED_125 = 1.25f
    const val SPEED_150 = 1.5f

    val SPEED_PRESETS = floatArrayOf(
        SPEED_050,
        SPEED_075,
        SPEED_100,
        SPEED_125,
        SPEED_150,
    )

    private const val PREFS_NAME = "balgram_animations"
    private const val KEY_SPEED_SCALE = "speed_scale"
    private const val KEY_SMOOTH_LIST_SCROLL = "smooth_list_scroll"
    private const val KEY_DISABLE_CHAT_BG_ANIM = "disable_chat_bg_anim"
    private const val KEY_DISABLE_REACTION_ANIM = "disable_reaction_anim"
    private const val KEY_DISABLE_HEAVY_PREMIUM_EFFECTS = "disable_heavy_premium_effects"
    private const val KEY_TRANSITION_STYLE = "transition_style"
    private const val KEY_CURVE_PRESET = "curve_preset"
    private const val KEY_CURVE_MODE = "curve_mode"
    private const val KEY_CURVE_POINTS = "curve_points"

    private const val HEAVY_PREMIUM_MASK =
        LiteMode.FLAG_PARTICLES or
            LiteMode.FLAG_CHAT_THANOS or
            LiteMode.FLAG_ANIMATED_EMOJI_CHAT_PREMIUM

    @Volatile
    private var loaded = false

    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var _speedScale = SPEED_100
    @Volatile private var _smoothListScroll = true
    @Volatile private var _disableChatBackgroundAnim = false
    @Volatile private var _disableReactionAnim = false
    @Volatile private var _disableHeavyPremiumEffects = false
    @Volatile private var _transitionStyle = BalgramTransitionStyle.DEFAULT
    @Volatile private var _curvePreset = BalgramCurvePreset.STANDARD
    @Volatile private var _curveMode = BalgramCurveMode.SMOOTH
    @Volatile private var _curvePointsRaw = BalgramCurvePreset.STANDARD.defaultPointsRaw
    @Volatile private var _curvePoints: List<BalgramCurvePoint> =
        BalgramCurveInterpolator.parsePoints(BalgramCurvePreset.STANDARD.defaultPointsRaw)
    @Volatile private var _cachedInterpolator: TimeInterpolator =
        BalgramCurveInterpolator(_curvePoints, true)

    /**
     * Precomputed bitmask checked lock-free from LiteMode.isEnabled(flag).
     * Zero allocations and zero SharedPreferences reads on hot draw paths.
     */
    @Volatile private var _blockedLiteModeMask = 0

    private fun prefs(): SharedPreferences? {
        return try {
            ApplicationLoader.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val p = prefs() ?: return
            _speedScale = sanitizeSpeed(p.getFloat(KEY_SPEED_SCALE, SPEED_100))
            _smoothListScroll = p.getBoolean(KEY_SMOOTH_LIST_SCROLL, true)
            _disableChatBackgroundAnim = p.getBoolean(KEY_DISABLE_CHAT_BG_ANIM, false)
            _disableReactionAnim = p.getBoolean(KEY_DISABLE_REACTION_ANIM, false)
            _disableHeavyPremiumEffects = p.getBoolean(KEY_DISABLE_HEAVY_PREMIUM_EFFECTS, false)
            _transitionStyle = BalgramTransitionStyle.fromId(
                p.getInt(KEY_TRANSITION_STYLE, BalgramTransitionStyle.DEFAULT.id)
            )
            _curvePreset = BalgramCurvePreset.fromId(
                p.getInt(KEY_CURVE_PRESET, BalgramCurvePreset.STANDARD.id)
            )
            _curveMode = BalgramCurveMode.fromId(
                p.getInt(KEY_CURVE_MODE, _curvePreset.defaultMode.id)
            )
            _curvePointsRaw = p.getString(KEY_CURVE_POINTS, _curvePreset.defaultPointsRaw)
                ?.takeIf { it.isNotBlank() } ?: _curvePreset.defaultPointsRaw
            rebuildCurveCacheLocked()
            rebuildBlockedMaskLocked()
            loaded = true
        }
    }

    private fun rebuildCurveCacheLocked() {
        val parsed = BalgramCurveInterpolator.parsePoints(_curvePointsRaw)
        _curvePoints = parsed
        _cachedInterpolator = BalgramCurveInterpolator(parsed, _curveMode == BalgramCurveMode.SMOOTH)
    }

    private fun rebuildBlockedMaskLocked() {
        var mask = 0
        if (_disableChatBackgroundAnim) {
            mask = mask or LiteMode.FLAG_CHAT_BACKGROUND
        }
        if (_disableReactionAnim) {
            mask = mask or LiteMode.FLAG_ANIMATED_EMOJI_REACTIONS
        }
        if (_disableHeavyPremiumEffects) {
            mask = mask or HEAVY_PREMIUM_MASK
        }
        _blockedLiteModeMask = mask
    }

    private fun sanitizeSpeed(value: Float): Float = when {
        value <= 0.625f -> SPEED_050
        value <= 0.875f -> SPEED_075
        value <= 1.125f -> SPEED_100
        value <= 1.375f -> SPEED_125
        else -> SPEED_150
    }

    @JvmStatic
    fun speedIndex(speed: Float = speedScale): Int {
        var bestIdx = 2
        var bestDiff = Float.MAX_VALUE
        for (i in SPEED_PRESETS.indices) {
            val d = abs(SPEED_PRESETS[i] - speed)
            if (d < bestDiff) {
                bestDiff = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    @JvmStatic
    fun speedLabel(speed: Float = speedScale): String = when (sanitizeSpeed(speed)) {
        SPEED_050 -> "0.5x"
        SPEED_075 -> "0.75x"
        SPEED_125 -> "1.25x"
        SPEED_150 -> "1.5x"
        else -> "1.0x"
    }

    @JvmStatic
    var speedScale: Float
        get() {
            if (!loaded) ensureLoaded()
            return _speedScale
        }
        set(value) {
            ensureLoaded()
            val clean = sanitizeSpeed(value)
            synchronized(lock) {
                if (_speedScale == clean) return
                _speedScale = clean
                prefs()?.edit()?.putFloat(KEY_SPEED_SCALE, clean)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var springPhysicsEnabled: Boolean
        get() = transitionAnimation == TransitionAnimation.SPRING
        set(value) {
            val next = if (value) TransitionAnimation.SPRING else TransitionAnimation.DEFAULT
            if (transitionAnimation != next) {
                transitionAnimation = next
                notifyChanged()
            }
        }

    @JvmStatic
    var smoothListScroll: Boolean
        get() {
            if (!loaded) ensureLoaded()
            return _smoothListScroll
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_smoothListScroll == value) return
                _smoothListScroll = value
                prefs()?.edit()?.putBoolean(KEY_SMOOTH_LIST_SCROLL, value)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    fun isSmoothListScroll(): Boolean {
        if (!loaded) return true
        return _smoothListScroll
    }

    @JvmStatic
    var disableChatBackgroundAnim: Boolean
        get() {
            if (!loaded) ensureLoaded()
            return _disableChatBackgroundAnim
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_disableChatBackgroundAnim == value) return
                _disableChatBackgroundAnim = value
                rebuildBlockedMaskLocked()
                prefs()?.edit()?.putBoolean(KEY_DISABLE_CHAT_BG_ANIM, value)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var disableReactionAnim: Boolean
        get() {
            if (!loaded) ensureLoaded()
            return _disableReactionAnim
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_disableReactionAnim == value) return
                _disableReactionAnim = value
                rebuildBlockedMaskLocked()
                prefs()?.edit()?.putBoolean(KEY_DISABLE_REACTION_ANIM, value)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var disableHeavyPremiumEffects: Boolean
        get() {
            if (!loaded) ensureLoaded()
            return _disableHeavyPremiumEffects
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_disableHeavyPremiumEffects == value) return
                _disableHeavyPremiumEffects = value
                rebuildBlockedMaskLocked()
                prefs()?.edit()?.putBoolean(KEY_DISABLE_HEAVY_PREMIUM_EFFECTS, value)?.apply()
            }
            notifyChanged()
        }

    /**
     * Lock-free hook invoked by LiteMode.isEnabled(flag).
     * Never blocks or reads SharedPreferences during draw/scroll frames.
     */
    @JvmStatic
    fun isLiteModeFlagBlocked(flag: Int): Boolean {
        val mask = _blockedLiteModeMask
        if (mask == 0) {
            if (!loaded) ensureLoaded()
            return false
        }
        return (flag and mask) != 0
    }

    /**
     * Scales an animation duration in milliseconds for transitions and dialogs.
     * Speed < 1.0 makes animations faster; speed > 1.0 makes them smoother/slower.
     */
    @JvmStatic
    fun scaleDuration(baseMs: Long): Long {
        if (baseMs <= 0L) return baseMs
        if (!loaded) ensureLoaded()
        val s = _speedScale
        if (abs(s - 1.0f) < 0.01f) return baseMs
        return (baseMs * s).roundToInt().coerceAtLeast(40).toLong()
    }

    @JvmStatic
    fun scaleDuration(baseMs: Int): Int {
        if (baseMs <= 0) return baseMs
        if (!loaded) ensureLoaded()
        val s = _speedScale
        if (abs(s - 1.0f) < 0.01f) return baseMs
        return (baseMs * s).roundToInt().coerceAtLeast(40)
    }

    @JvmStatic
    fun scaleDuration(baseMs: Float): Float {
        if (baseMs <= 0f) return baseMs
        if (!loaded) ensureLoaded()
        val s = _speedScale
        if (abs(s - 1.0f) < 0.01f) return baseMs
        return (baseMs * s).coerceAtLeast(40f)
    }

    /**
     * Scales SpringForce stiffness inversely with the square of duration scale
     * so perceived speed matches linear duration scaling without breaking damping.
     */
    @JvmStatic
    fun scaleSpringStiffness(baseStiffness: Float): Float {
        if (!loaded) ensureLoaded()
        val s = _speedScale
        if (abs(s - 1.0f) < 0.01f) return baseStiffness
        return (baseStiffness / (s * s)).coerceIn(220f, 3200f)
    }

    @JvmStatic
    var transitionStyle: BalgramTransitionStyle
        get() {
            if (!loaded) ensureLoaded()
            return _transitionStyle
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_transitionStyle == value) return
                _transitionStyle = value
                prefs()?.edit()?.putInt(KEY_TRANSITION_STYLE, value.id)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var curvePreset: BalgramCurvePreset
        get() {
            if (!loaded) ensureLoaded()
            return _curvePreset
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_curvePreset == value) return
                _curvePreset = value
                prefs()?.edit()?.putInt(KEY_CURVE_PRESET, value.id)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    var curveMode: BalgramCurveMode
        get() {
            if (!loaded) ensureLoaded()
            return _curveMode
        }
        set(value) {
            ensureLoaded()
            synchronized(lock) {
                if (_curveMode == value) return
                _curveMode = value
                rebuildCurveCacheLocked()
                prefs()?.edit()?.putInt(KEY_CURVE_MODE, value.id)?.apply()
            }
            notifyChanged()
        }

    @JvmStatic
    fun getCurvePoints(): List<BalgramCurvePoint> {
        if (!loaded) ensureLoaded()
        return _curvePoints
    }

    @JvmStatic
    fun isCustomCurveActive(): Boolean {
        if (!loaded) ensureLoaded()
        return _curvePreset != BalgramCurvePreset.STANDARD || _curveMode != BalgramCurveMode.SMOOTH
    }

    /**
     * Lock-free, zero-allocation accessor used directly inside animations.
     */
    @JvmStatic
    fun getCurveInterpolator(): TimeInterpolator {
        if (!loaded) ensureLoaded()
        return _cachedInterpolator
    }

    @JvmStatic
    fun getCurveInterpolatorOr(fallback: TimeInterpolator): TimeInterpolator {
        if (!loaded) ensureLoaded()
        return if (_curvePreset != BalgramCurvePreset.STANDARD || _curveMode != BalgramCurveMode.SMOOTH) {
            _cachedInterpolator
        } else {
            fallback
        }
    }

    @JvmStatic
    fun applyCurvePreset(preset: BalgramCurvePreset) {
        ensureLoaded()
        synchronized(lock) {
            _curvePreset = preset
            _curveMode = preset.defaultMode
            _curvePointsRaw = preset.defaultPointsRaw
            rebuildCurveCacheLocked()
            prefs()?.edit()
                ?.putInt(KEY_CURVE_PRESET, preset.id)
                ?.putInt(KEY_CURVE_MODE, preset.defaultMode.id)
                ?.putString(KEY_CURVE_POINTS, preset.defaultPointsRaw)
                ?.apply()
        }
        notifyChanged()
    }

    @JvmStatic
    fun setCustomCurvePoints(points: List<BalgramCurvePoint>) {
        ensureLoaded()
        val raw = BalgramCurveInterpolator.serializePoints(points)
        synchronized(lock) {
            _curvePreset = BalgramCurvePreset.CUSTOM
            _curvePointsRaw = raw
            rebuildCurveCacheLocked()
            prefs()?.edit()
                ?.putInt(KEY_CURVE_PRESET, BalgramCurvePreset.CUSTOM.id)
                ?.putString(KEY_CURVE_POINTS, raw)
                ?.apply()
        }
    }

    @JvmStatic
    fun resetCurve() {
        applyCurvePreset(BalgramCurvePreset.STANDARD)
    }

    @JvmStatic
    fun resetAll() {
        ensureLoaded()
        synchronized(lock) {
            _speedScale = SPEED_100
            _smoothListScroll = true
            _disableChatBackgroundAnim = false
            _disableReactionAnim = false
            _disableHeavyPremiumEffects = false
            _transitionStyle = BalgramTransitionStyle.DEFAULT
            _curvePreset = BalgramCurvePreset.STANDARD
            _curveMode = BalgramCurveMode.SMOOTH
            _curvePointsRaw = BalgramCurvePreset.STANDARD.defaultPointsRaw
            rebuildCurveCacheLocked()
            rebuildBlockedMaskLocked()
            prefs()?.edit()
                ?.putFloat(KEY_SPEED_SCALE, SPEED_100)
                ?.putBoolean(KEY_SMOOTH_LIST_SCROLL, true)
                ?.putBoolean(KEY_DISABLE_CHAT_BG_ANIM, false)
                ?.putBoolean(KEY_DISABLE_REACTION_ANIM, false)
                ?.putBoolean(KEY_DISABLE_HEAVY_PREMIUM_EFFECTS, false)
                ?.putInt(KEY_TRANSITION_STYLE, BalgramTransitionStyle.DEFAULT.id)
                ?.putInt(KEY_CURVE_PRESET, BalgramCurvePreset.STANDARD.id)
                ?.putInt(KEY_CURVE_MODE, BalgramCurveMode.SMOOTH.id)
                ?.putString(KEY_CURVE_POINTS, BalgramCurvePreset.STANDARD.defaultPointsRaw)
                ?.apply()
        }
        transitionAnimation = TransitionAnimation.SPRING
        notifyChanged()
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun notifyChanged() {
        AndroidUtilities.runOnUIThread {
            for (listener in listeners) {
                try {
                    listener.onAnimationsConfigChanged()
                } catch (_: Throwable) {
                }
            }
        }
    }
}
