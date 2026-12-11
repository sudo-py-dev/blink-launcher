package com.blink.launcher.feature.launcher.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.blink.launcher.core.model.VoiceGender
import com.blink.launcher.feature.launcher.R
import kotlinx.coroutines.delay

/**
 * One tap, one command: listen, then act. Apps, settings and searches run at once; activities,
 * shortcuts and a single person to call or message are asked about aloud ("להתקשר לאשתי?") and
 * a spoken "yes"/"no" (or the buttons) answers. Nothing is shown unless there is something to say.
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
    var visible by mutableStateOf(false)
        internal set
    internal var askMicrophone: () -> Unit = {}

    /** Listening for "yes"/"no" to a question, not for a new command. */
    var answering by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var asked: String? = null
    private var answerStarted = false
    private var promptSequence = 0L
    private var utterance: String? = null

    /** The reply after which a new request is heard ("Hi! What can I do for you?"). */
    private var followUp: String? = null

    /** Listening right after such a reply: silence then just closes the card, it is not an error. */
    private var followingUp = false
    private var gender = VoiceGender.Female

    /**
     * The speech engine is bound only while the card is in use: made when listening starts (ready
     * by the time a question is asked) and released [IDLE_RELEASE_MS] after the card closes, so a
     * launcher that sits on screen for weeks does not keep the TTS service running.
     */
    private var spoken: SpokenVoice? = null

    private val voice: SpokenVoice
        get() =
            spoken ?: SpokenVoice(context) { id ->
                if (id == utterance) listenForAnswer()
                if (id == followUp) listenAfterReply()
            }.also {
                it.setGender(gender)
                spoken = it
            }

    private val releaseIdle =
        Runnable {
            if (visible || listening) return@Runnable
            spoken?.shutdown()
            spoken = null
            speech.releaseIdle()
        }

    internal val speech =
        SpeechInput(
            context,
            onListening = { listening = it },
            onText = { text, final ->
                heard = text
                if (final) {
                    followingUp = false
                    if (answering) answer(text) else vm.run(text)
                }
            },
            reportError = {
                // No answer heard: the question and its buttons stay; after a reply, silence closes the card.
                when {
                    answering -> answering = false
                    followingUp -> dismiss()
                    else -> error = it
                }
            },
            onLevel = { level = it },
        )

    internal fun setGender(value: VoiceGender) {
        gender = value
        spoken?.setGender(value)
    }

    /** Says [prompt] aloud, then listens for the answer; without a voice, listens at once. */
    internal fun ask(prompt: String) {
        if (asked == prompt) return
        asked = prompt
        answerStarted = false
        val id = (++promptSequence).toString()
        utterance = id
        heard = ""
        if (voice.speak(prompt, id)) return
        listenForAnswer()
    }

    /** Says an answer aloud; with [listenAfter], a new request is heard once it is said. */
    internal fun say(
        text: String,
        listenAfter: Boolean = false,
    ) {
        val id = "answer-" + ++promptSequence
        followUp = if (listenAfter) id else null
        if (!voice.speak(text, id) && listenAfter) listenAfterReply()
    }

    private fun listenAfterReply() {
        followUp = null
        if (!visible || listening) return
        followingUp = true
        heard = ""
        listen()
    }

    private fun listenForAnswer() {
        if (asked == null || answerStarted || vm.state.value.confirm == null) return
        answerStarted = true
        utterance = null
        answering = true
        heard = ""
        listen()
    }

    /** The view model decides: do it, cancel, correct, or run what was said after the yes/no. */
    private fun answer(text: String) {
        answering = false
        // A new question that follows (a correction, a chained command) is asked aloud again.
        asked = null
        utterance = null
        heard = text
        vm.answer(text)
    }

    /** A button answer must end the microphone before the action opens another app. */
    fun confirm() {
        if (vm.state.value.confirm == null || vm.state.value.busy) return
        asked = null
        utterance = null
        answering = false
        spoken?.stop()
        speech.cancel()
        vm.confirm()
    }

    internal fun shutdown() {
        // The launcher belongs to the activity; drop it so nothing outliving it holds the activity.
        askMicrophone = {}
        asked = null
        utterance = null
        main.removeCallbacksAndMessages(null)
        speech.destroy()
        spoken?.shutdown()
        spoken = null
    }

    /** Tap: start listening, or stop and use what was heard so far. */
    fun toggle() = if (listening) speech.stop() else start()

    fun start() {
        // Already listening for a command: restarting would only replay the start sound.
        if (listening && !answering) {
            visible = true
            return
        }
        error = null
        heard = ""
        asked = null
        utterance = null
        followUp = null
        followingUp = false
        answering = false
        main.removeCallbacks(releaseIdle)
        // Also binds the speech engine if it was released, so it is ready for the question.
        voice.stop()
        speech.cancel()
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
        spoken?.stop()
        asked = null
        utterance = null
        followUp = null
        followingUp = false
        answering = false
        speech.cancel()
        vm.reset()
        heard = ""
        error = null
        visible = false
        main.removeCallbacks(releaseIdle)
        main.postDelayed(releaseIdle, IDLE_RELEASE_MS)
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
    val answerVoice by vm.answerVoice.collectAsStateWithLifecycle()
    LaunchedEffect(answerVoice) { controller.setGender(answerVoice) }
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
    // Something found and waiting for a yes: ask aloud.
    LaunchedEffect(state.confirm) { state.confirm?.let { controller.ask(it.prompt) } }
    // "What time is it": the answer is shown and said.
    LaunchedEffect(state.answer, state.listenAfter) { state.answer?.let { controller.say(it, state.listenAfter) } }
    // A note with nothing to choose fades by itself; choices and questions wait for an answer.
    val note = controller.error ?: state.message
    LaunchedEffect(note, state.answer, state.choices, state.confirm, controller.listening, state.busy) {
        val shown = note != null || state.answer != null
        if (shown && state.choices.isEmpty() && state.confirm == null && !controller.listening && !state.busy && !state.listenAfter) {
            delay(if (state.answer != null) ANSWER_MS else NOTE_MS)
            controller.dismiss()
        }
    }
    DisposableEffect(controller) { onDispose { controller.shutdown() } }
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

/** The line the voice UI shows now: the question, what is heard, the answer or a note; null when there is none. */
@Composable
internal fun voiceFeedbackText(
    controller: VoiceMicController,
    state: VoiceUiState,
): String? {
    val note = controller.error ?: state.message
    return when {
        state.confirm != null -> state.confirm.prompt

        state.choices.isNotEmpty() -> null

        // While listening, show what is heard; an old note must not cover it.
        controller.listening && controller.heard.isNotBlank() -> controller.heard

        controller.listening -> stringResource(R.string.voice_listening)

        state.answer != null -> state.answer

        note != null -> stringResource(note)

        controller.heard.isNotBlank() -> controller.heard

        state.busy -> stringResource(R.string.voice_working)

        else -> null
    }
}

/** What was heard, a short note, or the matches to tap. Shown above the button only when needed. */
@Composable
private fun VoiceMicFeedback(
    controller: VoiceMicController,
    modifier: Modifier = Modifier,
) {
    val state by controller.vm.state.collectAsStateWithLifecycle()
    val note = controller.error ?: state.message
    val confirm = state.confirm
    val text = voiceFeedbackText(controller, state)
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
        VoiceCard(
            text = text ?: stringResource(note ?: R.string.voice_choose),
            confirm = confirm != null,
            choices = state.choices,
            busy = state.busy,
            onClose = controller::dismiss,
            onYes = controller::confirm,
            onChoose = controller.vm::choose,
        )
    }
}

/** The card itself, stateless: a line of text with a close button, then yes/no or the choices. */
@Composable
internal fun VoiceCard(
    text: String,
    confirm: Boolean,
    choices: List<VoiceChoice>,
    busy: Boolean,
    onClose: () -> Unit,
    onYes: () -> Unit,
    onChoose: (VoiceChoice) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.widthIn(max = 360.dp).padding(bottom = 8.dp),
    ) {
        // As wide as its widest row (choices fill the card), so the X always sits in the corner.
        val width = if (choices.isEmpty()) Modifier.width(IntrinsicSize.Max) else Modifier
        Column(width.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    // The first line is centred on the X; longer text wraps below it.
                    modifier = Modifier.weight(1f).padding(top = 12.dp, bottom = 8.dp),
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.voice_close))
                }
            }
            if (confirm) {
                Row(
                    Modifier.fillMaxWidth().padding(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onClose, enabled = !busy) { Text(stringResource(R.string.voice_no)) }
                    Button(onClick = onYes, enabled = !busy) { Text(stringResource(R.string.voice_yes)) }
                }
            }
            if (choices.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    choices.forEach { choice -> ChoiceRow(choice, enabled = !busy) { onChoose(choice) } }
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

/** How long the speech services stay bound after the voice card closes. */
private const val IDLE_RELEASE_MS = 60_000L

/** Long enough to hear the answer out before the card closes. */
private const val ANSWER_MS = 6_000L
