package com.blink.launcher.feature.launcher.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.GridOccupancy
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppShortcutItems
import com.blink.launcher.feature.launcher.common.BlinkMotion
import com.blink.launcher.feature.launcher.common.DragPageNavigation
import com.blink.launcher.feature.launcher.common.DropTarget
import com.blink.launcher.feature.launcher.common.insertionIndexAt
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.stickyCellAt
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** Cell metrics of the visible page, in root pixels. */
class GridMetrics(
    val origin: Offset,
    val cellWidth: Float,
    val cellHeight: Float,
) {
    fun bounds(preset: GridPreset): Rect = Rect(origin, Size(cellWidth * preset.columns, cellHeight * preset.rows))
}

/** What a home item can do; the workspace and the folder overlay share it. */
class ItemCallbacks(
    val onAction: (HomeAction) -> Unit,
    val shortcutsFor: suspend (App) -> List<AppShortcut>,
    val onOpenFolder: (HomeItem.Folder) -> Unit,
)

/**
 * Home pages. Long-press an item for its shortcuts and actions; keep holding and drag to move it,
 * drop it on an app to make a folder, on a folder to add it, or on Remove at the top.
 */
@Composable
fun Workspace(
    state: HomeUiState,
    pager: PagerState,
    editMode: Boolean,
    drag: DragState,
    hits: HitRegistry,
    callbacks: ItemCallbacks,
    removeZoneBottom: () -> Float,
    modifier: Modifier = Modifier,
) {
    val preset = state.settings.gridPreset
    var metrics by remember { mutableStateOf<GridMetrics?>(null) }
    var selectedWidget by remember { mutableStateOf<Long?>(null) }
    val folderTitle = stringResource(R.string.folder_default_name)
    var pageBounds by remember { mutableStateOf<Rect?>(null) }
    // RTL mirrors the grid like the rest of the UI: column 0 sits at the right edge.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    DragPageNavigation(
        drag,
        pager,
        bounds = { pageBounds },
        enabled = { drag.item?.id != -1L || drag.fromDrawer },
    )
    if (!editMode) selectedWidget = null

    val latestItems by rememberUpdatedState(state.items)

    /** Where the drag would land at [pointer]: a folder, a free cell, or a cell made by pushing icons aside. */
    fun planFor(pointer: Offset): DropPlan? {
        val item = drag.item ?: return null
        if (item.id == -1L && !drag.fromDrawer) return null
        val m = metrics ?: return null
        if (pointer.y < removeZoneBottom() || drag.dockBounds?.contains(pointer) == true) return null
        val cols = preset.columns
        val rows = preset.rows
        val local = pointer - m.origin
        val page = pager.currentPage
        val cell =
            m.bounds(preset).stickyCellAt(
                pointer,
                cols,
                rows,
                page,
                rtl,
                drag.plan?.takeIf { it.folderTarget == null }?.cell,
            ) ?: return null
        val cx = cell.x
        val col = if (rtl) cols - 1 - cx else cx
        val row = cell.y
        val others = latestItems.filter { it.id != item.id && it.cell.page == page }
        val under = others.firstOrNull { it.cell.contains(cx, row) }
        // The middle of an icon makes a folder; its edges push it aside.
        if (item is HomeItem.AppItem && item.id >= 0 && (under is HomeItem.AppItem || under is HomeItem.Folder)) {
            val dx = abs(local.x - (col + 0.5f) * m.cellWidth) / m.cellWidth
            val dy = abs(local.y - (row + 0.5f) * m.cellHeight) / m.cellHeight
            if (dx < FOLDER_ZONE && dy < FOLDER_ZONE) return DropPlan(item.id, under.cell, folderTarget = under.id)
        }
        val span = item.cell
        val target =
            if (span.spanX == 1 && span.spanY == 1) {
                cell
            } else {
                val topLeft = pointer - drag.grab - m.origin
                val left = (topLeft.x / m.cellWidth).roundToInt()
                val x = (if (rtl) cols - span.spanX - left else left).coerceIn(0, cols - span.spanX)
                val y = (topLeft.y / m.cellHeight).roundToInt().coerceIn(0, rows - span.spanY)
                Cell(page, x, y, span.spanX, span.spanY)
            }
        val displaced = GridOccupancy.reflow(others.associate { it.id to it.cell }, target, cols, rows) ?: return null
        return DropPlan(item.id, target, displaced)
    }

    // While dragging, icons make room after a short hover, so passing over them does not shuffle the page.
    val haptics = rememberBlinkHaptics()
    LaunchedEffect(drag.item?.id, drag.moved) {
        if (drag.item == null || !drag.moved) return@LaunchedEffect
        snapshotFlow { planFor(drag.pointer) }
            .distinctUntilChanged()
            .collectLatest { plan ->
                if (plan == drag.plan) return@collectLatest
                if (plan != null) delay(if (plan.folderTarget != null) FOLDER_DELAY_MS else REORDER_DELAY_MS)
                drag.plan = plan
                if (plan != null && (plan.displaced.isNotEmpty() || plan.folderTarget != null)) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
    }
    // After a drop, hold the preview until the saved layout comes back (or give up).
    LaunchedEffect(drag.settling) {
        val settling = drag.settling ?: return@LaunchedEffect
        val before = latestItems
        withTimeoutOrNull(SETTLE_TIMEOUT_MS) { snapshotFlow { latestItems }.first { it !== before } }
        if (drag.settling === settling) drag.settling = null
    }

    /** Root top-left of [cell] on the visible page, mirrored in RTL. */
    fun cellTopLeft(cell: Cell): Offset? {
        val m = metrics ?: return null
        val col = if (rtl) preset.columns - cell.spanX - cell.x else cell.x
        return m.origin + Offset(col * m.cellWidth, cell.y * m.cellHeight)
    }

    fun drop() {
        val item = drag.item ?: return
        val pointer = drag.pointer
        val from = pointer - drag.grab
        val size = drag.tileSize

        fun land(
            to: Offset?,
            vanish: Boolean = false,
        ) {
            drag.landing = Landing(item, from, to ?: from, size, vanish = vanish || to == null)
        }
        if (metrics != null && pointer.y < removeZoneBottom()) {
            drag.clear()
            land(null, vanish = true)
            callbacks.onAction(HomeAction.Remove(item.id))
            return
        }
        if (item is HomeItem.AppItem && drag.dockBounds?.contains(pointer) == true) {
            val bounds = drag.dockBounds!!
            val index = bounds.insertionIndexAt(pointer, state.dock.size, rtl)
            callbacks.onAction(HomeAction.AddToDock(item.app, index, item.id))
            drag.clear()
            return
        }
        val candidate = planFor(pointer)
        val plan = if (candidate == null) null else drag.plan?.takeIf { it.cell.page == candidate.cell.page } ?: candidate
        drag.clear()
        when {
            // No room: it flies back home.
            plan == null -> {
                land(if (item.cell.page == pager.currentPage) cellTopLeft(item.cell) else null)
            }

            // Into the folder (or the new one): it shrinks into the icon it was dropped on.
            plan.folderTarget != null -> {
                val target = state.items.firstOrNull { it.id == plan.folderTarget }
                land(target?.let { cellTopLeft(it.cell) }, vanish = true)
                callbacks.onAction(HomeAction.DropOnto(item.id, plan.folderTarget, folderTitle))
            }

            else -> {
                land(cellTopLeft(plan.cell))
                if (plan.cell == item.cell && plan.displaced.isEmpty()) return
                drag.settling = plan
                callbacks.onAction(HomeAction.Move(item.id, plan.cell.page, plan.cell.x, plan.cell.y))
            }
        }
    }

    // Pages zoom out into edit mode and back with a spring, never a jump.
    val editProgress by animateFloatAsState(
        if (editMode) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "edit-mode",
    )
    val sourcePage =
        drag.item
            ?.takeIf { it.id >= 0 }
            ?.cell
            ?.page ?: pager.currentPage
    val retainedPages = maxOf(1, abs(pager.currentPage - sourcePage)).coerceAtMost((pager.pageCount - 1).coerceAtLeast(0))
    HorizontalPager(
        state = pager,
        beyondViewportPageCount = retainedPages,
        modifier = modifier.onGloballyPositioned { pageBounds = it.boundsInRoot() },
        key = { it },
    ) { page ->
        val scale = 1f - (1f - EDIT_SCALE) * editProgress
        val outline = MaterialTheme.colorScheme.outline.copy(alpha = editProgress)
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.then(
                    if (editProgress > 0f) {
                        Modifier.border(BorderStroke(1.dp, outline), MaterialTheme.shapes.large)
                    } else {
                        Modifier
                    },
                ).onGloballyPositioned { coords ->
                    if (page == pager.currentPage) {
                        metrics =
                            GridMetrics(
                                origin = coords.positionInRoot(),
                                cellWidth = coords.size.width.toFloat() / preset.columns,
                                cellHeight = coords.size.height.toFloat() / preset.rows,
                            )
                        drag.workspaceMetrics = metrics
                    }
                },
        ) {
            val cellW = maxWidth / preset.columns
            val cellH = maxHeight / preset.rows
            val plan = drag.plan ?: drag.settling
            val destination = if (drag.moved && planFor(drag.pointer) != null) drag.plan?.takeIf { it.cell.page == page } else null
            destination?.let {
                DropTarget(
                    Modifier
                        .offset { IntOffset((cellW * it.cell.x).roundToPx(), (cellH * it.cell.y).roundToPx()) }
                        .size(cellW * it.cell.spanX, cellH * it.cell.spanY),
                )
            }
            state.items.filter { it.cell.page == page }.forEach { item ->
                key(item.id) {
                    val dragging = drag.item?.id == item.id
                    val shown =
                        plan
                            ?.let { p -> if (item.id == p.draggedId && p.folderTarget == null) p.cell else p.displaced[item.id] }
                            ?.takeIf { it.page == page }
                            ?: item.cell
                    // Icons glide to their new cells instead of jumping.
                    val x by animateDpAsState(cellW * shown.x, ReflowSpring, label = "reflow-x")
                    val y by animateDpAsState(cellH * shown.y, ReflowSpring, label = "reflow-y")
                    val folderHover = plan?.folderTarget == item.id && drag.item != null
                    val hoverScale by animateFloatAsState(if (folderHover) FOLDER_HOVER_SCALE else 1f, label = "folder-hover")
                    Box(
                        Modifier
                            .offset { IntOffset(x.roundToPx(), y.roundToPx()) }
                            .size(cellW * item.cell.spanX, cellH * item.cell.spanY)
                            .graphicsLayer {
                                // The lifted item leaves its cell empty; the shadow under the finger is the item.
                                alpha = if ((dragging && drag.moved) || drag.landing?.item?.id == item.id) 0f else 1f
                                scaleX = hoverScale
                                scaleY = hoverScale
                            }.then(
                                if (folderHover) {
                                    Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), MaterialTheme.shapes.large)
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        HomeItemView(
                            item = item,
                            state = state,
                            preset = preset,
                            editMode = editMode,
                            selected = selectedWidget == item.id,
                            cellW = cellW.value,
                            cellH = cellH.value,
                            drag = drag,
                            hits = hits,
                            callbacks = callbacks,
                            onSelectWidget = { selectedWidget = if (selectedWidget == item.id) null else item.id },
                            onRelease = ::drop,
                            metrics = { metrics },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeItemView(
    item: HomeItem,
    state: HomeUiState,
    preset: GridPreset,
    editMode: Boolean,
    selected: Boolean,
    cellW: Float,
    cellH: Float,
    drag: DragState,
    hits: HitRegistry,
    callbacks: ItemCallbacks,
    onSelectWidget: () -> Unit,
    onRelease: () -> Unit,
    metrics: () -> GridMetrics?,
) {
    val tracker = rememberLaunchOriginTracker()
    val haptics = rememberBlinkHaptics()
    val slop = LocalViewConfiguration.current.touchSlop
    var menuOpen by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val iconSize = if (preset == GridPreset.Dense) BlinkTheme.tokens.iconS else BlinkTheme.tokens.iconM
    val label =
        when (item) {
            is HomeItem.AppItem -> item.app.label
            is HomeItem.Folder -> item.title
            is HomeItem.Shortcut -> item.shortcut.shortLabel
            is HomeItem.Widget -> stringResource(R.string.widget)
        }

    fun tap() {
        when (item) {
            is HomeItem.AppItem -> callbacks.onAction(HomeAction.Launch(item.app, tracker.origin(), LaunchSource.Dock))

            is HomeItem.Folder -> callbacks.onOpenFolder(item)

            is HomeItem.Shortcut -> callbacks.onAction(HomeAction.LaunchShortcut(item.shortcut, tracker.origin()))

            // Outside edit mode a tap belongs to the widget itself.
            is HomeItem.Widget -> if (editMode) onSelectWidget()
        }
    }

    DisposableEffect(item.id) { onDispose { hits.remove(item.id) } }
    val gestures =
        Modifier
            .itemGestures(
                key = item.id,
                onTap = ::tap,
                onLongPress = { local ->
                    val c = coords ?: return@itemGestures
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag.start(item, c.positionInRoot() + local, local, c.size)
                    menuOpen = true
                },
                onDrag = { delta ->
                    drag.move(delta, slop)
                    if (drag.moved) menuOpen = false
                },
                onRelease = {
                    if (drag.moved) onRelease() else drag.clear()
                },
                observeFirst = item is HomeItem.Widget,
            ).semantics {
                contentDescription = label
                onClick {
                    tap()
                    true
                }
                onLongClick {
                    menuOpen = true
                    true
                }
            }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                coords = it
                // Widgets too: a long press on a widget lifts it, it never opens the app arc.
                hits.put(item.id, it.boundsInRoot())
            }.trackLaunchOrigin(tracker),
    ) {
        when (item) {
            is HomeItem.AppItem -> {
                AppTile(item.app, dot = item.app.dotKey() in state.dots, iconSize = iconSize, modifier = gestures)
            }

            is HomeItem.Folder -> {
                FolderTile(item, state.dots, iconSize, gestures)
            }

            is HomeItem.Shortcut -> {
                ShortcutTile(item, iconSize, gestures)
            }

            is HomeItem.Widget -> {
                Box(Modifier.fillMaxSize().then(gestures)) {
                    WidgetTile(item, cellW * item.cell.spanX, cellH * item.cell.spanY)
                    // In edit mode the widget itself stays still: a layer on top takes its touches.
                    if (editMode) {
                        Box(
                            Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
                        )
                    }
                }
                if (selected) ResizeFrame(item, preset, callbacks.onAction, metrics)
            }
        }
        ItemMenu(item, state, expanded = menuOpen && !drag.moved, callbacks, tracker::origin) { menuOpen = false }
    }
}

@Composable
private fun ItemMenu(
    item: HomeItem,
    state: HomeUiState,
    expanded: Boolean,
    callbacks: ItemCallbacks,
    origin: () -> LaunchOrigin?,
    onDismiss: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (item is HomeItem.AppItem) {
            AppShortcutItems(item.app.key, { callbacks.shortcutsFor(item.app) }) { s ->
                onDismiss()
                callbacks.onAction(HomeAction.LaunchShortcut(s, origin()))
            }
            if (state.dock.none { it.key == item.app.key }) {
                MenuEntry(R.string.menu_add_to_dock, Icons.Rounded.Dock) {
                    onDismiss()
                    callbacks.onAction(HomeAction.AddToDock(item.app))
                }
            }
            MenuEntry(R.string.menu_app_info, Icons.Rounded.Info) {
                onDismiss()
                callbacks.onAction(HomeAction.AppInfo(item.app, origin()))
            }
        }
        MenuEntry(R.string.menu_remove_from_home, Icons.Rounded.RemoveCircleOutline) {
            onDismiss()
            callbacks.onAction(HomeAction.Remove(item.id))
        }
    }
}

@Composable
private fun MenuEntry(
    label: Int,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, contentDescription = null) }, onClick = onClick)
}

/** Selected widget: drag the corner handle to resize in whole cells. */
@Composable
private fun ResizeFrame(
    item: HomeItem.Widget,
    preset: GridPreset,
    onAction: (HomeAction) -> Unit,
    metrics: () -> GridMetrics?,
) {
    var extra by remember(item.cell) { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    // The widget grows toward the end edge: right in LTR, left in RTL.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .size(
                    with(density) { (liveSize(metrics, item, extra).width).toDp() },
                    with(density) { (liveSize(metrics, item, extra).height).toDp() },
                ).border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
        )
        val handleOffset = liveSize(metrics, item, extra)
        Box(
            Modifier
                .offset { IntOffset(handleOffset.width.roundToInt() - HANDLE_PX, handleOffset.height.roundToInt() - HANDLE_PX) }
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .pointerInput(item.id) {
                    detectDragGestures(
                        onDragEnd = {
                            val m = metrics() ?: return@detectDragGestures
                            val size = liveSize(metrics, item, extra)
                            val sx = (size.width / m.cellWidth).roundToInt().coerceIn(1, preset.columns - item.cell.x)
                            val sy = (size.height / m.cellHeight).roundToInt().coerceIn(1, preset.rows - item.cell.y)
                            extra = Offset.Zero
                            onAction(HomeAction.Resize(item.id, sx, sy))
                        },
                        onDragCancel = { extra = Offset.Zero },
                    ) { change, amount ->
                        change.consume()
                        extra += if (rtl) Offset(-amount.x, amount.y) else amount
                    }
                },
        )
    }
}

/** Live frame size while resizing, in pixels. */
private fun liveSize(
    metrics: () -> GridMetrics?,
    item: HomeItem.Widget,
    extra: Offset,
): Size {
    val m = metrics() ?: return Size(1f, 1f)
    return Size(
        (m.cellWidth * item.cell.spanX + extra.x).coerceAtLeast(m.cellWidth),
        (m.cellHeight * item.cell.spanY + extra.y).coerceAtLeast(m.cellHeight),
    )
}

/**
 * The dragged item, drawn above everything: it lifts with a spring, leans a little in the
 * direction it moves, and on drop flies into its cell (or shrinks away) instead of vanishing.
 */
@Composable
fun DragShadow(
    drag: DragState,
    state: HomeUiState,
) {
    drag.landing?.let { landing -> key(landing) { LandingShadow(landing, drag, state) } }
    val item = drag.item ?: return
    if (!drag.moved) return
    val lift = remember(item.id) { Animatable(1f) }
    val tilt = remember(item.id) { Animatable(0f) }
    LaunchedEffect(item.id) { lift.animateTo(DRAG_SCALE, LiftSpring) }
    // Lean into horizontal motion and settle back upright when the finger rests.
    LaunchedEffect(item.id) {
        var lastX = drag.pointer.x
        while (true) {
            withFrameNanos { }
            val dx = drag.pointer.x - lastX
            lastX = drag.pointer.x
            val target = (dx * TILT_PER_PX).coerceIn(-MAX_TILT, MAX_TILT)
            tilt.snapTo(tilt.value + (target - tilt.value) * TILT_EASE)
        }
    }
    ShadowTile(item, state, drag.pointer - drag.grab, drag.tileSize) {
        scaleX = lift.value
        scaleY = lift.value
        rotationZ = tilt.value
    }
}

@Composable
private fun LandingShadow(
    landing: Landing,
    drag: DragState,
    state: HomeUiState,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, if (landing.vanish) tween(VANISH_MS, easing = BlinkMotion.Accelerate) else LandSpring)
        if (drag.landing === landing) drag.landing = null
    }
    val p = progress.value
    val position = landing.from + (landing.to - landing.from) * p
    ShadowTile(landing.item, state, position, landing.size) {
        val scale =
            if (landing.vanish) {
                DRAG_SCALE + (VANISH_SCALE - DRAG_SCALE) * p
            } else {
                DRAG_SCALE + (1f - DRAG_SCALE) * p
            }
        scaleX = scale
        scaleY = scale
        alpha = if (landing.vanish) 1f - p else 1f
    }
}

@Composable
private fun ShadowTile(
    item: HomeItem,
    state: HomeUiState,
    topLeft: Offset,
    size: IntSize,
    layer: GraphicsLayerScope.() -> Unit,
) {
    val density = LocalDensity.current
    val iconSize = BlinkTheme.tokens.iconM
    // Pointer positions are root (left-based) coordinates, so anchor to the absolute top-left.
    Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Box(
            Modifier
                .absoluteOffset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
                .graphicsLayer(layer),
        ) {
            when (item) {
                is HomeItem.AppItem -> {
                    AppTile(item.app, dot = false, iconSize = iconSize)
                }

                is HomeItem.Folder -> {
                    FolderTile(item, state.dots, iconSize)
                }

                is HomeItem.Shortcut -> {
                    ShortcutTile(item, iconSize)
                }

                is HomeItem.Widget -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                    )
                }
            }
        }
    }
}

/** Drop target at the top of the screen while dragging. */
@Composable
fun RemoveZone(
    drag: DragState,
    bottomPx: Float,
    modifier: Modifier = Modifier,
) {
    if (drag.item == null || !drag.moved) return
    val active = drag.pointer.y < bottomPx
    Box(
        modifier
            .padding(BlinkTheme.tokens.spaceL)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(if (active) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = BlinkTheme.tokens.spaceXl, vertical = BlinkTheme.tokens.spaceM),
    ) {
        val color = if (active) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Delete, contentDescription = null, tint = color)
            Text(stringResource(R.string.menu_remove_from_home), color = color, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private fun App.dotKey() = "${key.packageName}#${key.userSerial}"

private const val EDIT_SCALE = 0.9f
private const val DRAG_SCALE = 1.12f
private const val VANISH_SCALE = 0.4f
private const val VANISH_MS = 220
private const val TILT_PER_PX = 0.35f
private const val MAX_TILT = 7f
private const val TILT_EASE = 0.18f
private val LiftSpring = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
private val LandSpring = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
private const val REORDER_DELAY_MS = 180L
private const val FOLDER_DELAY_MS = 350L
private const val SETTLE_TIMEOUT_MS = 1_000L
private const val FOLDER_ZONE = 0.28f
private const val FOLDER_HOVER_SCALE = 1.12f
private val ReflowSpring = spring<Dp>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
private const val HANDLE_PX = 42
