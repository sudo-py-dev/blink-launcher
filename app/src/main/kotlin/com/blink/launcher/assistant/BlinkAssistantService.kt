package com.blink.launcher.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession

/**
 * Blink as a full digital assistant (Settings → Default apps → Digital assistant app): the
 * system binds this service while Blink holds the assistant role, and the power key, the assist
 * gesture or the lock screen's assist button open a [BlinkAssistSession].
 */
class BlinkAssistantService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // Blink never reads the screen: the system need not capture the open app's content
        // or a screenshot for it, which keeps the press fast and the screen private.
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
    }

    /** The assist button on the lock screen. */
    override fun onLaunchVoiceAssistFromKeyguard() {
        showSession(Bundle(), 0)
    }
}
