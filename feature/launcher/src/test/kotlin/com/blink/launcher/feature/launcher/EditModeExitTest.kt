package com.blink.launcher.feature.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.feature.launcher.home.HitRegistry
import com.blink.launcher.feature.launcher.home.tapEmptyToExit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** Edit mode closes on a tap on empty space, not on a tap on an item. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EditModeExitTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyTapExitsItemTapDoesNot() {
        var exits = 0
        val hits = HitRegistry().apply { put("app", Rect(0f, 0f, 100f, 100f)) }
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("home").tapEmptyToExit(enabled = true, hits = hits) { exits++ })
        }
        compose.onNodeWithTag("home").performTouchInput { click(Offset(50f, 50f)) }
        compose.runOnIdle { assertEquals(0, exits) }
        compose.onNodeWithTag("home").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1, exits) }
    }
}
