package com.blink.launcher.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import com.blink.launcher.AssistActivity
import java.lang.ref.WeakReference

/**
 * One assistant press. The session draws no window of its own: it opens [AssistActivity] as the
 * assistant activity (the voice panel, with Hilt and Compose), and is hidden when that closes.
 */
class BlinkAssistSession(
    context: Context,
) : VoiceInteractionSession(context) {
    override fun onCreate() {
        super.onCreate()
        setUiEnabled(false)
    }

    override fun onShow(
        args: Bundle?,
        showFlags: Int,
    ) {
        super.onShow(args, showFlags)
        current = WeakReference(this)
        runCatching {
            startAssistantActivity(
                Intent(context, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { hide() }
    }

    override fun onHide() {
        if (current?.get() === this) current = null
        super.onHide()
    }

    companion object {
        private var current: WeakReference<BlinkAssistSession>? = null

        /** The panel closed: end the session, so the next press starts clean. */
        fun hideCurrent() {
            current?.get()?.hide()
            current = null
        }
    }
}
