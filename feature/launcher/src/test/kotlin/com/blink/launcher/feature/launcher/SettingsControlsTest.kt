package com.blink.launcher.feature.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.model.AutoOpen
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.settings.SettingsCategory
import com.blink.launcher.feature.launcher.settings.SettingsContent
import com.blink.launcher.feature.launcher.settings.SettingsLayout
import com.blink.launcher.feature.launcher.settings.SettingsStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "en-w411dp-h891dp")
class SettingsControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchControlsUpdateTheSelectedPreference() {
        var settings by mutableStateOf(BlinkSettings())
        compose.setContent {
            BlinkTheme {
                SettingsContent(SettingsCategory.Search, {}, {}, settings, emptyList(), SettingsStatus(), { settings = it(settings) }, {})
            }
        }
        // A dropdown: open it from the row, then pick from the list.
        compose.onNodeWithText("Open while typing").performClick()
        compose.onNodeWithText("Off").performClick()
        compose.runOnIdle { assertEquals(AutoOpen.Off, settings.autoOpen) }
    }

    @Test fun drawerControlsLiveUnderHome() {
        var settings by mutableStateOf(BlinkSettings())
        compose.setContent {
            BlinkTheme {
                SettingsContent(SettingsCategory.Home, {}, {}, settings, emptyList(), SettingsStatus(), { settings = it(settings) }, {})
            }
        }
        compose.onNodeWithText("Transparent app drawer").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertFalse(settings.drawerTransparent) }
        compose.onNodeWithText("Open keyboard").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertFalse(settings.keyboardOnOpen) }
        compose.onNodeWithText("Suggested apps").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertFalse(settings.drawerSuggestions) }
    }

    @Test fun navigationRemainsAvailableWhileChangingSections() {
        var category by mutableStateOf(SettingsCategory.Launch)
        compose.setContent {
            BlinkTheme {
                SettingsLayout(category, { category = it }, {}) {}
            }
        }
        compose.onNodeWithText("Search").performClick()
        compose.runOnIdle { assertEquals(SettingsCategory.Search, category) }
        compose.onNodeWithText("Launch").performClick()
        compose.runOnIdle { assertEquals(SettingsCategory.Launch, category) }
    }
}
