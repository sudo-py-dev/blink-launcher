package com.blink.launcher.core.data

import androidx.room.Room
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.data.db.LaunchEventEntity
import com.blink.launcher.core.data.db.QueryChoiceEntity
import com.blink.launcher.core.data.training.LearningMaintenance
import com.blink.launcher.core.model.LearningLimits
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LearningRetentionTest {
    private val db =
        Room
            .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BlinkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val now = System.currentTimeMillis()

    @After fun close() = db.close()

    private fun event(
        index: Int,
        timestamp: Long = now - index,
    ) = LaunchEventEntity(appKey = "app$index/Main#0", source = "Search", timestamp = timestamp, timeToLaunchMs = null)

    private fun count(table: String): Int =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test fun aBulkImportKeepsNewestRowsRegardlessOfInputOrder() =
        runBlocking {
            db.launchEventDao().insertAll((0..LearningLimits.MAX_LAUNCH_ROWS).map { event(it) }, now)
            assertEquals(LearningLimits.MAX_LAUNCH_ROWS, count("launch_event"))
            val history = db.launchEventDao().historySince(0)
            assertEquals("app0/Main#0", history.last().appKey)
            assertTrue(history.none { it.appKey == "app${LearningLimits.MAX_LAUNCH_ROWS}/Main#0" })
        }

    @Test fun timeLimitAndCapacityAreBothAppliedInOnePrune() =
        runBlocking {
            val dao = db.launchEventDao()
            dao.insertRaw((0..5).map { event(it) } + event(99, now - LearningLimits.LAUNCH_KEEP_MS - 1))
            dao.prune(now, maxRows = 3)
            assertEquals(3, count("launch_event"))
            assertEquals(listOf("app2/Main#0", "app1/Main#0", "app0/Main#0"), dao.historySince(0).map { it.appKey })
        }

    @Test fun choiceCountersSaturateAndManualCorrectionsWeakenAlternatives() =
        runBlocking {
            val dao = db.queryChoiceDao()
            repeat(30) { dao.increment("מצל", "camera", now) }
            assertEquals(LearningLimits.MAX_CHOICE_COUNT, dao.get("מצל", "camera")?.count)
            dao.increment("מצל", "other", now)
            assertEquals(LearningLimits.MAX_CHOICE_COUNT - 1, dao.get("מצל", "camera")?.count)
            assertEquals(1, dao.get("מצל", "other")?.count)
        }

    @Test fun firstWriteTrimsAnOversizedLegacyChoiceTable() =
        runBlocking {
            val dao = db.queryChoiceDao()
            repeat(LearningLimits.MAX_CHOICE_ROWS + 4) { dao.upsert(QueryChoiceEntity("q$it", "app", 2, now - it - 1)) }
            dao.increment("new", "app", now)
            assertEquals(LearningLimits.MAX_CHOICE_ROWS, count("query_choice"))
            assertEquals(1, dao.get("new", "app")?.count)
        }

    @Test fun dailyCleanupDropsExpiredAndOversizedPayloadsAndClampsLegacyCounts() =
        runBlocking {
            val dao = db.queryChoiceDao()
            dao.upsert(QueryChoiceEntity("old", "app", 3, now - LearningLimits.CHOICE_KEEP_MS))
            dao.upsert(QueryChoiceEntity("x".repeat(500), "app", 3, now))
            dao.upsert(QueryChoiceEntity("מצלמה", "camera", Int.MAX_VALUE, now))
            db.launchEventDao().insertRaw(listOf(event(0).copy(appKey = "x".repeat(600))))
            LearningMaintenance(db).prune(now)
            assertEquals(0, count("launch_event"))
            assertEquals(1, count("query_choice"))
            assertEquals(
                LearningLimits.MAX_CHOICE_COUNT,
                dao
                    .all()
                    .first()
                    .single()
                    .count,
            )
        }
}
