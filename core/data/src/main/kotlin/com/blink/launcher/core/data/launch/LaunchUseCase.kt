package com.blink.launcher.core.data.launch

import android.app.ActivityOptions
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.core.net.toUri
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.LaunchSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Where a launch animation grows from: [bounds] in [view]'s window coordinates. */
class LaunchOrigin(
    val view: View,
    val bounds: Rect,
) {
    fun toBundle(): Bundle = options()

    internal fun options(): Bundle =
        ActivityOptions.makeScaleUpAnimation(view, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
}

/**
 * The single launch path: start the activity, then log source + time-to-launch and the
 * query→choice pair. Also the outbound intents search falls back to.
 */
@Singleton
class LaunchUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val launcherApps: LauncherApps,
        private val apps: AppsRepository,
        private val log: LaunchLogRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        @Volatile
        private var homeVisibleAt = 0L

        /** Call when home is shown (ON_RESUME): the start of the time-to-launch clock. */
        fun onHomeVisible() {
            homeVisibleAt = SystemClock.uptimeMillis()
        }

        fun launch(
            key: AppKey,
            source: LaunchSource,
            origin: LaunchOrigin? = null,
            normalizedQuery: String? = null,
        ): Boolean {
            val timeToLaunch = homeVisibleAt.takeIf { it > 0 }?.let { SystemClock.uptimeMillis() - it }
            val user = apps.userFor(key.userSerial) ?: return false
            val component = ComponentName(key.packageName, key.className)
            val started =
                runCatching { launcherApps.startMainActivity(component, user, origin?.bounds, origin?.options()) }.isSuccess
            if (started) scope.launch { log.record(key, source, timeToLaunch, normalizedQuery) }
            return started
        }

        fun openAppInfo(
            key: AppKey,
            origin: LaunchOrigin? = null,
        ): Boolean {
            val user = apps.userFor(key.userSerial) ?: return false
            val component = ComponentName(key.packageName, key.className)
            return runCatching { launcherApps.startAppDetailsActivity(component, user, origin?.bounds, origin?.options()) }.isSuccess
        }

        fun searchWeb(query: String): Boolean = start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query))

        fun searchPlayStore(query: String): Boolean = start(Intent(Intent.ACTION_VIEW, "market://search?q=${Uri.encode(query)}".toUri()))

        private fun start(intent: Intent): Boolean =
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
    }
