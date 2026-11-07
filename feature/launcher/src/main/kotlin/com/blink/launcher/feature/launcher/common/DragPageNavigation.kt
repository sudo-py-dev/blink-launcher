package com.blink.launcher.feature.launcher.common

import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.feature.launcher.home.DragState
import kotlinx.coroutines.delay

/** Shared home/drawer edge paging. Leaving an edge or changing direction restarts the dwell. */
@Composable
internal fun DragPageNavigation(
    drag: DragState,
    pager: PagerState,
    bounds: () -> Rect?,
    enabled: () -> Boolean,
) {
    val currentBounds by rememberUpdatedState(bounds)
    val isEnabled by rememberUpdatedState(enabled)
    val haptics = rememberBlinkHaptics()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = with(LocalDensity.current) { 32.dp.toPx() }
    LaunchedEffect(drag.item, drag.moved, rtl, edge, pager) {
        if (!drag.moved) return@LaunchedEffect
        var previousDirection = 0
        var dwell = 0L
        var cooldown = 0L
        while (drag.item != null) {
            delay(EDGE_TICK_MS)
            val area = currentBounds()
            val direction =
                when {
                    !isEnabled() || area == null || area.width <= 0 || drag.pointer.y < area.top || drag.pointer.y > area.bottom -> 0
                    drag.pointer.x < area.left + edge -> if (rtl) 1 else -1
                    drag.pointer.x > area.right - edge -> if (rtl) -1 else 1
                    else -> 0
                }
            if (direction != previousDirection) cooldown = 0L
            if (cooldown > 0) {
                cooldown -= EDGE_TICK_MS
                previousDirection = direction
                continue
            }
            dwell = if (direction != 0 && direction == previousDirection) dwell + EDGE_TICK_MS else 0
            previousDirection = direction
            if (dwell >= EDGE_DWELL_MS) {
                val target = (pager.currentPage + direction).coerceIn(0, (pager.pageCount - 1).coerceAtLeast(0))
                if (target != pager.currentPage) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    pager.animateScrollToPage(target, animationSpec = tween(320, easing = BlinkMotion.Decelerate))
                    cooldown = PAGE_COOLDOWN_MS
                }
                dwell = 0
            }
        }
    }
}

private const val EDGE_TICK_MS = 50L
private const val EDGE_DWELL_MS = 500L

private const val PAGE_COOLDOWN_MS = 650L
