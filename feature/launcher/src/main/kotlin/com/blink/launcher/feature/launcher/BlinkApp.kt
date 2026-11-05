package com.blink.launcher.feature.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.onboarding.OnboardingScreen
import com.blink.launcher.feature.launcher.settings.SettingsScreen
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import kotlinx.coroutines.flow.Flow

/** The three surfaces: home (with drawer/search), settings, onboarding. No navigation library. */
private enum class Surface { Home, Settings }

@Composable
fun BlinkApp(
    homeEvents: Flow<HomeEvent>,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val current = settings ?: return
    var surface by rememberSaveable { mutableStateOf(Surface.Home) }
    // Leaving Blink, or pressing Home on Settings, always comes back to home.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { surface = Surface.Home }
    LaunchedEffect(homeEvents) { homeEvents.collect { surface = Surface.Home } }

    BlinkTheme(mode = current.themeMode) {
        when {
            !current.onboardingDone -> OnboardingScreen(settingsViewModel)
            surface == Surface.Settings -> SettingsScreen(settingsViewModel) { surface = Surface.Home }
            else -> LauncherRoute(homeEvents = homeEvents, onOpenSettings = { surface = Surface.Settings })
        }
    }
}
