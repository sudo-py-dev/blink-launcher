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
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.context.ContextRepository
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.ShortcutKey
import com.blink.launcher.core.model.SlotTarget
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
        private val shortcuts: ShortcutsRepository,
        private val contacts: ContactsRepository,
        private val contextSignals: ContextRepository,
        private val state: AppStateRepository,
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
                runCatching {
                    launcherApps.startMainActivity(
                        component,
                        user,
                        origin?.bounds,
                        origin?.options(),
                    )
                }.isSuccess
            if (started) logLaunch(key.flatten(), source, timeToLaunch, normalizedQuery)
            return started
        }

        /** Shortcut launches are logged too, so a shortcut can earn an arc slot. */
        fun launchShortcut(
            key: ShortcutKey,
            source: LaunchSource,
            origin: LaunchOrigin? = null,
            normalizedQuery: String? = null,
        ): Boolean {
            val timeToLaunch = homeVisibleAt.takeIf { it > 0 }?.let { SystemClock.uptimeMillis() - it }
            val started = shortcuts.start(key, origin)
            if (started) logLaunch(SlotTarget.shortcutId(key), source, timeToLaunch, normalizedQuery)
            return started
        }

        /**
         * A suggested person action (from the arc, the row or the drawer's suggestions): looks the
         * person up again, so a changed number or deleted contact is never acted on blindly.
         */
        suspend fun launchContact(
            target: SlotTarget.ContactTarget,
            source: LaunchSource,
        ): Boolean {
            val timeToLaunch = homeVisibleAt.takeIf { it > 0 }?.let { SystemClock.uptimeMillis() - it }
            val contact = contacts.byLookupKey(target.lookupKey) ?: return false
            val started = contacts.perform(contact, target.action, target.messenger)
            if (started) {
                contacts.remember(contact, target.action)
                logLaunch(SlotTarget.contactId(target.lookupKey, target.action), source, timeToLaunch, null)
            }
            return started
        }

        /** A call, text or chat started elsewhere in Blink (search, voice): learned like a launch. */
        fun logContact(
            lookupKey: String,
            action: ContactAction,
            source: LaunchSource,
        ) {
            val timeToLaunch = homeVisibleAt.takeIf { it > 0 }?.let { SystemClock.uptimeMillis() - it }
            logLaunch(SlotTarget.contactId(lookupKey, action), source, timeToLaunch, null)
        }

        private fun logLaunch(
            id: String,
            source: LaunchSource,
            timeToLaunch: Long?,
            normalizedQuery: String?,
        ) {
            // Kept current by its listeners: no audio or battery system calls on the launch path.
            val context = contextSignals.current.value
            scope.launch {
                log.recordId(id, source, timeToLaunch, normalizedQuery, context)
                if (source == LaunchSource.Gesture || source == LaunchSource.LetterRail) {
                    state.update { if (it.arcUsed) it else it.copy(arcUsed = true) }
                }
            }
        }

        fun openAppInfo(
            key: AppKey,
            origin: LaunchOrigin? = null,
        ): Boolean {
            val user = apps.userFor(key.userSerial) ?: return false
            val component = ComponentName(key.packageName, key.className)
            return runCatching {
                launcherApps.startAppDetailsActivity(component, user, origin?.bounds, origin?.options())
            }.isSuccess
        }

        /** Android owns the confirmation and enforces system-app and profile restrictions. */
        fun requestUninstall(key: AppKey): Boolean {
            val user = apps.userFor(key.userSerial) ?: return false
            return runCatching {
                start(
                    Intent(Intent.ACTION_DELETE, Uri.fromParts("package", key.packageName, null))
                        .putExtra("android.intent.extra.USER", user),
                )
            }.getOrDefault(false) || openAppInfo(key)
        }

        /** The app's own notification settings page. */
        fun openAppNotifications(key: AppKey): Boolean =
            start(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, key.packageName),
            )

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
