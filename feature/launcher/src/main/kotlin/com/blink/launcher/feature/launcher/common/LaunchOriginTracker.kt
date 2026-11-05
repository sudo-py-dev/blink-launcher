package com.blink.launcher.feature.launcher.common

import android.graphics.Rect
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import com.blink.launcher.core.data.launch.LaunchOrigin

/** Remembers where an icon sits so the launched app can scale up from it. Reads layout only on click. */
@Stable
class LaunchOriginTracker internal constructor(
    private val view: View,
) {
    internal var coordinates: LayoutCoordinates? = null

    fun origin(): LaunchOrigin? {
        val coords = coordinates?.takeIf { it.isAttached } ?: return null
        val r = coords.boundsInWindow()
        return LaunchOrigin(view, Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
    }
}

@Composable
fun rememberLaunchOriginTracker(): LaunchOriginTracker {
    val view = LocalView.current
    return remember(view) { LaunchOriginTracker(view) }
}

fun Modifier.trackLaunchOrigin(tracker: LaunchOriginTracker): Modifier = onPlaced { tracker.coordinates = it }
