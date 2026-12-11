package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.blink.launcher.core.model.VoiceGender
import java.util.Locale

/**
 * The voice that asks "Call Dana?" and says answers: quieter than media, in the chosen gender.
 * [onFinished] runs on the main thread when an utterance ends, spoken or failed.
 */
class SpokenVoice(
    context: Context,
    onFinished: (utteranceId: String) -> Unit = {},
) {
    /**
     * Cleared on [shutdown]: the system TTS service keeps its binder callback (and through it this
     * listener) alive past shutdown, so holding the caller here would leak the screen that made it.
     */
    private var onFinished: ((utteranceId: String) -> Unit)? = onFinished

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var gender = VoiceGender.Female

    /** The engine's own voice for the language, used when no voice of [gender] is installed. */
    private var languageDefault: Voice? = null

    var ready = false
        private set

    /** Spoken softer than media volume, so a question at night doesn't startle. */
    private val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, SPOKEN_VOLUME) }

    private val tts: TextToSpeech =
        TextToSpeech(app) { status ->
            ready = status == TextToSpeech.SUCCESS && setLanguage()
        }.apply {
            setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null) finished(utteranceId)
                    }

                    override fun onError(
                        utteranceId: String?,
                        errorCode: Int,
                    ) {
                        Log.w(TAG, "utterance $utteranceId failed: $errorCode")
                        if (utteranceId != null) finished(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId != null) finished(utteranceId)
                    }
                },
            )
        }

    private fun hebrew() =
        app.resources.configuration.locales[0]
            .language in HEBREW

    private fun setLanguage(): Boolean {
        val ok = tts.setLanguage(Locale.forLanguageTag(if (hebrew()) "he-IL" else "en-US")) >= TextToSpeech.LANG_AVAILABLE
        if (ok) {
            languageDefault = tts.voice
            applyGender()
        }
        return ok
    }

    /** Says [text]; false when there is no voice (the caller then goes on without one). */
    fun speak(
        text: String,
        utteranceId: String,
    ): Boolean = ready && tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId) == TextToSpeech.SUCCESS

    fun setGender(value: VoiceGender) {
        if (gender == value) return
        gender = value
        if (ready) applyGender()
    }

    fun stop() {
        tts.stop()
    }

    fun shutdown() {
        onFinished = null
        main.removeCallbacksAndMessages(null)
        tts.setOnUtteranceProgressListener(null)
        tts.shutdown()
    }

    private fun finished(utteranceId: String) {
        main.post { onFinished?.invoke(utteranceId) }
    }

    /** The installed voices of the current language; for diagnostics. */
    fun describe(): String =
        buildString {
            appendLine("current=${tts.voice?.name} gender=$gender")
            languageVoices().forEach {
                appendLine(
                    "${it.name} ${it.locale} q=${it.quality} net=${it.isNetworkConnectionRequired} ${it.features}",
                )
            }
        }

    private fun languageVoices(): List<Voice> {
        val language = tts.voice?.locale?.language ?: return emptyList()
        return runCatching { tts.voices }
            .getOrNull()
            .orEmpty()
            .filter { it.locale.language == language }
    }

    /**
     * Engines don't tag voices with a gender, so pick by name (Google's voice codes, or "male" /
     * "female" in the name). Without a matching installed voice, shift the pitch instead.
     */
    private fun applyGender() {
        val match =
            languageVoices()
                .filter { usable(it) && voiceGender(it.name) == gender }
                .minByOrNull { if (it.isNetworkConnectionRequired) 1 else 0 }
        if (match != null && tts.setVoice(match) == TextToSpeech.SUCCESS) {
            tts.setPitch(1f)
        } else {
            languageDefault?.let(tts::setVoice)
            tts.setPitch(if (gender == VoiceGender.Male) MALE_PITCH else FEMALE_PITCH)
        }
    }

    private fun usable(voice: Voice) =
        !voice.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()

    private companion object {
        const val TAG = "BlinkVoice"
        val HEBREW = listOf("he", "iw")
    }
}

private const val SPOKEN_VOLUME = 0.55f
private const val MALE_PITCH = 0.8f
private const val FEMALE_PITCH = 1.1f

/**
 * Google TTS voice codes ("he-il-x-heb-local") by gender, checked by pitch on a phone: Hebrew
 * heb/hed ~120 Hz, hec/hee ~200 Hz; US English iol/iom/tpd ~145 Hz, the rest 165–245 Hz.
 */
private val MALE_CODES = setOf("heb", "hed", "iol", "iom", "tpd", "rjs")
private val FEMALE_CODES = setOf("hec", "hee", "iob", "iog", "sfg", "tpc", "tpf", "fis")

internal fun voiceGender(name: String): VoiceGender? {
    val lower = name.lowercase(Locale.ROOT)
    if ("female" in lower) return VoiceGender.Female
    if ("male" in lower) return VoiceGender.Male
    return when (lower.substringAfter("-x-", "").substringBefore("-")) {
        in MALE_CODES -> VoiceGender.Male
        in FEMALE_CODES -> VoiceGender.Female
        else -> null
    }
}
