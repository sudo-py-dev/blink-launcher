package com.blink.launcher.core.data.training

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.model.LearningLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Prunes logical learning data first; reclaims disk space only when the idle daily job benefits. */
@Singleton
class LearningMaintenance
    @Inject
    constructor(
        private val database: BlinkDatabase,
    ) {
        suspend fun prune(now: Long = System.currentTimeMillis()) {
            database.withTransaction {
                database.launchEventDao().apply {
                    deleteInvalid(LearningLimits.MAX_KEY_BYTES, LearningLimits.MAX_SOURCE_BYTES, now)
                    prune(now)
                }
                database.queryChoiceDao().prune(now)
            }
        }

        /** Avoid daily full-file rewrites: require at least 1 MiB and 25% reclaimable pages. */
        suspend fun compactIfUseful(): Boolean =
            withContext(Dispatchers.IO) {
                val db = database.openHelper.writableDatabase

                fun pragma(name: String): Long = db.query("PRAGMA $name").use { if (it.moveToFirst()) it.getLong(0) else 0L }
                val pages = pragma("page_count")
                val free = pragma("freelist_count")
                val bytes = free * pragma("page_size")
                if (pages == 0L || free < pages / 4 || bytes < MIN_RECLAIM_BYTES) return@withContext false
                try {
                    // Neither checkpoint nor VACUUM belongs inside a Room transaction.
                    val busy = db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() && it.getInt(0) != 0 }
                    if (busy) return@withContext false
                    db.execSQL("VACUUM")
                    true
                } catch (_: SQLiteException) {
                    // A foreground reader can win the race. Pruned pages remain reusable until next day.
                    false
                }
            }

        private companion object {
            const val MIN_RECLAIM_BYTES = 1024L * 1024
        }
    }
