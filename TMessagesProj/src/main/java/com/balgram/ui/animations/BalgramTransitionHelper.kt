package com.balgram.ui.animations

import android.view.View
import com.balgram.ui.BalgramAnimationsConfig
import org.telegram.messenger.Utilities

/**
 * Applies balGram custom transition styles to ActionBarLayout fragment containers
 * cleanly while preserving swipe-back compatibility and resetting properties safely.
 */
object BalgramTransitionHelper {

    @JvmStatic
    fun shouldDisableTransition(): Boolean =
        BalgramAnimationsConfig.transitionStyle == BalgramTransitionStyle.NONE

    @JvmStatic
    fun isCustomStyleActive(): Boolean {
        val style = BalgramAnimationsConfig.transitionStyle
        return style != BalgramTransitionStyle.DEFAULT && style != BalgramTransitionStyle.NONE
    }

    @JvmStatic
    fun getTransitionDurationMs(): Float {
        val base = when (BalgramAnimationsConfig.transitionStyle) {
            BalgramTransitionStyle.IOS -> 280f
            BalgramTransitionStyle.SLIDE_UP -> 270f
            BalgramTransitionStyle.ZOOM -> 230f
            BalgramTransitionStyle.FADE -> 210f
            else -> 180f
        }
        return BalgramAnimationsConfig.scaleDuration(base)
    }

    @JvmStatic
    fun prepareOpen(
        containerView: View,
        containerViewBack: View,
        width: Float,
        height: Float,
    ) {
        val style = BalgramAnimationsConfig.transitionStyle
        containerViewBack.alpha = 1f
        containerViewBack.scaleX = 1f
        containerViewBack.scaleY = 1f
        containerViewBack.translationX = 0f
        containerViewBack.translationY = 0f

        when (style) {
            BalgramTransitionStyle.IOS -> {
                containerView.alpha = 1f
                containerView.scaleX = 1f
                containerView.scaleY = 1f
                containerView.translationX = width
                containerView.translationY = 0f
            }
            BalgramTransitionStyle.FADE -> {
                containerView.alpha = 0f
                containerView.scaleX = 1f
                containerView.scaleY = 1f
                containerView.translationX = 0f
                containerView.translationY = 0f
            }
            BalgramTransitionStyle.ZOOM -> {
                containerView.alpha = 0f
                containerView.scaleX = 0.91f
                containerView.scaleY = 0.91f
                containerView.translationX = 0f
                containerView.translationY = 0f
            }
            BalgramTransitionStyle.SLIDE_UP -> {
                containerView.alpha = 0f
                containerView.scaleX = 1f
                containerView.scaleY = 1f
                containerView.translationX = 0f
                containerView.translationY = height * 0.35f
            }
            else -> Unit
        }
    }

    @JvmStatic
    fun applyProgress(
        containerView: View,
        containerViewBack: View,
        open: Boolean,
        interpolated: Float,
        width: Float,
        height: Float,
    ) {
        val style = BalgramAnimationsConfig.transitionStyle
        applyStyleProgress(
            style = style,
            front = if (open) containerView else containerViewBack,
            back = if (open) containerViewBack else containerView,
            open = open,
            interpolated = interpolated,
            width = width,
            height = height,
        )
    }

    /**
     * Shared transformation logic used by both ActionBarLayout and the live curve preview.
     */
    @JvmStatic
    fun applyStyleProgress(
        style: BalgramTransitionStyle,
        front: View,
        back: View?,
        open: Boolean,
        interpolated: Float,
        width: Float,
        height: Float,
    ) {
        // p moves 0 -> 1 for opening, 1 -> 0 for closing; may slightly overshoot past [0,1].
        val p = if (open) interpolated else (1f - interpolated)
        val clamped = Utilities.clamp01(p)

        when (style) {
            BalgramTransitionStyle.IOS -> {
                front.alpha = 1f
                front.scaleX = 1f
                front.scaleY = 1f
                front.translationY = 0f
                front.translationX = width * (1f - p)
                back?.apply {
                    translationY = 0f
                    scaleX = 1f
                    scaleY = 1f
                    translationX = -width * 0.28f * p
                    alpha = 1f - 0.16f * clamped
                }
            }
            BalgramTransitionStyle.FADE -> {
                front.translationX = 0f
                front.translationY = 0f
                front.scaleX = 1f
                front.scaleY = 1f
                front.alpha = clamped
                back?.apply {
                    translationX = 0f
                    translationY = 0f
                    scaleX = 1f
                    scaleY = 1f
                    alpha = 1f - 0.25f * clamped
                }
            }
            BalgramTransitionStyle.ZOOM -> {
                val scale = 0.91f + 0.09f * p
                front.translationX = 0f
                front.translationY = 0f
                front.scaleX = scale
                front.scaleY = scale
                front.alpha = clamped
                back?.apply {
                    val backScale = 1f - 0.04f * clamped
                    translationX = 0f
                    translationY = 0f
                    scaleX = backScale
                    scaleY = backScale
                    alpha = 1f - 0.18f * clamped
                }
            }
            BalgramTransitionStyle.SLIDE_UP -> {
                front.translationX = 0f
                front.scaleX = 1f
                front.scaleY = 1f
                front.translationY = height * 0.35f * (1f - p)
                front.alpha = Utilities.clamp01(clamped * 1.15f)
                back?.apply {
                    translationX = 0f
                    translationY = -height * 0.05f * clamped
                    scaleX = 1f - 0.03f * clamped
                    scaleY = 1f - 0.03f * clamped
                    alpha = 1f - 0.15f * clamped
                }
            }
            BalgramTransitionStyle.DEFAULT -> {
                front.alpha = clamped
                front.scaleX = 1f
                front.scaleY = 1f
                front.translationY = 0f
                front.translationX = width * 0.18f * (1f - p)
                back?.apply {
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                    translationY = 0f
                    translationX = 0f
                }
            }
            BalgramTransitionStyle.NONE -> {
                front.alpha = if (open) 1f else 0f
                front.scaleX = 1f
                front.scaleY = 1f
                front.translationX = 0f
                front.translationY = 0f
                back?.apply {
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                    translationX = 0f
                    translationY = 0f
                }
            }
        }
    }

    /**
     * Keeps interactive swipe-back visually coherent with custom transition styles.
     * Returns true if handled completely, false to fall back to stock horizontal drag.
     */
    @JvmStatic
    fun applySwipeBackProgress(
        containerView: View,
        containerViewBack: View,
        dx: Float,
        width: Float,
        height: Float,
    ): Boolean {
        val style = BalgramAnimationsConfig.transitionStyle
        if (style == BalgramTransitionStyle.DEFAULT || style == BalgramTransitionStyle.NONE) {
            return false
        }
        val progress = Utilities.clamp01(dx / width.coerceAtLeast(1f))
        applyStyleProgress(
            style = style,
            front = containerView,
            back = containerViewBack,
            open = false,
            interpolated = progress,
            width = width,
            height = height,
        )
        return true
    }
}
