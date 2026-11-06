package com.blink.launcher.feature.launcher.drawer

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.home.DragState
import com.blink.launcher.feature.launcher.home.itemGestures

internal class DrawerAppDrag(
    val state: DragState,
    val revealHome: (Offset) -> Boolean = { true },
    val fromDock: Boolean = false,
    val onDrop: () -> Unit,
)

internal val LocalDrawerAppDrag = staticCompositionLocalOf<DrawerAppDrag?> { null }

/** Keep the source mounted during a drag so the original pointer stream reaches its release. */
internal fun Modifier.drawerAppGestures(
    app: App,
    onTap: () -> Unit,
    onMenu: () -> Unit,
): Modifier =
    composed {
        val bridge by rememberUpdatedState(LocalDrawerAppDrag.current)
        var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val haptics = rememberBlinkHaptics()
        val slop = LocalViewConfiguration.current.touchSlop
        val tileSize = with(LocalDensity.current) { IntSize(80.dp.roundToPx(), 88.dp.roundToPx()) }
        val grab = Offset(tileSize.width / 2f, tileSize.height / 2f)
        val tap by rememberUpdatedState(onTap)
        val menu by rememberUpdatedState(onMenu)
        DisposableEffect(bridge?.state) {
            val state = bridge?.state
            onDispose {
                if ((state?.item as? HomeItem.AppItem)?.app?.key == app.key) state.clear()
            }
        }
        this
            .semantics {
                onClick {
                    tap()
                    true
                }
                onLongClick {
                    menu()
                    true
                }
            }.onGloballyPositioned { coordinates = it }
            .itemGestures(
                key = app.key,
                onTap = { tap() },
                onLongPress = { local ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    coordinates?.let { c ->
                        bridge?.state?.start(HomeItem.AppItem(-1, Cell(0, 0, 0), app), c.positionInRoot() + local, grab, tileSize)
                    }
                },
                onDrag = { delta ->
                    bridge?.state?.let { drag ->
                        drag.move(delta, slop)
                        if (drag.moved) {
                            drag.fromDock = bridge?.fromDock == true
                            if (bridge?.revealHome?.invoke(drag.pointer) == true) drag.fromDrawer = true
                        }
                    }
                },
                onCancel = { bridge?.state?.clear() },
                onRelease = {
                    val current = bridge
                    if (current?.state?.moved == true) {
                        current.onDrop()
                    } else {
                        bridge?.state?.clear()
                        menu()
                    }
                },
            )
    }
