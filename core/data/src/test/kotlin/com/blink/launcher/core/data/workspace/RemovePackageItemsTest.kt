package com.blink.launcher.core.data.workspace

import androidx.room.Room
import com.blink.launcher.core.data.db.BlinkDatabase
import com.blink.launcher.core.data.db.WorkspaceItemEntity
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.DESKTOP
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_APP
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_FOLDER
import com.blink.launcher.core.data.db.WorkspaceItemEntity.Companion.TYPE_SHORTCUT
import com.blink.launcher.core.model.AppKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovePackageItemsTest {
    private val db =
        Room
            .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BlinkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val dao = db.workspaceDao()

    @After fun close() = db.close()

    private fun app(
        pkg: String,
        serial: Long = 0,
        container: Long = DESKTOP,
        x: Int = 0,
    ) = WorkspaceItemEntity(type = TYPE_APP, appKey = AppKey(pkg, "$pkg.Main", serial).flatten(), container = container, cellX = x)

    private suspend fun keysOnHome() =
        dao.all().map { item ->
            when (item.type) {
                TYPE_APP -> AppKey.unflatten(item.appKey!!)!!.let { "${it.packageName}#${it.userSerial}@${item.container}" }
                else -> item.type
            }
        }

    @Test fun uninstalledAppAndItsShortcutsLeaveOnlyThatProfile() =
        runBlocking {
            dao.insert(app("gone", x = 0))
            dao.insert(app("gone", serial = 10, x = 1)) // Same app in the work profile: still installed there.
            dao.insert(app("kept", x = 2))
            dao.insert(WorkspaceItemEntity(type = TYPE_SHORTCUT, shortcutPackage = "gone", shortcutId = "new", userSerial = 0, cellX = 3))
            removePackageItems(dao, "gone", 0)
            assertEquals(setOf("gone#10@-1", "kept#0@-1"), keysOnHome().toSet())
        }

    @Test fun folderLeftWithOneAppBecomesThatAppInItsCell() =
        runBlocking {
            val folder = dao.insert(WorkspaceItemEntity(type = TYPE_FOLDER, title = "Chat", page = 1, cellX = 2, cellY = 3))
            dao.insert(app("gone", container = folder))
            dao.insert(app("kept", container = folder))
            removePackageItems(dao, "gone", 0)
            val left = dao.all().single()
            assertEquals(TYPE_APP, left.type)
            assertEquals(DESKTOP, left.container)
            assertEquals(Triple(1, 2, 3), Triple(left.page, left.cellX, left.cellY))
        }

    @Test fun emptiedFolderIsRemovedAndFullerFoldersStay() =
        runBlocking {
            val emptied = dao.insert(WorkspaceItemEntity(type = TYPE_FOLDER, title = "A"))
            dao.insert(app("gone", container = emptied))
            val full = dao.insert(WorkspaceItemEntity(type = TYPE_FOLDER, title = "B", cellX = 1))
            listOf("gone", "a", "b").forEach { dao.insert(app(it, container = full)) }
            removePackageItems(dao, "gone", 0)
            assertEquals(listOf(full), dao.all().filter { it.type == TYPE_FOLDER }.map { it.id })
            assertEquals(2, dao.children(full).size)
        }
}
