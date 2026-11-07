package com.blink.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.blink.launcher.feature.launcher.voice.AssistantScreen
import dagger.hilt.android.AndroidEntryPoint

/**
 * Blink as the phone's digital assistant: the assist gesture (hold Home, swipe from a bottom
 * corner) or a headset's voice button opens the voice card over the current app and starts
 * listening. It closes when the command is done, dismissed, or the user leaves.
 */
@AndroidEntryPoint
class AssistActivity : ComponentActivity() {
    /** Bumped by every new assist request, so a second press listens again. */
    private val requests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AssistantScreen(request = requests.intValue, onOpenSettings = ::openBlinkSettings, onClosed = ::finish)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requests.intValue++
    }

    // Not left behind over another app the user switched to.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    /** "Blink settings" said to the assistant: Blink's own settings screen, not the phone's. */
    private fun openBlinkSettings() {
        startActivity(
            Intent(this, HomeActivity::class.java)
                .putExtra(HomeActivity.EXTRA_OPEN_SETTINGS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }
}
