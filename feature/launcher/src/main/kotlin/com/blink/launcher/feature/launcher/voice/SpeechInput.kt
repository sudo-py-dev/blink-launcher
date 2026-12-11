package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.blink.launcher.feature.launcher.R

/**
 * One utterance per tap. Device-provider speech is used only after an explicit opt-in.
 * Listening ends soon after the words stop: recognizers often wait seconds for "more", so a
 * short pause after the last partial result, or [MAX_LISTEN_MS], ends the utterance.
 *
 * Every `startListening` plays the recognizer's start sound, so a session is started once:
 * repeated starts are ignored, the recognizer is reused rather than rebuilt, and a start right
 * after the previous session waits [RESTART_GAP_MS] so a still-closing speech service does not
 * answer "busy" (which would cost a retry and a second sound).
 */
internal class SpeechInput(
    private val context: Context,
    private val onListening: (Boolean) -> Unit,
    private val onText: (String, Boolean) -> Unit,
    private val reportError: (Int) -> Unit,
    /** Loudness 0..1 while listening, for a live mic animation. */
    private val onLevel: (Float) -> Unit = {},
) {
    private val handler = Handler(Looper.getMainLooper())
    private val finishUtterance = Runnable { stop() }

    /**
     * Some recognizers never answer after the speech ended or a stop: without this the session
     * stayed active, the card said "listening" for good and every later tap was ignored.
     */
    private val giveUp = Runnable { abandon() }
    private var stopping = false
    private var active = false
    private var session = 0L
    private var recognizer: SpeechRecognizer? = null
    private var recognizerDeviceSpeech = false

    /** A start waiting for the gap after the previous session, or for a retry. */
    private var pendingBegin: Runnable? = null
    private var endedAt: Long? = null

    /** The latest words heard; used if the recognizer drops them when stopped early. */
    private var lastPartial = ""
    private var retried = false
    private var lastLanguage = ""
    private var lastDeviceSpeech = false

    fun available(deviceSpeech: Boolean): Boolean =
        runCatching {
            if (deviceSpeech) {
                SpeechRecognizer.isRecognitionAvailable(context)
            } else {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            }
        }.getOrDefault(false)

    private fun listener(
        expectedSession: Long,
        deviceSpeech: Boolean,
    ): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (active && session == expectedSession) onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (!active || session != expectedSession) return
                stopping = true
                handler.removeCallbacks(finishUtterance)
                awaitResult()
            }

            override fun onEvent(
                eventType: Int,
                params: Bundle?,
            ) = Unit

            override fun onError(error: Int) {
                if (!active || session != expectedSession) return
                active = false
                handler.removeCallbacks(finishUtterance)
                handler.removeCallbacks(giveUp)
                onLevel(0f)
                // The phone's speech service can still be shutting down from a previous session
                // (e.g. right after an app update); one quiet retry hides that.
                val transient =
                    error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_SERVER
                if (transient && !retried && lastPartial.isBlank()) {
                    retried = true
                    // A broken connection is rebuilt; the same instance would fail again.
                    release()
                    schedule(RETRY_MS) { if (session == expectedSession) begin(lastLanguage, lastDeviceSpeech) }
                    return
                }
                ended()
                onListening(false)
                val stoppedEarly =
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_CLIENT
                if (stoppedEarly && lastPartial.isNotBlank()) {
                    onText(lastPartial, true)
                    return
                }
                reportError(
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            R.string.voice_mic_denied
                        }

                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                            if (deviceSpeech) R.string.voice_device_language_missing else R.string.voice_model_missing
                        }

                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            R.string.voice_no_speech
                        }

                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                            R.string.voice_network_failed
                        }

                        else -> {
                            R.string.voice_speech_failed
                        }
                    },
                )
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!active || session != expectedSession) return
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    lastPartial = text
                    onText(text, false)
                    // Words have arrived: a short pause after them ends the command.
                    handler.removeCallbacks(finishUtterance)
                    if (!stopping) handler.postDelayed(finishUtterance, PAUSE_AFTER_WORDS_MS)
                }
            }

            override fun onResults(results: Bundle?) {
                if (!active || session != expectedSession) return
                active = false
                handler.removeCallbacks(finishUtterance)
                handler.removeCallbacks(giveUp)
                onLevel(0f)
                ended()
                onListening(false)
                val text =
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: lastPartial
                if (text.isBlank()) reportError(R.string.voice_no_speech) else onText(text, true)
            }
        }

    fun start(
        language: String,
        deviceSpeech: Boolean = false,
    ) {
        // Already listening, or about to: a second start would only play the sound again.
        if (active || pendingBegin != null) return
        retried = false
        val wait = endedAt?.let { RESTART_GAP_MS - (SystemClock.uptimeMillis() - it) } ?: 0L
        if (wait <= 0L) {
            begin(language, deviceSpeech)
        } else {
            val expected = session
            onListening(true)
            schedule(wait) { if (session == expected) begin(language, deviceSpeech) }
        }
    }

    private fun schedule(
        delayMs: Long,
        block: () -> Unit,
    ) {
        val task =
            Runnable {
                pendingBegin = null
                block()
            }
        pendingBegin = task
        handler.postDelayed(task, delayMs)
    }

    private fun clearPending() {
        pendingBegin?.let(handler::removeCallbacks)
        pendingBegin = null
    }

    private fun ended() {
        endedAt = SystemClock.uptimeMillis()
    }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun begin(
        language: String,
        deviceSpeech: Boolean,
    ) {
        lastLanguage = language
        lastDeviceSpeech = deviceSpeech
        if (!available(deviceSpeech)) {
            onListening(false)
            reportError(if (deviceSpeech) R.string.voice_device_unavailable else R.string.voice_unavailable)
            return
        }
        // Reused between sessions: tearing it down and binding again right away is what makes
        // the speech service report "busy".
        if (recognizerDeviceSpeech != deviceSpeech) release()
        val engine =
            recognizer ?: runCatching {
                if (deviceSpeech) {
                    // While Blink is the assistant the default recognizer is Blink's own
                    // pass-through: go straight to the phone's speech service instead.
                    val direct = if (SpeechServices.defaultIsBlink(context)) SpeechServices.delegate(context) else null
                    direct?.let { SpeechRecognizer.createSpeechRecognizer(context, it) }
                        ?: SpeechRecognizer.createSpeechRecognizer(context)
                } else {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                }
            }.getOrElse {
                onListening(false)
                reportError(R.string.voice_speech_failed)
                return
            }
        recognizer = engine
        recognizerDeviceSpeech = deviceSpeech
        handler.removeCallbacks(giveUp)
        active = true
        stopping = false
        lastPartial = ""
        val currentSession = ++session
        onListening(true)
        runCatching {
            engine.setRecognitionListener(listener(currentSession, deviceSpeech))
            engine.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !deviceSpeech)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    // Hints only; many recognizers ignore them, hence the timers above.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_AFTER_WORDS_MS.toInt())
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_AFTER_WORDS_MS.toInt())
                },
            )
        }.onSuccess {
            handler.postDelayed(finishUtterance, MAX_LISTEN_MS)
        }.onFailure {
            active = false
            release()
            ended()
            onListening(false)
            reportError(R.string.voice_speech_failed)
        }
    }

    /** Ends listening now and still delivers what was heard. */
    fun stop() {
        handler.removeCallbacks(finishUtterance)
        if (active && !stopping) {
            stopping = true
            recognizer?.stopListening()
            awaitResult()
        }
    }

    /** The recognizer was told to finish: it gets [RESULT_WAIT_MS] to answer. */
    private fun awaitResult() {
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, RESULT_WAIT_MS)
    }

    /** No answer after the speech ended: end the session and use what was heard so far. */
    private fun abandon() {
        if (!active) return
        active = false
        handler.removeCallbacks(finishUtterance)
        onLevel(0f)
        // Cancelled, not destroyed: rebuilding it right away is what makes the service answer "busy".
        recognizer?.cancel()
        ended()
        onListening(false)
        if (lastPartial.isNotBlank()) onText(lastPartial, true) else reportError(R.string.voice_no_speech)
    }

    fun cancel() {
        handler.removeCallbacks(finishUtterance)
        handler.removeCallbacks(giveUp)
        clearPending()
        onLevel(0f)
        session++
        val wasActive = active
        active = false
        if (wasActive) {
            recognizer?.cancel()
            ended()
        }
        onListening(false)
    }

    /**
     * Unbinds the recognizer between uses; the next [start] builds it again. Nothing happens while
     * a session is active or about to begin.
     */
    fun releaseIdle() {
        if (active || pendingBegin != null) return
        release()
    }

    fun destroy() {
        handler.removeCallbacks(finishUtterance)
        handler.removeCallbacks(giveUp)
        clearPending()
        session++
        active = false
        release()
    }

    private companion object {
        const val PAUSE_AFTER_WORDS_MS = 800L
        const val MAX_LISTEN_MS = 8_000L
        const val RETRY_MS = 600L
        const val RESTART_GAP_MS = 400L
        const val RESULT_WAIT_MS = 3_000L
    }
}
