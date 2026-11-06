package com.blink.launcher.feature.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.feature.launcher.arc.ArcGeometry
import com.blink.launcher.feature.launcher.arc.ArcGestureState
import com.blink.launcher.feature.launcher.arc.ArcResult
import com.blink.launcher.feature.launcher.arc.ArcSnapshot
import com.blink.launcher.feature.launcher.arc.blinkGesture
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Press, hold, glide, release on a real pointer-input pipeline. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ArcGestureTest {
    @get:Rule val compose = createComposeRule()

    private val slots =
        (0..4).map { SlotTarget.AppTarget(App(AppKey("p$it", "M", 0), "App$it", isWorkProfile = false)) }.toImmutableList()

    private fun results(): MutableList<ArcResult> {
        val out = mutableListOf<ArcResult>()
        compose.setContent {
            val density = LocalDensity.current
            val g = with(density) { ArcGeometry(ArcGeometry.Radius.toPx(), ArcGeometry.SlotSize.toPx() / 2, ArcGeometry.MinGlide.toPx()) }
            val state = remember { ArcGestureState() }
            Box(
                Modifier.fillMaxSize().testTag("home").blinkGesture(
                    state = state,
                    geometry = { g },
                    mirrored = false,
                    view = LocalView.current,
                    holdMillis = 120,
                    enabled = { true },
                    blocked = { false },
                    snapshot = { ArcSnapshot(slots, emptySet()) },
                    onResult = { out += it },
                ),
            )
        }
        return out
    }

    @Test fun holdStillThenReleaseOpensHomeOptions() {
        val out = results()
        compose.onNodeWithTag("home").performTouchInput {
            down(center)
            advanceEventTime(1_200)
            moveBy(Offset(1f, 0f))
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf<ArcResult>(ArcResult.HomeOptions), out)
    }

    @Test fun holdAndGlideUpOpensTheTopApp() {
        val out = results()
        compose.onNodeWithTag("home").performTouchInput {
            down(center)
            advanceEventTime(300)
            moveBy(Offset(0f, -40f))
            moveBy(Offset(0f, -200f))
            up()
        }
        compose.waitForIdle()
        val result = out.single()
        assertTrue(result is ArcResult.Slot && result.target == slots[0], "got $out")
    }

    @Test fun shortHoldAndReleaseCancels() {
        val out = results()
        compose.onNodeWithTag("home").performTouchInput {
            down(center)
            advanceEventTime(300)
            moveBy(Offset(1f, 0f))
            up()
        }
        compose.waitForIdle()
        assertNull(out.firstOrNull())
    }
}
