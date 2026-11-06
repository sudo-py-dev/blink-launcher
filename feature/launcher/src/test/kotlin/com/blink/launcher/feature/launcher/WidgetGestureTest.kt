package com.blink.launcher.feature.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.feature.launcher.home.itemGestures
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** A widget's own views take touches; Blink must still see a long press to lift it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class WidgetGestureTest {
    @get:Rule val compose = createComposeRule()

    private var longPresses = 0
    private var widgetClicks = 0

    private fun setUp() {
        compose.setContent {
            Box(
                Modifier.fillMaxSize().itemGestures(
                    key = 1,
                    onTap = {},
                    onLongPress = { longPresses++ },
                    onDrag = {},
                    onRelease = {},
                    observeFirst = true,
                ),
            ) {
                // Stands in for the hosted widget view, which consumes its touches.
                Box(Modifier.fillMaxSize().testTag("widget").clickable { widgetClicks++ })
            }
        }
    }

    @Test fun longPressLiftsTheWidget() {
        setUp()
        compose.onNodeWithTag("widget").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            up()
        }
        compose.runOnIdle {
            assertEquals(1, longPresses)
            assertEquals(0, widgetClicks)
        }
    }

    @Test fun tapStillReachesTheWidget() {
        setUp()
        compose.onNodeWithTag("widget").performTouchInput {
            down(center)
            advanceEventTime(50)
            up()
        }
        compose.runOnIdle {
            assertEquals(0, longPresses)
            assertEquals(1, widgetClicks)
        }
    }
}
