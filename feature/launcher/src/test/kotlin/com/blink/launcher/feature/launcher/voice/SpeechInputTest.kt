package com.blink.launcher.feature.launcher.voice

import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import com.blink.launcher.feature.launcher.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpeechInputTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun enableDeviceProvider() {
        val manager = shadowOf(context.packageManager)
        val component = ComponentName("speech.test", "SpeechService")
        manager.addServiceIfNotPresent(component).apply {
            enabled = true
            exported = true
        }
        manager.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    @Test fun missingOfflineLanguageOffersFallbackWithoutSendingAudioToAnotherProvider() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val errors = mutableListOf<Int>()
        val input = SpeechInput(context, {}, { _, _ -> }, errors::add)
        input.start("he-IL")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        shadowOf(engine).triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        assertEquals(listOf(R.string.voice_model_missing), errors)
        assertSame(engine, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertTrue(shadowOf(engine).lastRecognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        input.destroy()
    }

    @Test fun deviceModeUsesRequestedLanguageWithoutRequiringAnOfflineModel() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
        enableDeviceProvider()
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        assertTrue(input.available(true))
        assertFalse(input.available(false))
        input.start("he-IL", deviceSpeech = true)
        shadowOf(Looper.getMainLooper()).idle()
        val request = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).lastRecognizerIntent
        assertEquals("he-IL", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertFalse(request.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        input.destroy()
    }

    @Test fun canceledRecognitionCannotRunALateCommand() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val heard = mutableListOf<String>()
        val input = SpeechInput(context, {}, { text, final -> if (final) heard += text }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        input.cancel()
        engine.triggerOnResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("call Alex")) })
        assertTrue(heard.isEmpty())
        input.destroy()
    }
}
