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
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.system.systemCall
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
)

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
                db.withTransaction {
                    val widgets = workspace.all().filter { it.type == WorkspaceItemEntity.TYPE_WIDGET }
                    workspace.deleteAll()
                    workspace.insertAll(backup.workspace + widgets)
                    overrides.clearOverrides()
                    overrides.insertOverrides(backup.overrides)
                    overrides.clearPins()
                    overrides.insertPins(backup.pins)
                }
                // Keep onboarding state of this install.
                settings.updateData { current -> backup.settings.copy(onboardingDone = current.onboardingDone) }
                dock.updateData { backup.dock }
                true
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
