package com.blink.launcher.core.model

/** Grid size presets; there is no free grid editor. */
enum class GridPreset(
    val columns: Int,
    val rows: Int,
) {
    Comfortable(4, 5),
    Standard(5, 6),
    Dense(6, 7),
}

enum class IconShape { Circle, Squircle, RoundedSquare }

/**
 * Built-in icon styles, drawn by Blink on every phone (no icon pack needed). Themed, Pastel and Dark
 * use the app's monochrome layer (Android 13+) or, without one, the silhouette of its foreground.
 */
enum class IconLook { Original, Themed, Pastel, Dark, Grayscale }

/** Position on a home page. Folder children have no cell of their own. */
data class Cell(
    val page: Int,
    val x: Int,
    val y: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
) {
    fun overlaps(other: Cell): Boolean =
        page == other.page &&
            x < other.x + other.spanX &&
            other.x < x + spanX &&
            y < other.y + other.spanY &&
            other.y < y + spanY

    fun contains(
        cx: Int,
        cy: Int,
    ): Boolean = cx in x until x + spanX && cy in y until y + spanY
}

data class ShortcutKey(
    val packageName: String,
    val id: String,
    val userSerial: Long,
) {
    fun flatten(): String = "$packageName:$id#$userSerial"
}

/** A deep link an app publishes ("New chat", "Navigate home"). */
data class AppShortcut(
    val key: ShortcutKey,
    val shortLabel: String,
    val longLabel: String?,
    val appKey: AppKey?,
)

/** Something placed on home. */
sealed interface HomeItem {
    val id: Long
    val cell: Cell

    data class AppItem(
        override val id: Long,
        override val cell: Cell,
        val app: App,
    ) : HomeItem

    data class Folder(
        override val id: Long,
        override val cell: Cell,
        val title: String,
        val apps: List<FolderEntry>,
    ) : HomeItem

    data class Widget(
        override val id: Long,
        override val cell: Cell,
        val appWidgetId: Int,
        val provider: String,
    ) : HomeItem

    data class Shortcut(
        override val id: Long,
        override val cell: Cell,
        val shortcut: AppShortcut,
    ) : HomeItem
}

data class FolderEntry(
    val id: Long,
    val app: App,
)

/** A widget an installed app offers, as the picker lists it. */
data class WidgetProvider(
    val provider: String,
    val userSerial: Long,
    val label: String,
    val appLabel: String,
    val packageName: String,
    val spanX: Int,
    val spanY: Int,
    val resizable: Boolean,
)

data class ProfileState(
    val userSerial: Long,
    val isWork: Boolean,
    /** Paused work profile, or locked private space. */
    val paused: Boolean,
    val isPrivate: Boolean = false,
)

/** Pure grid arithmetic shared by placement, drag and resize. */
object GridOccupancy {
    fun fits(
        target: Cell,
        columns: Int,
        rows: Int,
    ): Boolean = target.x >= 0 && target.y >= 0 && target.x + target.spanX <= columns && target.y + target.spanY <= rows

    fun isFree(
        target: Cell,
        occupied: Collection<Cell>,
        columns: Int,
        rows: Int,
    ): Boolean = fits(target, columns, rows) && occupied.none { it.overlaps(target) }

    /** First free spot scanning rows top to bottom, starting from [fromPage]; may return a new page. */
    fun firstFree(
        occupied: Collection<Cell>,
        spanX: Int,
        spanY: Int,
        columns: Int,
        rows: Int,
        fromPage: Int = 0,
        maxPages: Int = 32,
    ): Cell? {
        if (spanX > columns || spanY > rows) return null
        for (page in fromPage until fromPage + maxPages) {
            for (y in 0..rows - spanY) {
                for (x in 0..columns - spanX) {
                    val c = Cell(page, x, y, spanX, spanY)
                    if (occupied.none { it.overlaps(c) }) return c
                }
            }
        }
        return null
    }

    /**
     * Makes room for [target] on its page by pushing the items in the way aside, the way modern
     * launchers do while you drag. [others] are the page's other items (not the dragged one).
     * Returns the new cells of the items that move (empty when [target] is already free), or null
     * when there is no room or a multi-cell item (a widget) is in the way.
     *
     * A single cell shifts the row of icons between it and the nearest free cell one step, in
     * reading order, so icons flow around the finger. A bigger item sends each icon it covers to
     * the nearest free cell.
     */
    fun reflow(
        others: Map<Long, Cell>,
        target: Cell,
        columns: Int,
        rows: Int,
    ): Map<Long, Cell>? {
        if (!fits(target, columns, rows)) return null
        val page = others.filterValues { it.page == target.page }
        val blockers = page.filterValues { it.overlaps(target) }
        if (blockers.isEmpty()) return emptyMap()
        if (blockers.values.any { it.spanX != 1 || it.spanY != 1 }) return null
        val fixed = page.values.filter { it.spanX != 1 || it.spanY != 1 }
        return if (target.spanX == 1 && target.spanY == 1) {
            shiftChain(page, fixed, target, columns, rows)
        } else {
            scatter(page, blockers, fixed, target, columns, rows)
        }
    }

    private fun shiftChain(
        page: Map<Long, Cell>,
        fixed: List<Cell>,
        target: Cell,
        columns: Int,
        rows: Int,
    ): Map<Long, Cell>? {
        val slots = mutableListOf<Cell>()
        for (y in 0 until rows) {
            for (x in 0 until columns) {
                val c = Cell(target.page, x, y)
                if (fixed.none { it.overlaps(c) }) slots += c
            }
        }
        val occupant = arrayOfNulls<Long>(slots.size)
        page.forEach { (id, cell) ->
            if (cell.spanX == 1 && cell.spanY == 1) {
                val i = slots.indexOfFirst { it.x == cell.x && it.y == cell.y }
                if (i >= 0) occupant[i] = id
            }
        }
        val t = slots.indexOfFirst { it.x == target.x && it.y == target.y }
        if (t < 0) return null
        // Nearest free slot in reading order; on a tie, push forward.
        var free = -1
        for (d in 1 until slots.size) {
            if (t + d < slots.size && occupant[t + d] == null) {
                free = t + d
                break
            }
            if (t - d >= 0 && occupant[t - d] == null) {
                free = t - d
                break
            }
        }
        if (free < 0) return null
        val moved = mutableMapOf<Long, Cell>()
        if (free > t) {
            for (i in t until free) occupant[i]?.let { moved[it] = slots[i + 1] }
        } else {
            for (i in free + 1..t) occupant[i]?.let { moved[it] = slots[i - 1] }
        }
        return moved
    }

    private fun scatter(
        page: Map<Long, Cell>,
        blockers: Map<Long, Cell>,
        fixed: List<Cell>,
        target: Cell,
        columns: Int,
        rows: Int,
    ): Map<Long, Cell>? {
        val taken = (page.values.filter { c -> blockers.values.none { it == c } } + fixed + target).toMutableList()
        val moved = mutableMapOf<Long, Cell>()
        for ((id, from) in blockers) {
            var best: Cell? = null
            var bestDist = Int.MAX_VALUE
            for (y in 0 until rows) {
                for (x in 0 until columns) {
                    val c = Cell(target.page, x, y)
                    if (taken.any { it.overlaps(c) }) continue
                    val d = kotlin.math.abs(x - from.x) + kotlin.math.abs(y - from.y)
                    if (d < bestDist) {
                        bestDist = d
                        best = c
                    }
                }
            }
            val cell = best ?: return null
            taken += cell
            moved[id] = cell
        }
        return moved
    }
}
