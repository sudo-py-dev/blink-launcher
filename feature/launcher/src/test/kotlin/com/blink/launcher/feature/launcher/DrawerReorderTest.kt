package com.blink.launcher.feature.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.ScriptIndex
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.drawer.DrawerAction
import com.blink.launcher.feature.launcher.drawer.DrawerScreen
import com.blink.launcher.feature.launcher.drawer.DrawerSection
import com.blink.launcher.feature.launcher.drawer.DrawerUiState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DrawerReorderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longPressMenuRequestsUninstallForSelectedApp() {
        val app = App(AppKey("one", "one.Main", 0), "Alpha", false)
        val actions = mutableListOf<DrawerAction>()
        mount(persistentListOf(app), LayoutDirection.Ltr, actions)
        compose.onNodeWithText("Alpha").performTouchInput { longClick() }
        compose.onNodeWithText("Uninstall").performClick()
        compose.runOnIdle {
            assertEquals(app, actions.filterIsInstance<DrawerAction.Uninstall>().single().app)
            assertEquals(0, actions.filterIsInstance<DrawerAction.Hide>().size)
        }
    }

    @Test fun reorderPageInLtr() = reorder(LayoutDirection.Ltr)

    @Test fun reorderPageInRtl() = reorder(LayoutDirection.Rtl)

    private fun reorder(direction: LayoutDirection) {
        val apps =
            persistentListOf(
                App(AppKey("one", "one.Main", 0), "Alpha", false),
                App(AppKey("two", "two.Main", 0), "Beta", false),
            )
        val actions = mutableListOf<DrawerAction>()
        mount(apps, direction, actions)
        val from =
            compose
                .onNodeWithText("Alpha")
                .fetchSemanticsNode()
                .boundsInRoot.center
        val to =
            compose
                .onNodeWithText("Beta")
                .fetchSemanticsNode()
                .boundsInRoot.center
        compose.onNodeWithText("Alpha").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(to.x - from.x, to.y - from.y))
            up()
        }
        compose.runOnIdle {
            val reorder = actions.filterIsInstance<DrawerAction.Reorder>().single()
            assertEquals(listOf(apps[1].key.flatten(), apps[0].key.flatten()), reorder.keys)
        }
    }

    @Test fun holdingAtEdgeMovesIconToNextDrawerPage() = moveAcrossPages(LayoutDirection.Ltr)

    @Test fun holdingAtEdgeMovesIconToNextDrawerPageInRtl() = moveAcrossPages(LayoutDirection.Rtl)

    private fun moveAcrossPages(direction: LayoutDirection) {
        // At this test viewport, the chosen 4 × 6 grid has room for 24 apps on page one.
        val apps =
            (0..24)
                .map { i ->
                    App(AppKey("app$i", "app$i.Main", 0), "App$i", false)
                }.toImmutableList()
        val actions = mutableListOf<DrawerAction>()
        mount(apps, direction, actions)
        val start =
            compose
                .onNodeWithText("App0")
                .fetchSemanticsNode()
                .boundsInRoot.center
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput {
            down(start)
            advanceEventTime(1_000)
            moveTo(Offset(if (direction == LayoutDirection.Rtl) root.left + 2f else root.right - 2f, start.y))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput {
            moveTo(start)
            up()
        }
        compose.runOnIdle {
            val reorder = actions.filterIsInstance<DrawerAction.Reorder>().single()
            assertEquals(apps[0].key.flatten(), reorder.keys.last())
            assertEquals(apps.size, reorder.keys.distinct().size)
        }
    }

    private fun mount(
        apps: ImmutableList<App>,
        direction: LayoutDirection,
        actions: MutableList<DrawerAction>,
    ) {
        compose.setContent {
            BlinkTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    DrawerScreen(
                        state =
                            DrawerUiState(
                                sections = persistentListOf(DrawerSection(ScriptIndex.Latin("A"), apps)),
                                layout = DrawerLayout.Pages,
                                grid = AppsGrid.G4x6,
                                showSuggestions = false,
                                keyboardOnOpen = false,
                            ),
                        query = "",
                        onQueryChange = {},
                        focusRequester = remember { FocusRequester() },
                        onAction = { actions += it },
                        handleModifier = Modifier,
                    )
                }
            }
        }
    }
}
