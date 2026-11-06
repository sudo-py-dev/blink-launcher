package com.blink.launcher.feature.launcher.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.feature.launcher.R
import kotlinx.coroutines.delay

/**
 * One tap, one command: listen, then act at once. Nothing is shown unless there is something
 * to say (what was heard, a short problem) or a real choice (several people or apps match).
 */
@Stable
class VoiceMicController internal constructor(
    private val context: Context,
    internal val vm: VoiceViewModel,
) {
    var listening by mutableStateOf(false)
        private set
    var heard by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    internal var error by mutableStateOf<Int?>(null)

    /** False once the user closes the card or the command is done. */
    internal var visible by mutableStateOf(false)
    internal var askMicrophone: () -> Unit = {}

    internal val speech =
        SpeechInput(
            context,
            onListening = { listening = it },
            onText = { text, final ->
                heard = text
                if (final) vm.run(text)
            },
            reportError = { error = it },
            onLevel = { level = it },
        )

    /** Tap: start listening, or stop and use what was heard so far. */
    fun toggle() = if (listening) speech.stop() else start()

    fun start() {
        error = null
        heard = ""
        vm.reset()
        visible = true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            listen()
        } else {
            askMicrophone()
        }
    }

    internal fun listen() {
        val deviceSpeech = vm.deviceSpeech.value == true
        val hebrew =
            context.resources.configuration.locales[0]
                .language in listOf("he", "iw")
        speech.start(if (hebrew) "he-IL" else "en-US", deviceSpeech)
    }

    fun dismiss() {
        speech.cancel()
        vm.reset()
        heard = ""
        error = null
        visible = false
    }
}

@Composable
fun rememberVoiceMic(
    onOpenSettings: () -> Unit,
    vm: VoiceViewModel = hiltViewModel(),
): VoiceMicController {
    val context = LocalContext.current
    val controller = remember(vm) { VoiceMicController(context.applicationContext, vm) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Collected so the speech-provider preference is loaded before the first tap.
    vm.deviceSpeech.collectAsStateWithLifecycle()
    val microphone =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) controller.listen() else controller.error = R.string.voice_mic_denied
        }
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::contactsPermission)
    controller.askMicrophone = { microphone.launch(Manifest.permission.RECORD_AUDIO) }

    LaunchedEffect(state.finished, state.launcherSettings, state.needsContacts) {
        when {
            state.launcherSettings -> {
                controller.dismiss()
                onOpenSettings()
            }

            state.finished -> {
                controller.dismiss()
            }

            state.needsContacts -> {
                contacts.launch(Manifest.permission.READ_CONTACTS)
            }
        }
    }
    // A note with nothing to choose fades by itself; choices wait for a tap.
    val note = controller.error ?: state.message
    LaunchedEffect(note, state.choices, controller.listening, state.busy) {
        if (note != null && state.choices.isEmpty() && !controller.listening && !state.busy) {
            delay(NOTE_MS)
            controller.dismiss()
        }
    }
    DisposableEffect(controller) { onDispose { controller.speech.destroy() } }
    return controller
}

/** Round mic, the same size and style as the search button next to it. */
@Composable
fun VoiceMicButton(
    controller: VoiceMicController,
    modifier: Modifier = Modifier,
) {
    val pulse by animateFloatAsState(
        if (controller.listening) 1f + controller.level * 0.18f else 1f,
        spring(stiffness = 600f),
        label = "mic-pulse",
    )
    val label = stringResource(if (controller.listening) R.string.voice_stop else R.string.voice_title)
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (controller.listening) {
            // A soft halo that breathes with the voice.
            Box(
                Modifier
                    .size(48.dp)
                    .scale(pulse + 0.12f)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape),
            )
            FilledIconButton(onClick = controller::toggle, modifier = Modifier.size(48.dp).scale(pulse)) {
                Icon(Icons.Rounded.Stop, contentDescription = label)
            }
        } else {
            FilledTonalIconButton(onClick = controller::toggle, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = label)
            }
        }
    }
}

/** What was heard, a short note, or the matches to tap. Shown above the button only when needed. */
@Composable
fun VoiceMicFeedback(
    controller: VoiceMicController,
    modifier: Modifier = Modifier,
) {
    val state by controller.vm.state.collectAsStateWithLifecycle()
    val note = controller.error ?: state.message
    val text =
        when {
            state.choices.isNotEmpty() -> null

            // While listening, show what is heard; an old note must not cover it.
            controller.listening && controller.heard.isNotBlank() -> controller.heard

            controller.listening -> stringResource(R.string.voice_listening)

            note != null -> stringResource(note)

            controller.heard.isNotBlank() -> controller.heard

            state.busy -> stringResource(R.string.voice_working)

            else -> null
        }
    val show = controller.visible && (text != null || state.choices.isNotEmpty())
    AnimatedVisibility(
        visible = show,
        enter =
            fadeIn() +
                scaleIn(
                    initialScale = 0.9f,
                    transformOrigin =
                        androidx.compose.ui.graphics
                            .TransformOrigin(0.5f, 1f),
                ),
        exit =
            fadeOut() +
                scaleOut(
                    targetScale = 0.9f,
                    transformOrigin =
                        androidx.compose.ui.graphics
                            .TransformOrigin(0.5f, 1f),
                ),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 360.dp).padding(bottom = 8.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text ?: stringResource(note ?: R.string.voice_choose),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
                    )
                    IconButton(onClick = controller::dismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.voice_close))
                    }
                }
                if (state.choices.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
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
}

/** Floats [VoiceMicFeedback] just above the button row, so home icons never move. */
@Composable
fun VoiceMicPopup(controller: VoiceMicController) {
    if (!controller.visible) return
    val lift = with(LocalDensity.current) { 56.dp.roundToPx() }
    Popup(alignment = Alignment.BottomCenter, offset = IntOffset(0, -lift)) {
        VoiceMicFeedback(controller, Modifier.padding(horizontal = 16.dp))
    }
}

private const val NOTE_MS = 3_500L
