package com.blink.launcher.core.data.db

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One launch from any Blink surface. Training data for prediction and the time-to-launch metric. */
@Entity(tableName = "launch_event", indices = [Index("appKey"), Index("timestamp")])
data class LaunchEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appKey: String,
    val source: String,
    /** Wall-clock epoch millis (time-of-day features need wall time). */
    val timestamp: Long,
    /** Millis from "home visible" to the launch intent; null when home was never marked visible. */
    val timeToLaunchMs: Long?,
    @ColumnInfo(defaultValue = "0") val headset: Boolean = false,
    @ColumnInfo(defaultValue = "0") val charging: Boolean = false,
)

/** "Typed [typed], then opened [appKey]" — [count] times. Lets search learn your picks. */
@Entity(tableName = "query_choice", primaryKeys = ["typed", "appKey"])
data class QueryChoiceEntity(
    val typed: String,
    val appKey: String,
    val count: Int,
    val lastUsed: Long,
)

data class HistoryRow(
    val appKey: String,
    val timestamp: Long,
    val headset: Boolean,
    val charging: Boolean,
)

data class StatsRow(
    val appKey: String,
    val source: String,
    val timestamp: Long,
    val timeToLaunchMs: Long?,
)

data class AppLaunchCount(
    val appKey: String,
    val count: Int,
)

@Dao
interface LaunchEventDao {
    @Insert
    suspend fun insert(event: LaunchEventEntity)

    @Query("SELECT appKey, COUNT(*) AS count FROM launch_event WHERE timestamp >= :since GROUP BY appKey")
    fun countsSince(since: Long): Flow<List<AppLaunchCount>>

    @Query("SELECT appKey, timestamp, headset, charging FROM launch_event WHERE timestamp >= :since ORDER BY timestamp")
    suspend fun historySince(since: Long): List<HistoryRow>

    @Query(
        "SELECT appKey, source, timestamp, timeToLaunchMs FROM launch_event WHERE timestamp >= :since ORDER BY timestamp",
    )
    suspend fun statsSince(since: Long): List<StatsRow>

    @Insert
    suspend fun insertAll(events: List<LaunchEventEntity>)

    @Query("DELETE FROM launch_event WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM launch_event WHERE appKey = :appKey")
    suspend fun deleteForApp(appKey: String)

    @Query("DELETE FROM launch_event")
    suspend fun clear()
}

@Dao
interface QueryChoiceDao {
    @Query("SELECT * FROM query_choice WHERE typed = :typed AND appKey = :appKey")
    suspend fun get(
        typed: String,
        appKey: String,
    ): QueryChoiceEntity?

    @Upsert
    suspend fun upsert(choice: QueryChoiceEntity)

    @Transaction
    suspend fun increment(
        typed: String,
        appKey: String,
        now: Long,
    ) {
        val count = get(typed, appKey)?.count ?: 0
        upsert(QueryChoiceEntity(typed, appKey, count + 1, now))
    }

    @Query("SELECT * FROM query_choice")
    fun all(): Flow<List<QueryChoiceEntity>>

    @Query("DELETE FROM query_choice")
    suspend fun clear()
}

@Database(
    entities = [
        LaunchEventEntity::class,
        QueryChoiceEntity::class,
        WorkspaceItemEntity::class,
        AppOverrideEntity::class,
        SlotPinEntity::class,
        ContactPrefEntity::class,
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class BlinkDatabase : RoomDatabase() {
    abstract fun launchEventDao(): LaunchEventDao

    abstract fun queryChoiceDao(): QueryChoiceDao

    abstract fun workspaceDao(): WorkspaceDao

    abstract fun overrideDao(): OverrideDao

    abstract fun contactPrefDao(): ContactPrefDao
}
