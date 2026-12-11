package com.blink.launcher.feature.launcher.voice

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.speech.RecognitionService

/**
 * The phone's own speech services. While Blink is the digital assistant, the system makes
 * [BlinkRecognitionService] the default recognizer; it only hands audio on, so it needs a real
 * recognizer to pass it to, and Blink's own "phone speech service" mode skips it.
 */
internal object SpeechServices {
    /** Speech services likely to be the phone's main one, preferred in this order. */
    private val preferred =
        listOf(
            "com.google.android.googlequicksearchbox",
            "com.google.android.tts",
            "com.google.android.as",
            "com.samsung.android.bixby.agent",
        )

    /** Another app's recognizer to pass audio to; null when the phone has none. */
    fun delegate(context: Context): ComponentName? {
        val services =
            runCatching {
                context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            }.getOrDefault(emptyList())
                .map { it.serviceInfo }
                .filter { it.packageName != context.packageName }
        val best = services.minByOrNull { preferred.indexOf(it.packageName).let { i -> if (i < 0) preferred.size else i } }
        return best?.let { ComponentName(it.packageName, it.name) }
    }

    /** True when the default recognizer is likely Blink's own pass-through. */
    fun defaultIsBlink(context: Context): Boolean =
        runCatching {
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
        }.getOrDefault(false)
}
