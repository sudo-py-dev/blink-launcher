package com.blink.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.blink.launcher.core.data.widgets.WidgetHostRepository
import com.blink.launcher.feature.launcher.BlinkApp
import com.blink.launcher.feature.launcher.HomeEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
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
