package com.blink.launcher.feature.launcher.voice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.settings.SettingsViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/**
 * The phone's assistant, over whatever app is open: a panel that rises from the bottom edge, with
 * a voice wave in place of a mic button. It listens on every new [request] once [ready], and calls [onClosed]
 * when the command ran or was dismissed (a tap outside or the X dismisses).
 */
@Composable
fun AssistantScreen(
    request: Int,
    ready: Boolean,
    onOpenSettings: () -> Unit,
    onClosed: () -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val mic = rememberVoiceMic(onOpenSettings = onOpenSettings)
    // On a locked phone, listening starts once it is unlocked.
    LaunchedEffect(request, ready) { if (ready) mic.start() }
    LaunchedEffect(mic) {
        snapshotFlow { mic.visible }.drop(1).first { !it }
        onClosed()
    }
    // Slides up once, on the first frame; the panel then only grows or shrinks with its content.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    BlinkTheme(mode = settings?.themeMode ?: ThemeMode.System, palette = settings?.palette ?: Palette.Blink) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { mic.dismiss() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = shown,
                enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 500f)) { it } + fadeIn(),
            ) {
                AssistantPanel(mic)
            }
        }
    }
}

/** The panel: the voice wave, what is heard or answered, then yes/no or the matches to tap. */
@Composable
private fun AssistantPanel(controller: VoiceMicController) {
    val state by controller.vm.state.collectAsStateWithLifecycle()
    val text = voiceFeedbackText(controller, state)
    val idle = !controller.listening && !state.busy && state.confirm == null && state.choices.isEmpty()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        modifier =
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                // Taps on the panel must not reach the scrim, which dismisses.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VoiceWave(
                    listening = controller.listening,
                    working = state.busy,
                    level = controller.level,
                    onClick = controller::toggle,
                    label = stringResource(if (controller.listening) R.string.voice_stop else R.string.voice_speak_again),
                )
                Box(Modifier.weight(1f))
                IconButton(onClick = controller::dismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.voice_close))
                }
            }
            AnimatedContent(
                targetState = text.orEmpty(),
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "assistant-text",
                modifier = Modifier.padding(end = 12.dp),
            ) { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.headlineSmall,
                    color =
                        if (controller.listening && controller.heard.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                )
            }
            AnimatedVisibility(visible = idle && controller.error != null, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    stringResource(R.string.voice_tap_to_speak),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            AnimatedVisibility(
                visible = state.confirm != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(end = 12.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = controller::dismiss, enabled = !state.busy) { Text(stringResource(R.string.voice_no)) }
                    Button(onClick = controller::confirm, enabled = !state.busy) { Text(stringResource(R.string.voice_yes)) }
                }
            }
            if (state.choices.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    state.choices.forEach { choice -> ChoiceRow(choice, enabled = !state.busy) { controller.vm.choose(choice) } }
                }
            }
        }
    }
}

/**
 * Four dots in the theme's colours: they rise with the voice while listening, ripple while
 * working, and rest when idle. Tapping stops listening early, or listens again.
 */
@Composable
private fun VoiceWave(
    listening: Boolean,
    working: Boolean,
    level: Float,
    onClick: () -> Unit,
    label: String,
) {
    val colors =
        listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.primary,
        )
    val voice by animateFloatAsState(if (listening) level.coerceIn(0f, 1f) else 0f, spring(stiffness = 700f), label = "wave-level")
    // Still dots need no frames: the wave only runs while listening or working.
    val phase = if (listening || working) wavePhase() else 0f
    Row(
        Modifier
            .height(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            ).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        colors.forEachIndexed { i, color ->
            // Each dot is offset in phase, so the motion travels across the row.
            val wave = (kotlin.math.sin((phase - i * 0.18f) * 2 * Math.PI).toFloat() + 1f) / 2f
            val stretch =
                when {
                    listening -> 1f + voice * (1.6f + i % 2 * 0.8f) + wave * 0.25f
                    working -> 1f + wave * 0.9f
                    else -> 1f
                }
            Box(
                Modifier
                    .width(DOT)
                    .height(DOT)
                    .graphicsLayer {
                        scaleY = stretch
                        alpha = if (listening || working) 1f else 0.55f
                    }.background(color, CircleShape),
            )
        }
    }
}

@Composable
private fun wavePhase(): Float {
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WAVE_MS), RepeatMode.Restart),
        label = "wave-phase",
    )
    return phase
}

private val DOT = 10.dp
private const val WAVE_MS = 1_100
private const val SCRIM = 0.32f
