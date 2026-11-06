package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.blink.launcher.feature.launcher.R

/** One utterance per tap. Device-provider speech is used only after an explicit opt-in. */
internal class SpeechInput(
    private val context: Context,
    private val onListening: (Boolean) -> Unit,
    private val onText: (String, Boolean) -> Unit,
    private val reportError: (Int) -> Unit,
) {
    private var active = false
    private var session = 0L
    private var recognizer: SpeechRecognizer? = null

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

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() = Unit

            override fun onEvent(
                eventType: Int,
                params: Bundle?,
            ) = Unit

            override fun onError(error: Int) {
                if (!active || session != expectedSession) return
                active = false
                onListening(false)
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
                if (text != null) onText(text, false)
            }

            override fun onResults(results: Bundle?) {
                if (!active || session != expectedSession) return
                active = false
                onListening(false)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) reportError(R.string.voice_no_speech) else onText(text, true)
            }
        }

    fun start(
        language: String,
        deviceSpeech: Boolean = false,
    ) {
        if (active) return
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
                },
            )
        }.onFailure {
            active = false
            onListening(false)
            reportError(R.string.voice_speech_failed)
        }
    }

    fun cancel() {
        session++
        active = false
        recognizer?.cancel()
        onListening(false)
    }

    fun destroy() {
        session++
        active = false
        recognizer?.destroy()
        recognizer = null
    }
}
