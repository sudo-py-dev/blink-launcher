package com.blink.launcher.feature.launcher.common

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/**
 * Material motion for moving between Blink's surfaces, so Home, Settings, Stats and onboarding
 * feel like one app. Compose scales every duration by the system animation scale, so "Remove
 * animations" turns all of this off.
 */
object BlinkMotion {
    /** Material 3 "emphasized decelerate": things arriving. */
    val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Material 3 "emphasized accelerate": things leaving. */
    val Accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    private const val DURATION = 350
    private const val FADE_OUT = 90
    private const val FADE_IN = 210

    /** How far a page slides, as a fraction of its width: a hint of direction, not a full push. */
    private const val SLIDE_FRACTION = 10

    /**
     * Shared axis X: forward slides in from the end edge, back from the start edge, with a fade
     * through so the two pages never show at full strength together. Mirrored in RTL.
     */
    fun sharedAxisX(
        forward: Boolean,
        rtl: Boolean,
    ): ContentTransform {
        // +1 means the new page comes from the right.
        val sign = if (forward xor rtl) 1 else -1
        val enter =
            slideInHorizontally(tween(DURATION, easing = Decelerate)) { width -> sign * width / SLIDE_FRACTION } +
                fadeIn(tween(FADE_IN, delayMillis = FADE_OUT, easing = Decelerate))
        val exit =
            slideOutHorizontally(tween(DURATION, easing = Decelerate)) { width -> -sign * width / SLIDE_FRACTION } +
                fadeOut(tween(FADE_OUT, easing = Accelerate))
        return enter togetherWith exit
    }

    /** Fade through: for switching content in place (settings tabs, loading → loaded). */
    fun fadeThrough(): ContentTransform =
        (
            fadeIn(tween(FADE_IN, delayMillis = FADE_OUT, easing = Decelerate)) +
                scaleIn(tween(FADE_IN, delayMillis = FADE_OUT, easing = Decelerate), initialScale = 0.96f)
        ) togetherWith fadeOut(tween(FADE_OUT, easing = Accelerate))
}

/** Shared-axis transition by depth: a higher depth is "forward". */
fun <S> AnimatedContentTransitionScope<S>.sharedAxisByDepth(
    rtl: Boolean,
    depth: (S) -> Int,
): ContentTransform = BlinkMotion.sharedAxisX(forward = depth(targetState) >= depth(initialState), rtl = rtl)
