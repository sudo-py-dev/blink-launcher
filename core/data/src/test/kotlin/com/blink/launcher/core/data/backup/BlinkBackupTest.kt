package com.blink.launcher.core.data.backup

import com.blink.launcher.core.data.db.AppOverrideEntity
import com.blink.launcher.core.data.db.SlotPinEntity
import com.blink.launcher.core.data.db.WorkspaceItemEntity
import com.blink.launcher.core.data.dock.DockConfig
import com.blink.launcher.core.data.settings.BlinkSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlinkBackupTest {
    private val camera = "com.example.camera/Main#0"
    private val folder = WorkspaceItemEntity(id = 1, type = WorkspaceItemEntity.TYPE_FOLDER, title = "Utilities")
    private val app = WorkspaceItemEntity(id = 2, type = WorkspaceItemEntity.TYPE_APP, container = folder.id, appKey = camera)
    private val backup =
        BlinkBackup(
            settings = BlinkSettings(),
            dock = DockConfig(listOf(camera)),
            workspace = listOf(folder, app),
            overrides = listOf(AppOverrideEntity(camera)),
            pins = listOf(SlotPinEntity(0, camera)),
        )

    @Test fun acceptsLayoutWithFolderAndDock() {
        assertTrue(backup.hasValidLayout())
    }

    @Test fun acceptsPinnedShortcutsAndContacts() {
        val pins = listOf(SlotPinEntity(0, "s:com.example.maps:navigate#0"), SlotPinEntity(1, "c:Call:contact-key"))
        assertTrue(backup.copy(pins = pins).hasValidLayout())
    }

    @Test fun rejectsUnsupportedVersionAndInvalidReferences() {
        assertFalse(backup.copy(version = 2).hasValidLayout())
        assertFalse(backup.copy(workspace = listOf(app)).hasValidLayout())
        assertFalse(backup.copy(workspace = listOf(folder, app.copy(id = folder.id))).hasValidLayout())
    }

    @Test fun rejectsInvalidHomeGeometryAndWidgetIds() {
        val desktop = app.copy(container = WorkspaceItemEntity.DESKTOP)
        assertFalse(backup.copy(workspace = listOf(folder, desktop)).hasValidLayout())
        assertFalse(backup.copy(workspace = listOf(desktop.copy(page = -1))).hasValidLayout())
        assertFalse(backup.copy(workspace = listOf(desktop.copy(appWidgetId = 1))).hasValidLayout())
    }

    @Test fun rejectsInvalidDockAndArcSlots() {
        assertFalse(backup.copy(dock = DockConfig(listOf(camera, camera))).hasValidLayout())
        assertFalse(backup.copy(pins = listOf(SlotPinEntity(-1, camera))).hasValidLayout())
    }
}
