package com.blink.launcher.feature.launcher.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowSpeechRecognizerProxy
import java.time.Duration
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

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun confirmingAfterResultsDoesNotCancelTheCompletedRecognizer() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.triggerOnResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("yes")) })
        input.cancel()
        input.cancel()
        assertEquals(0, engine.cancels)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun stopAndCancelAreSentOnlyOncePerActiveSession() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        input.stop()
        input.stop()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        assertEquals(1, engine.stops)
        input.cancel()
        input.cancel()
        assertEquals(1, engine.cancels)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun naturalEndOfSpeechDoesNotSendAnotherStopAfterLatePartialResults() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.triggerOnEndOfSpeech()
        engine.triggerOnPartialResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("yes")) })
        input.stop()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        assertEquals(0, engine.stops)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun repeatedStartsBeginListeningOnlyOnce() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        input.start("en-US")
        input.start("en-US")
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals(1, engine.starts)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun restartRightAfterCancelReusesTheRecognizerAfterAShortGap() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val listening = mutableListOf<Boolean>()
        val input = SpeechInput(context, listening::add, { _, _ -> }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val first = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        input.cancel()
        input.start("en-US")
        input.start("en-US")
        val engine = Shadow.extract<CountingSpeechRecognizer>(first)
        assertEquals(1, engine.starts)
        assertEquals(true, listening.last())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertSame(first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals(2, engine.starts)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun aRecognizerThatNeverAnswersAfterStopStillDeliversWhatWasHeard() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val listening = mutableListOf<Boolean>()
        val heard = mutableListOf<String>()
        val input = SpeechInput(context, listening::add, { text, final -> if (final) heard += text }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.triggerOnPartialResults(
            Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("open maps")) },
        )
        // The pause after the words stops it; the recognizer then stays silent.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertEquals(listOf("open maps"), heard)
        assertEquals(false, listening.last())
        assertEquals(1, engine.cancels)
        // Not stuck: the next tap listens again, on the same recognizer.
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals(2, engine.starts)
        input.destroy()
    }

    @Test
    @Config(shadows = [CountingSpeechRecognizer::class])
    fun silenceAfterEndOfSpeechWithNothingHeardReportsNoSpeech() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val errors = mutableListOf<Int>()
        val input = SpeechInput(context, {}, { _, _ -> }, errors::add)
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val engine = Shadow.extract<CountingSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.triggerOnEndOfSpeech()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertTrue(errors.isEmpty())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(listOf(R.string.voice_no_speech), errors)
        input.destroy()
    }

    @Test fun idleReleaseKeepsAnActiveSessionAndRebuildsTheRecognizerLater() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val input = SpeechInput(context, {}, { _, _ -> }, {})
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        val first = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        input.releaseIdle()
        // Still listening: nothing is released under the user.
        shadowOf(first).triggerOnResults(
            Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("hi")) },
        )
        input.releaseIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        input.start("en-US")
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(first === ShadowSpeechRecognizer.getLatestSpeechRecognizer(), "a released recognizer is built again")
        input.destroy()
    }

    @Implements(className = "android.speech.SpeechRecognizerProxy", isInAndroidSdk = false)
    class CountingSpeechRecognizer : ShadowSpeechRecognizerProxy() {
        var stops = 0
        var cancels = 0
        var starts = 0

        @Implementation
        override fun startListening(intent: Intent) {
            starts++
        }

        @Implementation
        fun stopListening() {
            stops++
        }

        @Implementation
        fun cancel() {
            cancels++
        }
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
