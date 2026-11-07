package com.blink.launcher.feature.launcher.voice

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * The recognizer every digital assistant must provide. Blink has no speech engine of its own,
 * so this passes each request to the phone's speech service ([SpeechServices.delegate]), or to
 * the on-device recognizer when there is none, and relays its answers to the caller unchanged.
 * Other apps that ask the default recognizer to listen keep working while Blink is the assistant.
 */
class BlinkRecognitionService : RecognitionService() {
    private var inner: SpeechRecognizer? = null

    override fun onStartListening(
        recognizerIntent: Intent,
        callback: Callback,
    ) {
        release()
        val recognizer =
            runCatching {
                SpeechServices.delegate(this)?.let { SpeechRecognizer.createSpeechRecognizer(this, it) }
                    ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            }.getOrNull()
        if (recognizer == null) {
            relay { callback.error(SpeechRecognizer.ERROR_CLIENT) }
            return
        }
        inner = recognizer
        recognizer.setRecognitionListener(Relay(callback))
        runCatching { recognizer.startListening(recognizerIntent) }
            .onFailure {
                release()
                relay { callback.error(SpeechRecognizer.ERROR_CLIENT) }
            }
    }

    override fun onStopListening(callback: Callback) {
        inner?.stopListening()
    }

    override fun onCancel(callback: Callback) {
        inner?.cancel()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        inner?.destroy()
        inner = null
    }

    private inner class Relay(
        private val callback: Callback,
    ) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = relay { callback.readyForSpeech(params ?: Bundle()) }

        override fun onBeginningOfSpeech() = relay { callback.beginningOfSpeech() }

        override fun onRmsChanged(rmsdB: Float) = relay { callback.rmsChanged(rmsdB) }

        override fun onBufferReceived(buffer: ByteArray?) = relay { buffer?.let(callback::bufferReceived) }

        override fun onEndOfSpeech() = relay { callback.endOfSpeech() }

        override fun onError(error: Int) = relay { callback.error(error) }

        override fun onResults(results: Bundle?) = relay { callback.results(results ?: Bundle()) }

        override fun onPartialResults(partialResults: Bundle?) = relay { callback.partialResults(partialResults ?: Bundle()) }

        override fun onEvent(
            eventType: Int,
            params: Bundle?,
        ) = Unit
    }

    /** The caller may be gone; that only ends this request. */
    private inline fun relay(block: () -> Unit) {
        runCatching(block)
    }
}
