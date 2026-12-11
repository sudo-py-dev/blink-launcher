package com.blink.launcher.feature.launcher.drawer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.IconOrder
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.common.DragPageNavigation
import com.blink.launcher.feature.launcher.common.DropTarget
import com.blink.launcher.feature.launcher.common.PageIndicator
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.stickyCellAt
import com.blink.launcher.feature.launcher.home.AppTile
import com.blink.launcher.feature.launcher.home.DragState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pages start in A–Z order and remember manual rearrangements. Swipe left and right (mirrored in RTL), with
 * page dots. No letters or rail: you browse by page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppPages(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
    grid: AppsGrid,
) {
    // With the keyboard up (and the suggestions row above) the grid's rows can't all fit with their
    // labels: show fewer rows per page instead of squeezing tiles until the names are cut off.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val imeInFlight =
            with(LocalDensity.current) {
                (WindowInsets.imeAnimationTarget.getBottom(this) - WindowInsets.ime.getBottom(this)).toDp()
            }
        val gridHeight = maxHeight - imeInFlight - PAGE_INDICATOR
        val label = TILE_LABEL * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val fitRows = (gridHeight / (MIN_PAGE_ICON + label + TILE_PADDING)).toInt().coerceIn(1, grid.rows)
        AppPagesGrid(sections, menu, Grid(grid.columns, fitRows))
    }
}

/** Columns and rows a page shows: the chosen grid, with fewer rows when the height is short. */
private data class Grid(
    val columns: Int,
    val rows: Int,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppPagesGrid(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
    grid: Grid,
) {
    val ordered =
        remember(sections, menu.state.drawerOrder) {
            val rank =
                menu.state.drawerOrder
                    .withIndex()
                    .associate { it.value to it.index }
            sections.flatMap { it.apps }.sortedBy { rank[it.key.flatten()] ?: Int.MAX_VALUE }
        }
    if (ordered.isEmpty()) return
    val capacity = grid.columns * grid.rows
    val pageCount = (ordered.size + capacity - 1) / capacity
    val pager = rememberPagerState { pageCount }
    val parentBridge = LocalDrawerAppDrag.current
    val drag = parentBridge?.state ?: remember { DragState() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val horizontalPadding = with(LocalDensity.current) { BlinkTheme.tokens.spaceS.toPx() }
    var pendingKeys by remember { mutableStateOf<List<String>?>(null) }
    val latestApps by rememberUpdatedState(ordered)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    DragPageNavigation(drag, pager, bounds = { bounds }, enabled = { !drag.fromDrawer })
    var settledCell by remember(drag.item, grid) { mutableStateOf<Cell?>(null) }
    val haptics = rememberBlinkHaptics()
    val draggedApp = (drag.item as? HomeItem.AppItem)?.app
    val active = draggedApp != null && drag.moved && !drag.fromDrawer

    fun proposedCell(): Cell? {
        if (!drag.moved || drag.fromDrawer || pager.isScrollInProgress) return null
        val cell = bounds?.stickyCellAt(drag.pointer, grid.columns, grid.rows, pager.currentPage, rtl, settledCell) ?: return null
        val index = (cell.page * capacity + cell.y * grid.columns + cell.x).coerceIn(0, latestApps.lastIndex)
        return Cell(index / capacity, index % grid.columns, index % capacity / grid.columns)
    }
    val proposal = if (active) proposedCell() else null
    LaunchedEffect(proposal) {
        if (proposal != null && settledCell?.page == proposal.page && proposal != settledCell) delay(REORDER_HOVER_MS)
        if (proposal != settledCell && proposal != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        settledCell = proposal
    }

    fun dropCell(): Cell? {
        val proposed = proposedCell() ?: return null
        return settledCell?.takeIf { it.page == proposed.page } ?: proposed
    }
    val previewCell = if (proposal != null) settledCell?.takeIf { it.page == proposal.page } ?: proposal else null
    val originalKeys = remember(ordered) { ordered.map { it.key.flatten() } }
    LaunchedEffect(originalKeys, pendingKeys) {
        val pending = pendingKeys ?: return@LaunchedEffect
        if (pending != originalKeys) delay(1_500)
        if (pendingKeys == pending) pendingKeys = null
    }
    val previewKeys =
        remember(originalKeys, previewCell, draggedApp?.key, pendingKeys, capacity, grid.columns) {
            val index = previewCell?.let { it.page * capacity + it.y * grid.columns + it.x }
            if (index != null &&
                draggedApp != null
            ) {
                IconOrder.place(originalKeys, draggedApp.key.flatten(), index) ?: originalKeys
            } else {
                pendingKeys?.takeIf { it.size == originalKeys.size && it.toSet() == originalKeys.toSet() } ?: originalKeys
            }
        }
    val positions = remember(previewKeys) { previewKeys.withIndex().associate { it.value to it.index } }
    val appsByPage =
        remember(ordered, positions, capacity, active, draggedApp?.key) {
            ordered.withIndex().groupBy { (originalIndex, app) ->
                val lifted = active && app.key == draggedApp?.key
                val shownIndex = if (lifted) originalIndex else positions.getValue(app.key.flatten())
                shownIndex / capacity
            }
        }
    val pageBridge =
        DrawerAppDrag(drag, revealHome = { point -> bounds?.let { point.y > it.bottom } == true }) {
            if (drag.fromDrawer) {
                parentBridge?.onDrop?.invoke()
            } else {
                val app = (drag.item as? HomeItem.AppItem)?.app
                val cell = dropCell()
                if (app != null && cell != null) {
                    val index = cell.page * capacity + cell.y * grid.columns + cell.x
                    val keys = IconOrder.place(latestApps.map { it.key.flatten() }, app.key.flatten(), index)
                    if (keys != null) {
                        pendingKeys = keys
                        menu.onAction(DrawerAction.Reorder(keys))
                    }
                }
                drag.clear()
            }
        }
    val sourcePage =
        remember(ordered, draggedApp?.key, capacity) {
            ordered.indexOfFirst { it.key == draggedApp?.key }.coerceAtLeast(0) / capacity
        }
    val retainedPages = if (drag.item == null) 0 else maxOf(1, abs(pager.currentPage - sourcePage)).coerceAtMost(pageCount - 1)
    CompositionLocalProvider(LocalDrawerAppDrag provides pageBridge) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pager,
                    beyondViewportPageCount = retainedPages,
                    userScrollEnabled = drag.item == null,
                    modifier =
                        Modifier.weight(1f).onGloballyPositioned {
                            val area = it.boundsInRoot()
                            bounds = Rect(area.left + horizontalPadding, area.top, area.right - horizontalPadding, area.bottom)
                        },
                    key = { it },
                ) { page ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = BlinkTheme.tokens.spaceS)) {
                        // Size icons for the height once the keyboard settles: following every frame of its slide
                        // squeezes them and reloads each bitmap at a new pixel size, which stutters.
                        val density = LocalDensity.current
                        val imeInFlight =
                            with(density) {
                                (WindowInsets.imeAnimationTarget.getBottom(this) - WindowInsets.ime.getBottom(this)).toDp()
                            }
                        val settledHeight = (maxHeight - imeInFlight).coerceAtLeast(0.dp)
                        val iconSize =
                            (settledHeight / grid.rows - TILE_LABEL * density.fontScale.coerceAtLeast(1f) - TILE_PADDING)
                                .coerceIn(MIN_PAGE_ICON, BlinkTheme.tokens.iconM)
                                .value
                                .roundToInt()
                                .dp
                        val cellWidth = maxWidth / grid.columns
                        val cellHeight = maxHeight / grid.rows
                        previewCell?.takeIf { it.page == page }?.let { cell ->
                            DropTarget(
                                Modifier
                                    .offset { IntOffset((cellWidth * cell.x).roundToPx(), (cellHeight * cell.y).roundToPx()) }
                                    .size(cellWidth, cellHeight),
                            )
                        }
                        // Keep the lifted source mounted on its original page until pointer release.
                        appsByPage[page].orEmpty().forEach { (originalIndex, app) ->
                            val lifted = active && app.key == draggedApp?.key
                            val shownIndex = if (lifted) originalIndex else positions.getValue(app.key.flatten())
                            key(app.key) {
                                // Animate the cell index, not dp: a reorder glides, while the grid
                                // resizing (keyboard sliding in) moves tiles in lockstep with it.
                                val col by animateFloatAsState(
                                    (shownIndex % grid.columns).toFloat(),
                                    spring(dampingRatio = 1f, stiffness = 380f),
                                    label = "drawer-x",
                                )
                                val row by animateFloatAsState(
                                    (shownIndex % capacity / grid.columns).toFloat(),
                                    spring(dampingRatio = 1f, stiffness = 380f),
                                    label = "drawer-y",
                                )
                                AppGridTile(
                                    app,
                                    menu,
                                    Modifier
                                        .offset { IntOffset((cellWidth * col).roundToPx(), (cellHeight * row).roundToPx()) }
                                        .size(cellWidth, cellHeight)
                                        .alpha(if (lifted) 0f else 1f),
                                    iconSize,
                                    compact = true,
                                )
                            }
                        }
                    }
                }
                PageIndicator(
                    pages = pageCount,
                    current = pager.currentPage,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIMMED),
                )
            }
            if (draggedApp != null && active) {
                if (bounds != null) {
                    AppTile(
                        draggedApp,
                        dot = false,
                        iconSize = BlinkTheme.tokens.iconM,
                        onSurface = true,
                        modifier =
                            Modifier
                                .absoluteOffset {
                                    IntOffset(
                                        (drag.pointer.x - overlayOrigin.x - drag.grab.x).roundToInt(),
                                        (drag.pointer.y - overlayOrigin.y - drag.grab.y).roundToInt(),
                                    )
                                }.size(80.dp, 88.dp)
                                .graphicsLayer {
                                    scaleX = 1.08f
                                    scaleY = 1.08f
                                },
                    )
                }
            }
        }
    }
}

private val TILE_LABEL = 22.dp
private val TILE_PADDING = 14.dp
private val MIN_PAGE_ICON = 32.dp
private val PAGE_INDICATOR = 24.dp
private const val REORDER_HOVER_MS = 140L
