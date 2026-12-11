package com.blink.launcher.core.data.backup

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.room.withTransaction
import com.blink.launcher.core.data.db.AppOverrideEntity
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.data.db.OverrideDao
import com.blink.launcher.core.data.db.SlotPinEntity
import com.blink.launcher.core.data.db.WorkspaceDao
import com.blink.launcher.core.data.db.WorkspaceItemEntity
import com.blink.launcher.core.data.dock.DockConfig
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.Cell
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.GridOccupancy
import com.blink.launcher.core.prediction.SLOT_COUNT
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Everything about the layout; never the launch log or the learned model. */
@Serializable
data class BlinkBackup(
    val version: Int = 1,
    val settings: BlinkSettings,
    val dock: DockConfig,
    /** Widgets are left out: their ids belong to this install. */
    val workspace: List<WorkspaceItemEntity>,
    val overrides: List<AppOverrideEntity>,
    val pins: List<SlotPinEntity>,
) {
    internal fun hasValidLayout(): Boolean {
        if (version != 1 || workspace.size > MAX_WORKSPACE_ITEMS || overrides.size > MAX_APP_KEYS || pins.size > SLOT_COUNT) {
            return false
        }
        val dockKeys = dock.keys.orEmpty()
        if (!validKeys(dockKeys, DockRepository.MAX_SLOTS) || !validKeys(settings.drawerOrder, MAX_APP_KEYS)) return false
        if (!validKeys(overrides.map { it.appKey }, MAX_APP_KEYS) || overrides.any { (it.customLabel?.length ?: 0) > MAX_LABEL }) {
            return false
        }
        if (pins.any { it.slot !in 0 until SLOT_COUNT } || pins.distinctBy { it.slot }.size != pins.size) return false
        if (!pins.all { validPinTarget(it.appKey) }) return false

        val folders = workspace.filter { it.type == WorkspaceItemEntity.TYPE_FOLDER }.mapTo(hashSetOf()) { it.id }
        val ids = hashSetOf<Long>()
        val occupied = hashSetOf<Triple<Int, Int, Int>>()
        val grid = settings.gridPreset
        return workspace.all { item ->
            item.id in 1..MAX_ROW_ID && ids.add(item.id) && item.page in 0 until MAX_HOME_PAGES &&
                item.spanX == 1 && item.spanY == 1 && item.appWidgetId == null &&
                (item.title?.length ?: 0) <= MAX_LABEL && validItem(item) &&
                if (item.container == WorkspaceItemEntity.DESKTOP) {
                    item.cellX in 0 until grid.columns && item.cellY in 0 until grid.rows &&
                        occupied.add(Triple(item.page, item.cellX, item.cellY))
                } else {
                    item.type == WorkspaceItemEntity.TYPE_APP && item.container in folders && item.rank in 0 until MAX_WORKSPACE_ITEMS
                }
        }
    }

    private fun validItem(item: WorkspaceItemEntity): Boolean =
        when (item.type) {
            WorkspaceItemEntity.TYPE_APP -> {
                item.appKey?.let(::validAppKey) == true
            }

            WorkspaceItemEntity.TYPE_FOLDER -> {
                item.container == WorkspaceItemEntity.DESKTOP
            }

            WorkspaceItemEntity.TYPE_SHORTCUT -> {
                (item.shortcutPackage?.length ?: 0) in 1..MAX_KEY_LENGTH && (item.shortcutId?.length ?: 0) in 1..MAX_KEY_LENGTH &&
                    item.userSerial?.let { it >= 0 } == true
            }

            else -> {
                false
            }
        }

    private fun validPinTarget(value: String): Boolean {
        if (value.length > MAX_KEY_LENGTH) return false
        if (value.startsWith("s:")) {
            val key = value.removePrefix("s:")
            val serial = key.substringAfterLast('#', "").toLongOrNull()
            val appAndShortcut = key.substringBeforeLast('#')
            return serial != null && serial >= 0 && appAndShortcut.substringBefore(':').isNotBlank() &&
                appAndShortcut.substringAfter(':', "").isNotBlank()
        }
        if (value.startsWith("c:")) {
            val actionAndLookup = value.removePrefix("c:")
            return ContactAction.entries.any { it.name == actionAndLookup.substringBefore(':') } &&
                actionAndLookup.substringAfter(':', "").isNotBlank()
        }
        return validAppKey(value)
    }

    private fun validKeys(
        keys: List<String>,
        maxCount: Int,
    ): Boolean = keys.size <= maxCount && keys.toSet().size == keys.size && keys.all(::validAppKey)

    private fun validAppKey(value: String): Boolean =
        value.length <= MAX_KEY_LENGTH &&
            AppKey.unflatten(value)?.let { it.className.isNotBlank() && it.userSerial >= 0 } == true

    private companion object {
        const val MAX_ROW_ID = Long.MAX_VALUE / 2
        const val MAX_HOME_PAGES = 128
        const val MAX_WORKSPACE_ITEMS = 4_096
        const val MAX_APP_KEYS = 4_096
        const val MAX_KEY_LENGTH = 512
        const val MAX_LABEL = 512
    }
}

/** Backup and restore of the layout to a file the user picks (Storage Access Framework). */
@Singleton
class BackupRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val db: BlinkDatabase,
        private val workspace: WorkspaceDao,
        private val overrides: OverrideDao,
        private val settings: DataStore<BlinkSettings>,
        private val dock: DataStore<DockConfig>,
    ) {
        suspend fun export(uri: Uri): Boolean =
            withContext(Dispatchers.IO) {
                val backup =
                    BlinkBackup(
                        settings = settings.data.first(),
                        dock = dock.data.first(),
                        workspace = workspace.all().filter { it.type != WorkspaceItemEntity.TYPE_WIDGET },
                        overrides = overrides.allOverrides(),
                        pins = overrides.allPins(),
                    )
                systemCall(false) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: return@systemCall false
                    stream.use {
                        it.write(json.encodeToString(BlinkBackup.serializer(), backup).encodeToByteArray())
                    }
                    true
                }
            }

        /** Replaces the layout with the file's. False when the file is not a Blink backup. */
        suspend fun import(uri: Uri): Boolean =
            withContext(Dispatchers.IO) {
                val text =
                    systemCall(null) {
                        context.contentResolver.openInputStream(uri)?.use {
                            val bytes = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var count = it.read(buffer)
                            while (count != -1) {
                                require(bytes.size() + count <= MAX_BACKUP_BYTES) { "Backup is too large" }
                                bytes.write(buffer, 0, count)
                                count = it.read(buffer)
                            }
                            bytes.toByteArray().decodeToString()
                        }
                    }
                val backup =
                    text?.let { runCatching { json.decodeFromString(BlinkBackup.serializer(), it) }.getOrNull() }
                        ?: return@withContext false
                if (!backup.hasValidLayout()) return@withContext false
                val restored =
                    systemCall(false) {
                        db.withTransaction {
                            val retained = retainedWidgets(backup, workspace.all()) ?: return@withTransaction false
                            workspace.deleteAll()
                            workspace.insertAll(backup.workspace + retained)
                            overrides.clearOverrides()
                            overrides.insertOverrides(backup.overrides)
                            overrides.clearPins()
                            overrides.insertPins(backup.pins)
                            true
                        }
                    }
                if (!restored) return@withContext false
                // A file controls layout, not this device's onboarding, call or speech consent.
                settings.updateData { current ->
                    backup.settings.copy(
                        onboardingDone = current.onboardingDone,
                        directCalls = current.directCalls,
                        deviceSpeech = current.deviceSpeech,
                    )
                }
                dock.updateData { backup.dock }
                true
            }

        /** Widget ids stay with this install; move retained widgets away from restored app cells. */
        private fun retainedWidgets(
            backup: BlinkBackup,
            current: List<WorkspaceItemEntity>,
        ): List<WorkspaceItemEntity>? {
            val grid = backup.settings.gridPreset
            val importedIds = backup.workspace.mapTo(hashSetOf()) { it.id }
            val occupied =
                backup.workspace
                    .filter { it.container == WorkspaceItemEntity.DESKTOP }
                    .mapTo(mutableListOf()) { Cell(it.page, it.cellX, it.cellY) }
            val retained = mutableListOf<WorkspaceItemEntity>()
            for (widget in current.filter { it.type == WorkspaceItemEntity.TYPE_WIDGET }) {
                val spanX = widget.spanX.coerceIn(1, grid.columns)
                val spanY = widget.spanY.coerceIn(1, grid.rows)
                val original = Cell(widget.page, widget.cellX, widget.cellY, spanX, spanY)
                val cell =
                    original.takeIf { GridOccupancy.isFree(it, occupied, grid.columns, grid.rows) }
                        ?: GridOccupancy.firstFree(occupied, spanX, spanY, grid.columns, grid.rows, widget.page)
                        ?: return null
                occupied += cell
                retained +=
                    widget.copy(
                        id = if (widget.id in importedIds) 0 else widget.id,
                        page = cell.page,
                        cellX = cell.x,
                        cellY = cell.y,
                        spanX = spanX,
                        spanY = spanY,
                    )
            }
            return retained
        }

        private companion object {
            const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
            val json =
                Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                    prettyPrint = true
                }
        }
    }
