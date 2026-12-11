package com.blink.launcher

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.blink.launcher.assistant.BlinkAssistSession
import com.blink.launcher.feature.launcher.voice.AssistantScreen
import dagger.hilt.android.AndroidEntryPoint

/**
 * Blink as the phone's digital assistant: the power key, the assist gesture, the lock screen's
 * assist button or a headset's voice button opens the voice panel over the current app and
 * starts listening. It closes when the command is done, dismissed, or the user leaves.
 *
 * On a locked phone the panel asks for the unlock first: every command opens an app, calls or
 * reads contacts, none of which may happen for whoever holds the phone.
 */
@AndroidEntryPoint
class AssistActivity : ComponentActivity() {
    /** Bumped by every new assist request, so a second press listens again. */
    private val requests = mutableIntStateOf(0)

    /** False while the unlock is asked for; listening waits for it. */
    private val unlocked = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        unlockFirst()
        setContent {
            AssistantScreen(
                request = requests.intValue,
                ready = unlocked.value,
                onOpenSettings = ::openBlinkSettings,
                onClosed = ::finish,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        unlockFirst()
        requests.intValue++
    }

    private fun unlockFirst() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked != true) {
            unlocked.value = true
            return
        }
        unlocked.value = false
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    unlocked.value = true
                }

                override fun onDismissCancelled() = finish()

                override fun onDismissError() = finish()
            },
        )
    }

    // Not left behind over another app the user switched to; the unlock screen is not one.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && unlocked.value) finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) BlinkAssistSession.hideCurrent()
    }

    /** "Blink settings" said to the assistant: Blink's own settings screen, not the phone's. */
    private fun openBlinkSettings() {
        runCatching {
            startActivity(
                Intent(this, HomeActivity::class.java)
                    .putExtra(HomeActivity.EXTRA_OPEN_SETTINGS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        finish()
    }
}
