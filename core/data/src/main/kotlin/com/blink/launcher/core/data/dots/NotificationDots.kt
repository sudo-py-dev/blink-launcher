package com.blink.launcher.core.data.dots

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.blink.launcher.core.data.system.systemCall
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
        private val _notifiedAt = MutableStateFlow<Map<String, Long>>(emptyMap())

        /** "package#serial" → when its newest notification was posted; feeds suggestions. */
        val notifiedAt: StateFlow<Map<String, Long>> = _notifiedAt.asStateFlow()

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

        internal fun publish(latest: Map<String, Long>) {
            _notifiedAt.value = latest
            _dots.value = latest.keys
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

    private val main = Handler(Looper.getMainLooper())
    private val refreshTask = Runnable { refresh() }

    /** Keys of the notifications behind the dots shown now. Main thread only. */
    private var counted: Set<String> = emptySet()

    override fun onListenerConnected() = refresh()

    override fun onListenerDisconnected() {
        main.removeCallbacks(refreshTask)
        counted = emptySet()
        repository.publish(emptyMap())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = changed(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) = changed(sbn)

    override fun onDestroy() {
        main.removeCallbacks(refreshTask)
        super.onDestroy()
    }

    /**
     * Progress bars and media players repost every second: those changes cannot move a dot and
     * are ignored. Real changes arriving together are read once, [COALESCE_MS] after the first.
     */
    private fun changed(sbn: StatusBarNotification) {
        if (!affectsDots(sbn.isOngoing, sbn.key, counted)) return
        if (!main.hasCallbacks(refreshTask)) main.postDelayed(refreshTask, COALESCE_MS)
    }

    private fun refresh() {
        main.removeCallbacks(refreshTask)
        val notifications = runCatching { activeNotifications }.getOrNull() ?: return
        val ranking = runCatching { currentRanking }.getOrNull()
        val latest = HashMap<String, Long>()
        val keys = HashSet<String>()
        notifications
            .filter { !it.isOngoing && !it.notification.isGroupSummaryOrNull() }
            .filter { sbn ->
                val r = Ranking()
                ranking == null || !ranking.getRanking(sbn.key, r) || r.canShowBadge()
            }.forEach { sbn ->
                // A crash here would take Blink down with the listener: skip what cannot be read.
                val serial = systemCall(-1L) { userManager.getSerialNumberForUser(sbn.user) }
                if (serial < 0) return@forEach
                latest.merge(NotificationDotsRepository.key(sbn.packageName, serial), sbn.postTime, ::maxOf)
                keys += sbn.key
            }
        counted = keys
        repository.publish(latest)
    }

    private companion object {
        const val COALESCE_MS = 500L
    }
}

/**
 * Whether a posted or removed notification can change the dots: an ongoing one only when it was
 * counted before (a message that turned into an ongoing one, which must lose its dot).
 */
internal fun affectsDots(
    ongoing: Boolean,
    key: String,
    counted: Set<String>,
): Boolean = !ongoing || key in counted

private fun android.app.Notification.isGroupSummaryOrNull(): Boolean = flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0
