package com.blink.launcher.core.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shared spacing, shape, icon and control dimensions. */
@Immutable
data class BlinkTokens(
    val spaceXs: Dp = 4.dp,
    val spaceS: Dp = 8.dp,
    val spaceM: Dp = 12.dp,
    val spaceL: Dp = 16.dp,
    val spaceXl: Dp = 24.dp,
    val radiusXs: Dp = 8.dp,
    val radiusS: Dp = 12.dp,
    val radiusM: Dp = 16.dp,
    val radiusCard: Dp = 20.dp,
    val radiusL: Dp = 24.dp,
    val touchTarget: Dp = 48.dp,
    val iconS: Dp = 40.dp,
    val iconM: Dp = 52.dp,
    val iconL: Dp = 64.dp,
)

internal val LocalBlinkTokens = staticCompositionLocalOf { BlinkTokens() }
