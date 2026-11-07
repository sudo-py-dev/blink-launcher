package com.blink.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.blink.launcher.core.data.widgets.WidgetHostRepository
import com.blink.launcher.feature.launcher.BlinkApp
import com.blink.launcher.feature.launcher.HomeEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The single activity. AppCompat gives per-app language on API 31-32. */
@AndroidEntryPoint
class HomeActivity : AppCompatActivity() {
    @Inject lateinit var widgets: WidgetHostRepository

    private val homeEvents = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // Three-button navigation otherwise adds an opaque contrast scrim over the wallpaper.
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        setContent { BlinkApp(homeEvents = homeEvents) }
        openSettingsIfAsked(intent)
    }

    /** The assistant heard "Blink settings": show them once Compose is collecting. */
    private fun openSettingsIfAsked(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            intent.removeExtra(EXTRA_OPEN_SETTINGS)
            // A freshly created activity has no collector yet; an event sent now would be lost.
            lifecycleScope.launch {
                homeEvents.subscriptionCount.first { it > 0 }
                homeEvents.emit(HomeEvent.OpenSettings)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "com.blink.launcher.OPEN_SETTINGS"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSettingsIfAsked(intent)
        // Same test as AOSP Launcher3: Home pressed while we already had focus, not a return from another app.
        val broughtToFront = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
        if (intent.action == Intent.ACTION_MAIN && hasWindowFocus() && !broughtToFront) {
            homeEvents.tryEmit(HomeEvent.HomePressedOnHome)
        }
    }

    /** AppWidgetHost's configure flow only reports back through onActivityResult. */
    @Deprecated("AppWidgetHost.startAppWidgetConfigureActivityForResult has no ActivityResult API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        widgets.onConfigureResult(requestCode, resultCode)
    }
}
