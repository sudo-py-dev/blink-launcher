package com.blink.launcher.feature.launcher.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/**
 * The voice card as the phone's assistant, over whatever app is open: listens on every new
 * [request], and calls [onClosed] when the command ran or was dismissed (a tap outside dismisses).
 */
@Composable
fun AssistantScreen(
    request: Int,
    onOpenSettings: () -> Unit,
    onClosed: () -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val mic = rememberVoiceMic(onOpenSettings = onOpenSettings)
    LaunchedEffect(request) { mic.start() }
    LaunchedEffect(mic) {
        snapshotFlow { mic.visible }.drop(1).first { !it }
        onClosed()
    }
    BlinkTheme(mode = settings?.themeMode ?: ThemeMode.System, palette = settings?.palette ?: Palette.Google) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { mic.dismiss() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.navigationBarsPadding().padding(bottom = 24.dp)) {
                VoiceMicButton(mic)
                VoiceMicPopup(mic)
            }
        }
    }
}

private const val SCRIM = 0.32f
