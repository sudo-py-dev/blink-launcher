package com.blink.launcher.core.data.workspace

import androidx.room.withTransaction
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.data.db.WorkspaceDao
import com.blink.launcher.core.data.db.WorkspaceItemEntity
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.DESKTOP
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_APP
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_FOLDER
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_SHORTCUT
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_WIDGET
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.FolderEntry
import com.blink.launcher.core.model.GridOccupancy
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.ShortcutKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Home pages: placement, moves, folders, widgets and pinned shortcuts. */
@Singleton
class WorkspaceRepository
    @Inject
    constructor(
        private val db: BlinkDatabase,
        private val dao: WorkspaceDao,
        private val apps: AppsRepository,
        private val settings: SettingsRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        init {
            scope.launch {
                apps.packageRemovals.collect { removed ->
                    db.withTransaction { removePackageItems(dao, removed.packageName, removed.userSerial) }
                }
            }
        }

        /** Items resolved against visible apps: hidden, paused or uninstalled apps do not show. */
        val items: Flow<ImmutableList<HomeItem>> =
            combine(dao.observeAll(), apps.apps) { rows, visible ->
                val byKey = visible.associateBy { it.key.flatten() }
                val children = rows.filter { it.container != DESKTOP }.groupBy { it.container }
                rows
                    .filter { it.container == DESKTOP }
                    .mapNotNull { row ->
                        val cell = Cell(row.page, row.cellX, row.cellY, row.spanX, row.spanY)
                        when (row.type) {
                            TYPE_APP -> {
                                row.appKey?.let(byKey::get)?.let { HomeItem.AppItem(row.id, cell, it) }
                            }

                            TYPE_FOLDER -> {
                                val entries =
                                    children[row.id].orEmpty().mapNotNull { c ->
                                        c.appKey?.let(byKey::get)?.let { FolderEntry(c.id, it) }
                                    }
                                HomeItem
                                    .Folder(
                                        row.id,
                                        cell,
                                        row.title.orEmpty(),
                                        entries,
                                    ).takeIf { entries.isNotEmpty() }
                            }

                            TYPE_WIDGET -> {
                                row.appWidgetId?.let { HomeItem.Widget(row.id, cell, it, row.provider.orEmpty()) }
                            }

                            TYPE_SHORTCUT -> {
                                shortcutOf(row, cell)
                            }

                            else -> {
                                null
                            }
                        }
                    }.toImmutableList()
            }.flowOn(Dispatchers.Default)

        /** Adds [key] to the first free cell from [page]. Returns false when it is already on home. */
        suspend fun addApp(
            key: AppKey,
            page: Int = 0,
        ): Boolean =
            db.withTransaction {
                val all = dao.all()
                if (all.any { it.type == TYPE_APP && it.appKey == key.flatten() }) return@withTransaction false
                val cell = freeCell(all, 1, 1, page) ?: return@withTransaction false
                dao.insert(WorkspaceItemEntity(type = TYPE_APP, appKey = key.flatten()).at(cell))
                true
            }

        /** Places a drawer app at the requested cell, pushing icons aside; a free cell if the page is full. */
        suspend fun addAppAt(
            key: AppKey,
            page: Int,
            x: Int,
            y: Int,
            relocateExisting: Boolean = false,
        ): Boolean =
            db.withTransaction {
                val all = dao.all()
                val existing = all.firstOrNull { it.type == TYPE_APP && it.appKey == key.flatten() }
                if (existing != null) {
                    return@withTransaction relocateExisting && move(existing.id, page, x, y)
                }
                // Only where it was dropped: falling back to another page hides it from the user.
                val requested = Cell(page, x, y)
                if (!makeRoom(requested, ignore = -1)) return@withTransaction false
                dao.insert(WorkspaceItemEntity(type = TYPE_APP, appKey = key.flatten()).at(requested))
                true
            }

        suspend fun addShortcut(
            shortcut: AppShortcut,
            page: Int = 0,
        ): Boolean =
            db.withTransaction {
                val all = dao.all()
                val cell = freeCell(all, 1, 1, page) ?: return@withTransaction false
                dao.insert(
                    WorkspaceItemEntity(
                        type = TYPE_SHORTCUT,
                        title = shortcut.shortLabel,
                        shortcutPackage = shortcut.key.packageName,
                        shortcutId = shortcut.key.id,
                        userSerial = shortcut.key.userSerial,
                        appKey = shortcut.appKey?.flatten(),
                    ).at(cell),
                )
                true
            }

        /** Null when there is no room for the widget's size. */
        suspend fun addWidget(
            appWidgetId: Int,
            provider: String,
            userSerial: Long,
            spanX: Int,
            spanY: Int,
            page: Int,
        ): Long? =
            db.withTransaction {
                val (cols, rows) = grid()
                val all = dao.all()
                val cell =
                    freeCell(all, spanX.coerceAtMost(cols), spanY.coerceAtMost(rows), page)
                        ?: return@withTransaction null
                dao.insert(
                    WorkspaceItemEntity(
                        type = TYPE_WIDGET,
                        appWidgetId = appWidgetId,
                        provider = provider,
                        userSerial = userSerial,
                    ).at(cell),
                )
            }

        /** Moves a desktop item; false when the target is outside the grid or occupied. */
        suspend fun move(
            id: Long,
            page: Int,
            x: Int,
            y: Int,
        ): Boolean =
            db.withTransaction {
                val item = dao.get(id) ?: return@withTransaction false
                val target = Cell(page, x, y, item.spanX, item.spanY)
                if (!makeRoom(target, ignore = id)) return@withTransaction false
                dao.update(item.copy(container = DESKTOP, rank = 0).at(target))
                true
            }

        /**
         * Pushes the icons at [target] aside (the same reflow the drag preview shows). False when
         * there is no room on that page.
         */
        private suspend fun makeRoom(
            target: Cell,
            ignore: Long,
        ): Boolean {
            val (cols, rows) = grid()
            val desktop = dao.all().filter { it.container == DESKTOP && it.id != ignore }
            val moves =
                GridOccupancy.reflow(desktop.associate { it.id to it.cell() }, target, cols, rows)
                    ?: return false
            val byId = desktop.associateBy { it.id }
            moves.forEach { (movedId, cell) -> byId[movedId]?.let { dao.update(it.at(cell)) } }
            return true
        }

        suspend fun resize(
            id: Long,
            spanX: Int,
            spanY: Int,
        ): Boolean =
            db.withTransaction {
                val item = dao.get(id) ?: return@withTransaction false
                val target = Cell(item.page, item.cellX, item.cellY, spanX, spanY)
                if (spanX < 1 || spanY < 1 || !isFree(target, ignore = id)) return@withTransaction false
                dao.update(item.at(target))
                true
            }

        /** Widget ids of the widgets placed on home. */
        suspend fun widgetIds(): List<Int> = dao.widgetIds()

        /** Removes the item (and a folder's contents). Returns the widget id to release, if any. */
        suspend fun remove(id: Long): Int? {
            val item = dao.get(id)
            dao.deleteWithChildren(id)
            return item?.appWidgetId
        }

        /**
         * Drops app [draggedId] onto [targetId]: onto an app it makes a folder, onto a folder it
         * joins it. False when the pair cannot combine.
         */
        suspend fun dropOnto(
            draggedId: Long,
            targetId: Long,
            newFolderTitle: String,
        ): Boolean =
            db.withTransaction {
                val dragged = dao.get(draggedId) ?: return@withTransaction false
                val target = dao.get(targetId) ?: return@withTransaction false
                if (dragged.type != TYPE_APP || draggedId == targetId) return@withTransaction false
                when (target.type) {
                    TYPE_FOLDER -> {
                        val rank = (dao.children(targetId).maxOfOrNull { it.rank } ?: -1) + 1
                        dao.update(dragged.copy(container = targetId, rank = rank))
                    }

                    TYPE_APP -> {
                        val folderId =
                            dao.insert(
                                WorkspaceItemEntity(
                                    type = TYPE_FOLDER,
                                    title = newFolderTitle,
                                    page = target.page,
                                    cellX = target.cellX,
                                    cellY = target.cellY,
                                ),
                            )
                        dao.update(target.copy(container = folderId, rank = 0))
                        dao.update(dragged.copy(container = folderId, rank = 1))
                    }

                    else -> {
                        return@withTransaction false
                    }
                }
                true
            }

        suspend fun renameFolder(
            id: Long,
            title: String,
        ) {
            dao.get(id)?.let { dao.update(it.copy(title = title.trim())) }
        }

        /** Takes an app out of its folder onto the folder's page; a folder left with one app dissolves. */
        suspend fun removeFromFolder(childId: Long) =
            db.withTransaction {
                val child = dao.get(childId) ?: return@withTransaction
                val folder = dao.get(child.container) ?: return@withTransaction
                val rest = dao.children(folder.id).filter { it.id != childId }
                if (rest.size <= 1) {
                    dao.deleteWithChildren(folder.id)
                    rest.firstOrNull()?.let {
                        dao.insert(
                            it.copy(id = 0, container = DESKTOP, rank = 0).at(folder.cell()),
                        )
                    }
                    val cell = freeCell(dao.all(), 1, 1, folder.page) ?: return@withTransaction
                    dao.insert(child.copy(id = 0, container = DESKTOP, rank = 0).at(cell))
                } else {
                    val cell = freeCell(dao.all(), 1, 1, folder.page) ?: return@withTransaction
                    dao.update(child.copy(container = DESKTOP, rank = 0).at(cell))
                }
            }

        /** After a grid preset change, moves items that no longer fit to the first free cells. */
        suspend fun reflow(preset: GridPreset) =
            db.withTransaction {
                val all = dao.all().filter { it.container == DESKTOP }
                val placed = ArrayList<Cell>()
                for (item in all.sortedWith(compareBy({ it.page }, { it.cellY }, { it.cellX }))) {
                    val cell = item.cell()
                    if (GridOccupancy.isFree(cell, placed, preset.columns, preset.rows)) {
                        placed += cell
                        continue
                    }
                    val spanX = item.spanX.coerceAtMost(preset.columns)
                    val spanY = item.spanY.coerceAtMost(preset.rows)
                    val free =
                        GridOccupancy.firstFree(placed, spanX, spanY, preset.columns, preset.rows, item.page)
                            ?: continue
                    placed += free
                    dao.update(item.at(free))
                }
            }

        private suspend fun grid(): Pair<Int, Int> {
            val preset = settings.settings.first().gridPreset
            return preset.columns to preset.rows
        }

        private suspend fun freeCell(
            all: List<WorkspaceItemEntity>,
            spanX: Int,
            spanY: Int,
            page: Int,
        ): Cell? {
            val (cols, rows) = grid()
            val occupied = all.filter { it.container == DESKTOP }.map { it.cell() }
            return GridOccupancy.firstFree(occupied, spanX, spanY, cols, rows, page)
                ?: GridOccupancy.firstFree(occupied, spanX, spanY, cols, rows, 0)
        }

        private suspend fun isFree(
            target: Cell,
            ignore: Long,
        ): Boolean {
            val (cols, rows) = grid()
            val occupied = dao.all().filter { it.container == DESKTOP && it.id != ignore }.map { it.cell() }
            return GridOccupancy.isFree(target, occupied, cols, rows)
        }

        private fun shortcutOf(
            row: WorkspaceItemEntity,
            cell: Cell,
        ): HomeItem.Shortcut? {
            val pkg = row.shortcutPackage ?: return null
            val id = row.shortcutId ?: return null
            val serial = row.userSerial ?: return null
            val shortcut =
                AppShortcut(ShortcutKey(pkg, id, serial), row.title.orEmpty(), null, row.appKey?.let(AppKey::unflatten))
            return HomeItem.Shortcut(row.id, cell, shortcut)
        }
    }

/**
 * Takes an uninstalled package's apps and pinned shortcuts off home for one profile, so they do
 * not hold invisible cells. A folder left with one app turns back into that app at the folder's
 * cell; an emptied folder goes. Run inside a transaction.
 */
internal suspend fun removePackageItems(
    dao: WorkspaceDao,
    packageName: String,
    userSerial: Long,
) {
    val all = dao.all()
    val gone =
        all.filter { item ->
            when (item.type) {
                TYPE_APP -> {
                    item.appKey?.let(AppKey::unflatten)?.let { it.packageName == packageName && it.userSerial == userSerial } == true
                }

                TYPE_SHORTCUT -> {
                    item.shortcutPackage == packageName && item.userSerial == userSerial
                }

                else -> {
                    false
                }
            }
        }
    if (gone.isEmpty()) return
    dao.delete(gone)
    val goneIds = gone.mapTo(hashSetOf()) { it.id }
    val folders = all.filter { it.type == TYPE_FOLDER && gone.any { child -> child.container == it.id } }
    for (folder in folders) {
        val rest = all.filter { it.container == folder.id && it.id !in goneIds }
        when (rest.size) {
            0 -> {
                dao.deleteWithChildren(folder.id)
            }

            1 -> {
                dao.deleteWithChildren(folder.id)
                dao.insert(rest.single().copy(id = 0, container = DESKTOP, rank = 0).at(folder.cell()))
            }

            else -> {
                Unit
            }
        }
    }
}

private fun WorkspaceItemEntity.cell() = Cell(page, cellX, cellY, spanX, spanY)

private fun WorkspaceItemEntity.at(cell: Cell) =
    copy(page = cell.page, cellX = cell.x, cellY = cell.y, spanX = cell.spanX, spanY = cell.spanY)
