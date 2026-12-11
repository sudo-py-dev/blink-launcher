package com.blink.launcher.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/** Hands the system a new [BlinkAssistSession] for each assistant press. */
class BlinkAssistSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = BlinkAssistSession(this)
}
