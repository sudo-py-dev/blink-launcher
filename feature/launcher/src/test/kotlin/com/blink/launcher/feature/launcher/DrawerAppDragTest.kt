package com.blink.launcher.feature.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.feature.launcher.drawer.DrawerAppDrag
import com.blink.launcher.feature.launcher.drawer.LocalDrawerAppDrag
import com.blink.launcher.feature.launcher.drawer.drawerAppGestures
import com.blink.launcher.feature.launcher.home.DragState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DrawerAppDragTest {
    @get:Rule val compose = createComposeRule()
    private val drag = DragState()
    private var drops = 0
    private var menus = 0
    private var launches = 0

    private fun setUp(
        revealHome: (Offset) -> Boolean = { true },
        fromDock: Boolean = false,
        expectedHome: Boolean = true,
    ) {
        compose.setContent {
            CompositionLocalProvider(
                LocalDrawerAppDrag provides
                    DrawerAppDrag(drag, revealHome = revealHome, fromDock = fromDock) {
                        assertEquals(expectedHome, drag.fromDrawer)
                        assertEquals(fromDock, drag.fromDock)
                        drops++
                        drag.clear()
                    },
            ) {
                Box(
                    Modifier.fillMaxSize().testTag("app").drawerAppGestures(
                        App(AppKey("example", "example.Main", 0), "Example", false),
                        onTap = { launches++ },
                        onMenu = { menus++ },
                    ),
                )
            }
        }
    }

    @Test fun holdAndDragDropsWithoutLaunchingOrOpeningMenu() {
        setUp()
        compose.onNodeWithTag("app").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(70f, 100f))
            up()
        }
        compose.runOnIdle {
            assertEquals(1, drops)
            assertEquals(0, launches)
            assertEquals(0, menus)
            assertNull(drag.item)
        }
    }

    @Test fun drawerReorderKeepsDrawerVisible() {
        setUp(revealHome = { false }, expectedHome = false)
        compose.onNodeWithTag("app").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(70f, 100f))
            up()
        }
        compose.runOnIdle {
            assertEquals(1, drops)
            assertEquals(0, menus)
            assertNull(drag.item)
        }
    }

    @Test fun dockDragPreservesSourceUntilDropAndClearsItAfterwards() {
        setUp(fromDock = true)
        compose.onNodeWithTag("app").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(70f, -100f))
            up()
        }
        compose.runOnIdle {
            assertEquals(1, drops)
            assertEquals(false, drag.fromDock)
        }
    }

    @Test fun stationaryHoldKeepsAppMenu() {
        setUp()
        compose.onNodeWithTag("app").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            up()
        }
        compose.runOnIdle {
            assertEquals(1, menus)
            assertEquals(0, drops)
            assertNull(drag.item)
        }
    }

    @Test fun cancelledDragNeverDrops() {
        setUp()
        compose.onNodeWithTag("app").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(70f, 100f))
            cancel()
        }
        compose.runOnIdle {
            assertEquals(0, drops)
            assertNull(drag.item)
        }
    }
}
