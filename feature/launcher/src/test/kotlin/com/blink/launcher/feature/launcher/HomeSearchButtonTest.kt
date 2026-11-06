package com.blink.launcher.feature.launcher

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blink.launcher.feature.launcher.home.HomeSearchButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class HomeSearchButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchHasAnAccessibleExplicitAction() {
        var searches = 0
        compose.setContent { HomeSearchButton(onSearch = { searches++ }) }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.runOnIdle { assertEquals(1, searches) }
    }
}
