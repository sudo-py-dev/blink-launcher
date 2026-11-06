package com.blink.launcher.feature.launcher.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppShortcutItems
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.roundToInt

/** Cell metrics of the visible page, in root pixels. */
class GridMetrics(
    val origin: Offset,
    val cellWidth: Float,
    val cellHeight: Float,
)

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
    var widthPx by remember { mutableStateOf(0f) }
    val edgePx = with(LocalDensity.current) { EDGE.toPx() }
    // RTL mirrors the grid like the rest of the UI: column 0 sits at the right edge.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Dragging to a screen edge flips the page after a short dwell.
    LaunchedEffect(drag.item != null) {
        var dwell = 0L
        while (drag.item != null) {
            delay(TICK_MS)
            val x = drag.pointer.x
            val dir =
                when {
                    x < edgePx -> -1
                    widthPx > 0 && x > widthPx - edgePx -> 1
                    else -> 0
                }
            dwell = if (dir == 0) 0 else dwell + TICK_MS
            if (dwell >= DWELL_MS) {
                val target = (pager.currentPage + dir).coerceIn(0, pager.pageCount - 1)
                pager.animateScrollToPage(target)
                dwell = 0
            }
        }
    }
    if (!editMode) selectedWidget = null

    fun drop() {
        val item = drag.item ?: return
        val m = metrics
        val pointer = drag.pointer
        val grab = drag.grab
        drag.clear()
        if (m == null) return
        if (pointer.y < removeZoneBottom()) {
            callbacks.onAction(HomeAction.Remove(item.id))
            return
        }
        val page = pager.currentPage
        val local = pointer - m.origin
        val col = floor(local.x / m.cellWidth).toInt()
        val cx = if (rtl) preset.columns - 1 - col else col
        val cy = floor(local.y / m.cellHeight).toInt()
        val target = state.items.firstOrNull { it.id != item.id && it.cell.page == page && it.cell.contains(cx, cy) }
        if (item is HomeItem.AppItem && (target is HomeItem.AppItem || target is HomeItem.Folder)) {
            callbacks.onAction(HomeAction.DropOnto(item.id, target.id, folderTitle))
            return
        }
        val topLeft = pointer - grab - m.origin
        val left = (topLeft.x / m.cellWidth).roundToInt()
        val x = (if (rtl) preset.columns - item.cell.spanX - left else left).coerceIn(0, preset.columns - item.cell.spanX)
        val y = (topLeft.y / m.cellHeight).roundToInt().coerceIn(0, preset.rows - item.cell.spanY)
        callbacks.onAction(HomeAction.Move(item.id, page, x, y))
    }

    // Pages zoom out into edit mode and back with a spring, never a jump.
    val editProgress by animateFloatAsState(
        if (editMode) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "edit-mode",
    )
    HorizontalPager(
        state = pager,
        beyondViewportPageCount = 1,
        modifier = modifier.onGloballyPositioned { widthPx = it.size.width.toFloat() },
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
            state.items.filter { it.cell.page == page }.forEach { item ->
                key(item.id) {
                    val dragging = drag.item?.id == item.id
                    Box(
                        Modifier
                            .offset(cellW * item.cell.x, cellH * item.cell.y)
                            .size(cellW * item.cell.spanX, cellH * item.cell.spanY)
                            .graphicsLayer { alpha = if (dragging && drag.moved) DRAG_SOURCE_ALPHA else 1f },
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

/** The dragged item, drawn under the finger above everything. */
@Composable
fun DragShadow(
    drag: DragState,
    state: HomeUiState,
) {
    val item = drag.item ?: return
    if (!drag.moved) return
    val density = LocalDensity.current
    val topLeft = drag.pointer - drag.grab
    val iconSize = BlinkTheme.tokens.iconM
    // Pointer positions are root (left-based) coordinates, so anchor to the absolute top-left.
    Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Box(
            Modifier
                .absoluteOffset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                .size(with(density) { drag.tileSize.width.toDp() }, with(density) { drag.tileSize.height.toDp() })
                .graphicsLayer {
                    scaleX = DRAG_SCALE
                    scaleY = DRAG_SCALE
                },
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

private val EDGE = 28.dp
private const val TICK_MS = 100L
private const val DWELL_MS = 600L
private const val EDIT_SCALE = 0.9f
private const val DRAG_SCALE = 1.1f
private const val DRAG_SOURCE_ALPHA = 0.3f
private const val HANDLE_PX = 42
