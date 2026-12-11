package com.blink.launcher.feature.launcher.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.blink.launcher.core.model.Cell

/** Maps a root-coordinate pointer into a logical grid cell; column zero follows reading order. */
internal fun Rect.cellAt(
    point: Offset,
    columns: Int,
    rows: Int,
    page: Int,
    rtl: Boolean,
): Cell? {
    if (width <= 0 || height <= 0 || columns <= 0 || rows <= 0 || !contains(point)) return null
    val column = ((point.x - left) / width * columns).toInt().coerceIn(0, columns - 1)
    val row = ((point.y - top) / height * rows).toInt().coerceIn(0, rows - 1)
    return Cell(page, if (rtl) columns - 1 - column else column, row)
}

/** Insertion position in a horizontal row, including an empty row and either layout direction. */
internal fun Rect.insertionIndexAt(
    point: Offset,
    count: Int,
    rtl: Boolean,
): Int {
    if (count <= 0 || width <= 0) return 0
    val fraction = ((point.x - left) / width).coerceIn(0f, 1f)
    return ((if (rtl) 1f - fraction else fraction) * count).toInt().coerceIn(0, count)
}

/** Keep the current cell through small boundary jitters, but release it when leaving this grid/page. */
internal fun Rect.stickyCellAt(
    point: Offset,
    columns: Int,
    rows: Int,
    page: Int,
    rtl: Boolean,
    previous: Cell?,
): Cell? {
    val candidate = cellAt(point, columns, rows, page, rtl) ?: return null
    if (previous == null || previous.page != page || previous.x !in 0 until columns || previous.y !in 0 until rows) return candidate
    val cellWidth = width / columns
    val cellHeight = height / rows
    val column = if (rtl) columns - 1 - previous.x else previous.x
    val tolerance = 0.22f
    val sticky =
        Rect(
            left + (column - tolerance) * cellWidth,
            top + (previous.y - tolerance) * cellHeight,
            left + (column + 1 + tolerance) * cellWidth,
            top + (previous.y + 1 + tolerance) * cellHeight,
        )
    return if (sticky.contains(point)) previous else candidate
}
