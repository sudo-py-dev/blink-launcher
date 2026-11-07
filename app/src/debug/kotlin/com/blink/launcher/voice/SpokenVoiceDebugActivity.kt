package com.blink.launcher.voice

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.TextView
import com.blink.launcher.core.model.VoiceGender
import com.blink.launcher.feature.launcher.voice.SpokenVoice

/** Debug only: `--es gender Male|Female --es text '…'` speaks with the launcher's voice and logs (tag BlinkVoice). */
class SpokenVoiceDebugActivity : Activity() {
    private var voice: SpokenVoice? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val output = TextView(this).apply { setPadding(24, 24, 24, 24) }
        setContentView(output)
        val gender = runCatching { VoiceGender.valueOf(intent.getStringExtra("gender").orEmpty()) }.getOrDefault(VoiceGender.Female)
        val text = intent.getStringExtra("text") ?: "להתקשר לדנה?"
        val spoken = SpokenVoice(this) { id -> Log.i(TAG, "finished $id") }
        voice = spoken
        spoken.setGender(gender)

        fun attempt(left: Int) {
            if (!spoken.ready && left > 0) {
                main.postDelayed({ attempt(left - 1) }, 200)
                return
            }
            val report = spoken.describe()
            Log.i(TAG, "ready=${spoken.ready}\n$report")
            Log.i(TAG, "speak=${spoken.speak(text, "debug")}")
            output.text = report
        }
        attempt(25)
    }

    override fun onDestroy() {
        voice?.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "BlinkVoice"
    }
}
