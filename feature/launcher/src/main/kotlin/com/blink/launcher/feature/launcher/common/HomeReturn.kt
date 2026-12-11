package com.blink.launcher.feature.launcher.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Coming back to home from Recents or another app. Some systems (HyperOS) slide a third-party
 * home window in like an app card. Blink's window is see-through over the wallpaper, so the
 * content stays hidden while the system moves the window, then zooms in where it already is.
 */
@Composable
fun Modifier.homeReturnZoom(): Modifier {
    val owner = LocalLifecycleOwner.current
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(owner) {
        var left = false
        owner.lifecycle.currentStateFlow.collectLatest { state ->
            if (state == Lifecycle.State.CREATED) {
                // Stopped: something else covers home. Hide now, so the return starts empty.
                left = true
                reveal.snapTo(0f)
            } else if (state == Lifecycle.State.RESUMED && left) {
                left = false
                delay(SYSTEM_SLIDE_MS)
                reveal.animateTo(1f, tween(ZOOM_MS, easing = FastOutSlowInEasing))
            }
        }
    }
    return graphicsLayer {
        val r = reveal.value
        alpha = r
        val scale = START_SCALE + (1f - START_SCALE) * r
        scaleX = scale
        scaleY = scale
    }
}

private const val SYSTEM_SLIDE_MS = 160L
private const val ZOOM_MS = 280
private const val START_SCALE = 1.08f
