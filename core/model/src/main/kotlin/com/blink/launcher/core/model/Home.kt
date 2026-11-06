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
}
