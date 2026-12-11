package com.blink.launcher.feature.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.common.BlinkMotion
import com.blink.launcher.feature.launcher.common.LocalIconCache
import com.blink.launcher.feature.launcher.common.homeReturnZoom
import com.blink.launcher.feature.launcher.common.sharedAxisByDepth
import com.blink.launcher.feature.launcher.onboarding.OnboardingScreen
import com.blink.launcher.feature.launcher.settings.BugReportsScreen
import com.blink.launcher.feature.launcher.settings.SettingsScreen
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import com.blink.launcher.feature.launcher.settings.StatsScreen
import kotlinx.coroutines.flow.Flow

/** The surfaces: home (with drawer/search), settings and its sub-pages, onboarding. No navigation library. */
private enum class Surface { Home, Settings, Stats, BugReports }

@Composable
fun BlinkApp(
    homeEvents: Flow<HomeEvent>,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val current = settings ?: return
    var surface by rememberSaveable { mutableStateOf(Surface.Home) }
    // Settings → Edit home screen: go home and open edit mode once.
    var editHome by rememberSaveable { mutableStateOf(false) }
    // Preserve Settings when returning from a permission page; Home always returns to the launcher.
    // Settings opened from the drawer: going back reopens the drawer.
    var drawerOnReturn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(homeEvents) {
        homeEvents.collect { event ->
            surface = if (event == HomeEvent.OpenSettings) Surface.Settings else Surface.Home
            drawerOnReturn = false
        }
    }

    BlinkTheme(mode = current.themeMode, palette = current.palette) {
        val screen = if (!current.onboardingDone) Screen.Onboarding else surface.screen
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        // Each screen keeps its saved state (scroll, Settings tab) while another one is shown.
        val saved = rememberSaveableStateHolder()
        // Every screen draws real app icons, not only home: Settings lists apps too.
        CompositionLocalProvider(LocalIconCache provides settingsViewModel.icons) {
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.fillMaxSize().homeReturnZoom(),
                transitionSpec = {
                    if (initialState == Screen.Onboarding) {
                        BlinkMotion.fadeThrough()
                    } else {
                        sharedAxisByDepth(rtl) { it.depth }
                    }
                },
                label = "surface",
            ) { target ->
                saved.SaveableStateProvider(target.name) {
                    when (target) {
                        Screen.Onboarding -> {
                            OnboardingScreen(settingsViewModel)
                        }

                        Screen.Settings -> {
                            SettingsScreen(
                                settingsViewModel,
                                onBack = { surface = Surface.Home },
                                onOpenStats = { surface = Surface.Stats },
                                onOpenBugReports = { surface = Surface.BugReports },
                                onEditHome = {
                                    drawerOnReturn = false
                                    editHome = true
                                    surface = Surface.Home
                                },
                            )
                        }

                        Screen.Stats -> {
                            StatsScreen(settingsViewModel) { surface = Surface.Settings }
                        }

                        Screen.BugReports -> {
                            BugReportsScreen { surface = Surface.Settings }
                        }

                        Screen.Home -> {
                            LauncherRoute(
                                homeEvents = homeEvents,
                                onOpenSettings = { surface = Surface.Settings },
                                openEditMode = editHome,
                                onEditModeOpened = { editHome = false },
                                onOpenSettingsFromDrawer = {
                                    drawerOnReturn = true
                                    surface = Surface.Settings
                                },
                                // Only once Settings has closed, so the drawer opens as home slides back in.
                                reopenDrawer = drawerOnReturn && surface == Surface.Home,
                                onDrawerReopened = { drawerOnReturn = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What is on screen; [depth] orders them for the direction of the slide. */
private enum class Screen(
    val depth: Int,
) {
    Onboarding(0),
    Home(0),
    Settings(1),
    Stats(2),
    BugReports(2),
}

private val Surface.screen: Screen
    get() =
        when (this) {
            Surface.Home -> Screen.Home
            Surface.Settings -> Screen.Settings
            Surface.Stats -> Screen.Stats
            Surface.BugReports -> Screen.BugReports
        }
