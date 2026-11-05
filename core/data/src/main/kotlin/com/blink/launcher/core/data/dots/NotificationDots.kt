package com.blink.launcher.core.data.dots

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Which apps have notifications that may show a dot. Keys are "package#userSerial"; no counts. */
@Singleton
class NotificationDotsRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val _dots = MutableStateFlow<Set<String>>(emptySet())
        val dots: StateFlow<Set<String>> = _dots.asStateFlow()

        fun isAccessGranted(): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Opens the system page where the user grants notification access to Blink. */
        fun accessSettingsIntent(): Intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, DotsListenerService::class.java).flattenToString(),
                )

        internal fun publish(keys: Set<String>) {
            _dots.value = keys
        }

        companion object {
            fun key(
                packageName: String,
                userSerial: Long,
            ) = "$packageName#$userSerial"
        }
    }

@AndroidEntryPoint
class DotsListenerService : NotificationListenerService() {
    @Inject lateinit var repository: NotificationDotsRepository

    @Inject lateinit var userManager: UserManager

    override fun onListenerConnected() = refresh()

    override fun onListenerDisconnected() = repository.publish(emptySet())

    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()

    private fun refresh() {
        val notifications = runCatching { activeNotifications }.getOrNull() ?: return
        val ranking = runCatching { currentRanking }.getOrNull()
        val keys =
            notifications
                .filter { !it.isOngoing && !it.notification.isGroupSummaryOrNull() }
                .filter { sbn ->
                    val r = Ranking()
                    ranking == null || !ranking.getRanking(sbn.key, r) || r.canShowBadge()
                }.map { NotificationDotsRepository.key(it.packageName, userManager.getSerialNumberForUser(it.user)) }
                .toSet()
        repository.publish(keys)
    }
}

private fun android.app.Notification.isGroupSummaryOrNull(): Boolean = flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0
