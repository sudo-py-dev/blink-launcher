package com.blink.launcher.core.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * One home item, Launcher3-style: a single table for apps, folders, widgets and shortcuts.
 * [container] is [DESKTOP] or the id of the folder holding the item (ordered by [rank]).
 */
@Serializable
@Entity(tableName = "workspace_item", indices = [Index("container")])
data class WorkspaceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val container: Long = DESKTOP,
    val page: Int = 0,
    val cellX: Int = 0,
    val cellY: Int = 0,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val rank: Int = 0,
    val appKey: String? = null,
    val title: String? = null,
    val appWidgetId: Int? = null,
    val provider: String? = null,
    val userSerial: Long? = null,
    val shortcutPackage: String? = null,
    val shortcutId: String? = null,
) {
    companion object {
        const val DESKTOP = -1L
        const val TYPE_APP = "app"
        const val TYPE_FOLDER = "folder"
        const val TYPE_WIDGET = "widget"
        const val TYPE_SHORTCUT = "shortcut"
    }
}

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspace_item ORDER BY container, rank")
    fun observeAll(): Flow<List<WorkspaceItemEntity>>

    @Query("SELECT * FROM workspace_item")
    suspend fun all(): List<WorkspaceItemEntity>

    @Query("SELECT * FROM workspace_item WHERE id = :id")
    suspend fun get(id: Long): WorkspaceItemEntity?

    @Query("SELECT * FROM workspace_item WHERE container = :container ORDER BY rank")
    suspend fun children(container: Long): List<WorkspaceItemEntity>

    @Insert
    suspend fun insert(item: WorkspaceItemEntity): Long

    @Update
    suspend fun update(item: WorkspaceItemEntity)

    @Query("DELETE FROM workspace_item WHERE id = :id OR container = :id")
    suspend fun deleteWithChildren(id: Long)

    @Query("DELETE FROM workspace_item WHERE type = 'app' AND appKey = :appKey")
    suspend fun deleteApp(appKey: String)

    @Query("SELECT appWidgetId FROM workspace_item WHERE type = 'widget' AND appWidgetId IS NOT NULL")
    suspend fun widgetIds(): List<Int>

    @Delete
    suspend fun delete(items: List<WorkspaceItemEntity>)

    @Query("DELETE FROM workspace_item")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(items: List<WorkspaceItemEntity>)
}

/** Per-app choices: hidden, renamed, never suggested. */
@Serializable
@Entity(tableName = "app_override")
data class AppOverrideEntity(
    @PrimaryKey val appKey: String,
    val hidden: Boolean = false,
    val customLabel: String? = null,
    val neverSuggest: Boolean = false,
)

/** An app pinned to an arc slot; pinned slots never move. */
@Serializable
@Entity(tableName = "slot_pin")
data class SlotPinEntity(
    @PrimaryKey val slot: Int,
    val appKey: String,
)

@Dao
interface OverrideDao {
    @Query("SELECT * FROM app_override")
    fun observeOverrides(): Flow<List<AppOverrideEntity>>

    @Query("SELECT * FROM app_override WHERE appKey = :appKey")
    suspend fun get(appKey: String): AppOverrideEntity?

    @Upsert
    suspend fun upsert(entity: AppOverrideEntity)

    @Query("SELECT * FROM slot_pin")
    fun observePins(): Flow<List<SlotPinEntity>>

    @Upsert
    suspend fun pin(entity: SlotPinEntity)

    @Query("DELETE FROM slot_pin WHERE slot = :slot OR appKey = :appKey")
    suspend fun unpin(
        slot: Int,
        appKey: String,
    )

    @Query("SELECT * FROM app_override")
    suspend fun allOverrides(): List<AppOverrideEntity>

    @Query("SELECT * FROM slot_pin")
    suspend fun allPins(): List<SlotPinEntity>

    @Query("DELETE FROM app_override")
    suspend fun clearOverrides()

    @Query("DELETE FROM slot_pin")
    suspend fun clearPins()

    @Insert
    suspend fun insertOverrides(rows: List<AppOverrideEntity>)

    @Insert
    suspend fun insertPins(rows: List<SlotPinEntity>)
}

/** The last action used for a contact, so tapping the row repeats it. */
@Entity(tableName = "contact_pref")
data class ContactPrefEntity(
    @PrimaryKey val lookupKey: String,
    val lastAction: String,
)

@Dao
interface ContactPrefDao {
    @Query("SELECT * FROM contact_pref")
    fun observeAll(): Flow<List<ContactPrefEntity>>

    @Upsert
    suspend fun upsert(entity: ContactPrefEntity)
}
