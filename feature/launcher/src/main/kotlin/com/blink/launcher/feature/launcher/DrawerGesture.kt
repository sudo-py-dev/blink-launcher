package com.blink.launcher.feature.launcher

/** Settle from travel in pixels so a normal swipe also works on tall screens. */
internal fun shouldOpenDrawer(
    startedOpen: Boolean,
    travel: Float,
    velocity: Float,
    threshold: Float,
): Boolean =
    when {
        velocity < -1_200f -> true
        velocity > 1_200f -> false
        startedOpen -> travel < threshold
        else -> travel < -threshold
    }
