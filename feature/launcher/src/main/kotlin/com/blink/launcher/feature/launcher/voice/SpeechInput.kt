package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.blink.launcher.feature.launcher.R

/**
 * One utterance per tap. Device-provider speech is used only after an explicit opt-in.
 * Listening ends soon after the words stop: recognizers often wait seconds for "more", so a
 * short pause after the last partial result, or [MAX_LISTEN_MS], ends the utterance.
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
    private val finishUtterance = Runnable { if (active) recognizer?.stopListening() }
    private var active = false
    private var session = 0L
    private var recognizer: SpeechRecognizer? = null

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

            override fun onEndOfSpeech() = Unit

            override fun onEvent(
                eventType: Int,
                params: Bundle?,
            ) = Unit

            override fun onError(error: Int) {
                if (!active || session != expectedSession) return
                active = false
                handler.removeCallbacks(finishUtterance)
                onLevel(0f)
                // The phone's speech service can still be shutting down from a previous session
                // (e.g. right after an app update); one quiet retry hides that.
                val transient =
                    error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_SERVER
                if (transient && !retried && lastPartial.isBlank()) {
                    retried = true
                    recognizer?.destroy()
                    recognizer = null
                    handler.postDelayed({ if (session == expectedSession) begin(lastLanguage, lastDeviceSpeech) }, RETRY_MS)
                    return
                }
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
                    handler.postDelayed(finishUtterance, PAUSE_AFTER_WORDS_MS)
                }
            }

            override fun onResults(results: Bundle?) {
                if (!active || session != expectedSession) return
                active = false
                handler.removeCallbacks(finishUtterance)
                onLevel(0f)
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
        if (active) return
        retried = false
        begin(language, deviceSpeech)
    }

    private fun begin(
        language: String,
        deviceSpeech: Boolean,
    ) {
        lastLanguage = language
        lastDeviceSpeech = deviceSpeech
        if (!available(deviceSpeech)) {
            reportError(if (deviceSpeech) R.string.voice_device_unavailable else R.string.voice_unavailable)
            return
        }
        recognizer?.destroy()
        recognizer = null
        val engine =
            runCatching {
                if (deviceSpeech) {
                    SpeechRecognizer.createSpeechRecognizer(context)
                } else {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                }
            }.getOrElse {
                reportError(R.string.voice_speech_failed)
                return
            }
        recognizer = engine
        active = true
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
            onListening(false)
            reportError(R.string.voice_speech_failed)
        }
    }

    /** Ends listening now and still delivers what was heard. */
    fun stop() {
        handler.removeCallbacks(finishUtterance)
        if (active) recognizer?.stopListening()
    }

    fun cancel() {
        handler.removeCallbacks(finishUtterance)
        onLevel(0f)
        session++
        active = false
        recognizer?.cancel()
        onListening(false)
    }

    fun destroy() {
        handler.removeCallbacks(finishUtterance)
        session++
        active = false
        recognizer?.destroy()
        recognizer = null
    }

    private companion object {
        const val PAUSE_AFTER_WORDS_MS = 800L
        const val MAX_LISTEN_MS = 8_000L
        const val RETRY_MS = 300L
    }
}
