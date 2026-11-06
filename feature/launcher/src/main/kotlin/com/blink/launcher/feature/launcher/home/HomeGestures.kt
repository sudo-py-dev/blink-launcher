package com.blink.launcher.feature.launcher.home

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntSize
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.HomeItem
import kotlinx.coroutines.withTimeoutOrNull

/** Where touchable things sit on home (root coordinates), so the arc never opens on top of them. */
@Stable
class HitRegistry {
    private val bounds = mutableStateMapOf<Any, Rect>()

    fun put(
        key: Any,
        rect: Rect,
    ) {
        bounds[key] = rect
    }

    fun remove(key: Any) {
        bounds.remove(key)
    }

    fun hits(point: Offset): Boolean = bounds.values.any { it.contains(point) }
}

/**
 * Where a drag would land right now: [cell] for the dragged item and [displaced] for the icons
 * pushed aside to make room, or [folderTarget] when it hovers over an icon to make a folder.
 */
data class DropPlan(
    val draggedId: Long,
    val cell: Cell,
    val displaced: Map<Long, Cell> = emptyMap(),
    val folderTarget: Long? = null,
)

/**
 * A dropped item flying from under the finger to where it lands. [from] and [to] are tile
 * top-lefts in root coordinates; [vanish] shrinks and fades it instead (removed, or into a folder).
 */
data class Landing(
    val item: HomeItem,
    val from: Offset,
    val to: Offset,
    val size: IntSize,
    val vanish: Boolean = false,
)

/** The item being dragged on home, in root coordinates. */
@Stable
class DragState {
    var item: HomeItem? by mutableStateOf(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set

    /** Pointer minus the tile's top-left when the drag began. */
    var grab: Offset = Offset.Zero
        private set
    var tileSize by mutableStateOf(IntSize.Zero)
        private set
    var moved by mutableStateOf(false)
        private set
    private var travelled = 0f
    var fromDrawer by mutableStateOf(false)
    var fromDock by mutableStateOf(false)

    /** Live preview of the drop; the workspace animates icons out of the way to match it. */
    var plan by mutableStateOf<DropPlan?>(null)

    /** The drop animation in flight; the shadow draws it after the drag itself has ended. */
    var landing by mutableStateOf<Landing?>(null)

    /** The plan just dropped: icons hold their new places until the saved layout arrives. */
    var settling by mutableStateOf<DropPlan?>(null)
    var workspaceMetrics: GridMetrics? = null
    var dockBounds: Rect? = null

    fun start(
        item: HomeItem,
        pointerRoot: Offset,
        grab: Offset,
        size: IntSize,
    ) {
        this.item = item
        pointer = pointerRoot
        this.grab = grab
        tileSize = size
        moved = false
        travelled = 0f
        plan = null
    }

    fun move(
        delta: Offset,
        slop: Float,
    ) {
        pointer += delta
        travelled += delta.getDistance()
        if (travelled > slop) moved = true
    }

    fun clear() {
        item = null
        moved = false
        fromDrawer = false
        fromDock = false
        plan = null
    }
}

/** Bridges widget host views into Compose; null in previews. */
class WidgetBridge(
    val create: (Context, Int) -> View?,
    val report: (AppWidgetHostView, Float, Float) -> Unit,
)

val LocalWidgetBridge = staticCompositionLocalOf<WidgetBridge?> { null }

/**
 * Tap, long-press and long-press-then-drag for one home item. Before the long-press timeout a
 * move past touch slop gives the touch away (to the pager or the drawer swipe).
 */
fun Modifier.itemGestures(
    key: Any,
    onTap: () -> Unit,
    onLongPress: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onRelease: () -> Unit,
    observeFirst: Boolean = false,
    onCancel: () -> Unit = {},
): Modifier =
    pointerInput(key, observeFirst) {
        // [observeFirst] (widgets): watch the touch before the hosted view does, without taking it,
        // so taps and scrolls still reach the widget; only a still long-press lifts it for dragging,
        // and the widget then gets a cancel.
        val pass = if (observeFirst) PointerEventPass.Initial else PointerEventPass.Main
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = !observeFirst, pass = pass)
            val slop = viewConfiguration.touchSlop
            val outcome =
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val change =
                            awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id }
                                ?: return@withTimeoutOrNull MOVED
                        if (!observeFirst && change.isConsumed) return@withTimeoutOrNull MOVED
                        if (!change.pressed) return@withTimeoutOrNull TAPPED
                        if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull MOVED
                    }
                    @Suppress("UNREACHABLE_CODE")
                    MOVED
                }
            when (outcome) {
                TAPPED -> {
                    onTap()
                }

                MOVED -> {
                    Unit
                }

                else -> {
                    onLongPress(down.position)
                    var released = false
                    try {
                        while (true) {
                            val change =
                                awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                                    ?: break
                            if (!change.pressed) {
                                released = !change.isConsumed
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            change.consume()
                            onDrag(delta)
                        }
                        if (released) onRelease()
                    } finally {
                        if (!released) onCancel()
                    }
                }
            }
        }
    }

/**
 * In edit mode, a tap on empty space leaves it, like pressing Done. Taps on apps, widgets and
 * folders ([hits]) keep their own meaning; buttons consume their taps, so they never reach here.
 */
fun Modifier.tapEmptyToExit(
    enabled: Boolean,
    hits: HitRegistry,
    onExit: () -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(hits) { detectTapGestures { position -> if (!hits.hits(position)) onExit() } }
    }

/** Two-finger pinch in: enters edit mode. Never consumes until it fires. */
fun Modifier.pinchIn(
    enabled: Boolean,
    onPinchIn: () -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var start = 0f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        val d = (pressed[0].position - pressed[1].position).getDistance()
                        if (start == 0f) {
                            start = d
                        } else if (d / start < PINCH_RATIO) {
                            event.changes.forEach { it.consume() }
                            onPinchIn()
                            break
                        }
                    }
                }
            }
        }
    }

private const val TAPPED = 1
private const val MOVED = 2
private const val PINCH_RATIO = 0.75f
