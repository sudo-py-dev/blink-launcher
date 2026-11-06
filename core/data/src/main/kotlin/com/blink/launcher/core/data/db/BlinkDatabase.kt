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
import com.blink.launcher.core.model.LearningLimits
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
    suspend fun insertRaw(events: List<LaunchEventEntity>)

    @Transaction
    suspend fun insert(event: LaunchEventEntity) = insertAll(listOf(event))

    @Query(
        "SELECT appKey, COUNT(*) AS count FROM (SELECT appKey FROM launch_event WHERE timestamp >= :since " +
            "ORDER BY timestamp DESC, id DESC LIMIT ${LearningLimits.MAX_LAUNCH_ROWS}) GROUP BY appKey",
    )
    fun countsSince(since: Long): Flow<List<AppLaunchCount>>

    @Query(
        "SELECT appKey, timestamp, headset, charging FROM (SELECT id, appKey, timestamp, headset, charging " +
            "FROM launch_event WHERE timestamp >= :since ORDER BY timestamp DESC, id DESC LIMIT " +
            "${LearningLimits.MAX_LAUNCH_ROWS}) ORDER BY timestamp, id",
    )
    suspend fun historySince(since: Long): List<HistoryRow>

    @Query(
        "SELECT appKey, source, timestamp, timeToLaunchMs FROM (SELECT id, appKey, source, timestamp, " +
            "timeToLaunchMs FROM launch_event WHERE timestamp >= :since ORDER BY timestamp DESC, id DESC LIMIT " +
            "${LearningLimits.MAX_LAUNCH_ROWS}) ORDER BY timestamp, id",
    )
    suspend fun statsSince(since: Long): List<StatsRow>

    @Transaction
    suspend fun insertAll(
        events: List<LaunchEventEntity>,
        now: Long = System.currentTimeMillis(),
    ) {
        val valid =
            events
                .filter {
                    LearningLimits.validKey(it.appKey) && LearningLimits.validSource(it.source) &&
                        it.timestamp >= now - LearningLimits.LAUNCH_KEEP_MS && it.timestamp <= now
                }.sortedByDescending { it.timestamp }
                .take(LearningLimits.MAX_LAUNCH_ROWS)
        if (valid.isNotEmpty()) insertRaw(valid)
        prune(now)
    }

    @Query(
        "DELETE FROM launch_event WHERE id IN (SELECT id FROM launch_event ORDER BY timestamp DESC, id DESC " +
            "LIMIT -1 OFFSET :maxRows)",
    )
    suspend fun trimToNewest(maxRows: Int)

    @Query(
        "DELETE FROM launch_event WHERE length(CAST(appKey AS BLOB)) > :keyBytes OR length(CAST(source AS " +
            "BLOB)) > :sourceBytes OR timestamp > :now",
    )
    suspend fun deleteInvalid(
        keyBytes: Int,
        sourceBytes: Int,
        now: Long,
    )

    @Transaction
    suspend fun prune(
        now: Long,
        maxRows: Int = LearningLimits.MAX_LAUNCH_ROWS,
    ) {
        deleteOlderThan(now - LearningLimits.LAUNCH_KEEP_MS)
        trimToNewest(maxRows)
    }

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
        if (!LearningLimits.validQuery(typed) || !LearningLimits.validKey(appKey)) return
        val previous = get(typed, appKey)
        val count = previous?.let { LearningLimits.evidence(it.count, it.lastUsed, now) } ?: 0
        weakenAlternatives(typed, appKey)
        upsert(QueryChoiceEntity(typed, appKey, (count + 1).coerceAtMost(LearningLimits.MAX_CHOICE_COUNT), now))
        prune(now)
    }

    @Query("SELECT * FROM query_choice ORDER BY lastUsed DESC, typed, appKey LIMIT ${LearningLimits.MAX_CHOICE_ROWS}")
    fun all(): Flow<List<QueryChoiceEntity>>

    @Query("UPDATE query_choice SET count = MAX(0, count - 1) WHERE typed = :typed AND appKey != :appKey")
    suspend fun weakenAlternatives(
        typed: String,
        appKey: String,
    )

    @Query(
        "DELETE FROM query_choice WHERE lastUsed <= :before OR lastUsed > :now OR count <= 0 OR length(typed) " +
            "> :queryChars OR length(CAST(typed AS BLOB)) > :queryBytes OR length(CAST(appKey AS BLOB)) > " +
            ":keyBytes",
    )
    suspend fun deleteExpiredOrInvalid(
        before: Long,
        now: Long,
        queryChars: Int,
        queryBytes: Int,
        keyBytes: Int,
    )

    @Query(
        "DELETE FROM query_choice WHERE rowid IN (SELECT rowid FROM query_choice ORDER BY lastUsed DESC, " +
            "count DESC, typed, appKey LIMIT -1 OFFSET :maxRows)",
    )
    suspend fun trimToNewest(maxRows: Int)

    @Query("UPDATE query_choice SET count = :maximum WHERE count > :maximum")
    suspend fun clampCounts(maximum: Int)

    @Transaction
    suspend fun prune(
        now: Long,
        maxRows: Int = LearningLimits.MAX_CHOICE_ROWS,
    ) {
        deleteExpiredOrInvalid(
            now - LearningLimits.CHOICE_KEEP_MS,
            now,
            LearningLimits.MAX_QUERY_CHARS,
            LearningLimits.MAX_QUERY_BYTES,
            LearningLimits.MAX_KEY_BYTES,
        )
        trimToNewest(maxRows)
        clampCounts(LearningLimits.MAX_CHOICE_COUNT)
    }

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
