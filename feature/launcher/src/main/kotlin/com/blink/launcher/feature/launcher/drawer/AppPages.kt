package com.blink.launcher.feature.launcher.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.IconOrder
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.DragPageNavigation
import com.blink.launcher.feature.launcher.common.PageIndicator
import com.blink.launcher.feature.launcher.common.cellAt
import com.blink.launcher.feature.launcher.home.DragState
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.roundToInt

/**
 * Pages start in A–Z order and remember manual rearrangements. Swipe left and right (mirrored in RTL), with
 * page dots. No letters or rail: you browse by page.
 */
@Composable
internal fun AppPages(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
    grid: AppsGrid,
) {
    val ordered =
        remember(sections, menu.state.drawerOrder) {
            val rank =
                menu.state.drawerOrder
                    .withIndex()
                    .associate { it.value to it.index }
            sections.flatMap { it.apps }.sortedBy { rank[it.key.flatten()] ?: Int.MAX_VALUE }
        }
    val pages = ordered.chunked(grid.columns * grid.rows)
    if (pages.isEmpty()) return
    val pager = rememberPagerState { pages.size }
    val parentBridge = LocalDrawerAppDrag.current
    val drag = parentBridge?.state ?: remember { DragState() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val latestApps by rememberUpdatedState(ordered)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    DragPageNavigation(drag, pager, bounds = { bounds }, enabled = { !drag.fromDrawer })
    val pageBridge =
        DrawerAppDrag(drag, revealHome = { point -> bounds?.let { point.y > it.bottom } == true }) {
            if (drag.fromDrawer) {
                parentBridge?.onDrop?.invoke()
            } else {
                val b = bounds
                val app = (drag.item as? HomeItem.AppItem)?.app
                if (b != null && app != null && b.contains(drag.pointer)) {
                    val cell = b.cellAt(drag.pointer, grid.columns, grid.rows, pager.currentPage, rtl)
                    val index = cell?.let { it.page * grid.columns * grid.rows + it.y * grid.columns + it.x }
                    val keys = index?.let { IconOrder.place(latestApps.map { it.key.flatten() }, app.key.flatten(), it) }
                    if (keys != null) menu.onAction(DrawerAction.Reorder(keys))
                }
                drag.clear()
            }
        }
    val retainedPages = if (drag.item == null) 0 else pages.size - 1
    CompositionLocalProvider(LocalDrawerAppDrag provides pageBridge) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pager,
                    // Keep the original pointer handler mounted until release, even across pages.
                    beyondViewportPageCount = retainedPages,
                    userScrollEnabled = drag.item == null,
                    modifier = Modifier.weight(1f).onGloballyPositioned { bounds = it.boundsInRoot() },
                    key = { it },
                ) { page ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = BlinkTheme.tokens.spaceS)) {
                        // Icons shrink to fit the row, so the name under each one always shows, whatever
                        // the grid size and screen height.
                        val iconSize = (maxHeight / grid.rows - TILE_LABEL - TILE_PADDING).coerceIn(MIN_PAGE_ICON, BlinkTheme.tokens.iconM)
                        Column(Modifier.fillMaxSize()) {
                            pages[page].chunked(grid.columns).forEach { row ->
                                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    row.forEach { app ->
                                        key(app.key) {
                                            AppGridTile(app, menu, Modifier.weight(1f), iconSize, compact = true)
                                        }
                                    }
                                    repeat(grid.columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            // Keep rows the same height on a short last page.
                            repeat(grid.rows - (pages[page].size + grid.columns - 1) / grid.columns) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                PageIndicator(
                    pages = pages.size,
                    current = pager.currentPage,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIMMED),
                )
            }
            val app = (drag.item as? HomeItem.AppItem)?.app
            if (app != null && drag.moved && !drag.fromDrawer) {
                val b = bounds
                if (b != null) {
                    AppIcon(
                        app.key,
                        BlinkTheme.tokens.iconM,
                        Modifier.absoluteOffset {
                            IntOffset(
                                (drag.pointer.x - b.left - drag.grab.x).roundToInt(),
                                (drag.pointer.y - b.top - drag.grab.y).roundToInt(),
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Space a page tile needs besides its icon: the one-line name and padding. */
private val TILE_LABEL = 22.dp
private val TILE_PADDING = 14.dp
private val MIN_PAGE_ICON = 32.dp
