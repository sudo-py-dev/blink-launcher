package com.blink.launcher

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blink.launcher.feature.launcher.voice.nlu.CommandModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineVoiceSmokeTest {
    @Test
    fun bundledModelRunsOffline() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        CommandModel(assets).use { model ->
            val analysis = model.analyze("what time is it")
            assertEquals("ask_time", analysis.intent)
            assertTrue(analysis.intentConfidence.isFinite())
            assertTrue(analysis.inferenceMs > 0)
        }
    }
}
