package com.blink.launcher.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale

/**
 * Debug only. `am broadcast -a com.blink.launcher.SPEAK --es text '…'` speaks while the launcher
 * stays in front (to drive the voice command); `--es file name --es voice he-il-x-heb-local`
 * renders that voice to the app's external files dir instead, for checking a voice's pitch.
 */
class SpeakReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        val text = intent.getStringExtra("text") ?: "להתקשר לאמא"
        val file = intent.getStringExtra("file")
        val voiceName = intent.getStringExtra("voice")
        var tts: TextToSpeech? = null
        tts =
            TextToSpeech(context.applicationContext) { status ->
                val engine = tts ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    pending.finish()
                    return@TextToSpeech
                }
                engine.language = Locale.forLanguageTag("he-IL")
                voiceName?.let { name -> engine.voices.firstOrNull { it.name == name }?.let { engine.voice = it } }
                engine.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            Log.i(TAG, "done $utteranceId")
                            engine.shutdown()
                            pending.finish()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            Log.i(TAG, "error $utteranceId")
                            engine.shutdown()
                            pending.finish()
                        }
                    },
                )
                if (file != null) {
                    val out = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "$file.wav")
                    engine.synthesizeToFile(text, Bundle(), out, file)
                } else {
                    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "drive")
                }
            }
    }

    private companion object {
        const val TAG = "BlinkVoiceDebug"
    }
}
