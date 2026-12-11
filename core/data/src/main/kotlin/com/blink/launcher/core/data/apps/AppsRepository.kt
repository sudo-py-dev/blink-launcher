package com.blink.launcher.core.data.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.blink.launcher.core.data.db.AppOverrideEntity
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.data.widgets.UserSerials
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.ProfileState
import com.blink.launcher.core.model.ScriptIndex
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import javax.inject.Inject
import javax.inject.Singleton

private const val ACTION_PROFILE_AVAILABLE = "android.intent.action.PROFILE_AVAILABLE"
private const val ACTION_PROFILE_UNAVAILABLE = "android.intent.action.PROFILE_UNAVAILABLE"

// Sent once the unlocked profile's storage is readable; only then does it list its apps (Android 15+).
private const val ACTION_PROFILE_ACCESSIBLE = "android.intent.action.PROFILE_ACCESSIBLE"
private const val ACTION_PROFILE_INACCESSIBLE = "android.intent.action.PROFILE_INACCESSIBLE"

/** A profile that just unlocked can list its apps a little later; read again after these delays. */
private val PROFILE_RETRY_MS = longArrayOf(400, 1_500, 4_000)

data class PackageRemoval(
    val packageName: String,
    val userSerial: Long,
)

private data class Snapshot(
    val apps: List<App>,
    val profiles: List<ProfileState>,
)

/**
 * Every launchable activity across the user's profiles, kept warm in memory and rebuilt off the
 * main thread only when a package or profile changes. Blink itself is excluded.
 *
 * Privacy filter: [apps] never contains hidden apps or apps of a paused work profile, so search,
 * the arc and the log never see them. [allApps] (Settings → hidden apps) does.
 */
@Singleton
class AppsRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val launcherApps: LauncherApps,
        private val userManager: UserManager,
        overrides: AppOverridesRepository,
        @ApplicationScope scope: CoroutineScope,
    ) : UserSerials {
        @Volatile
        private var infos: Map<AppKey, LauncherActivityInfo> = emptyMap()

        private val _packageChanges = MutableSharedFlow<String>(extraBufferCapacity = 64)

        // Changed packages wait here until the app list (and its LauncherActivityInfos) is re-read,
        // so icon reloads never see the info of an APK that was just replaced.
        private val pendingChanges =
            java.util.concurrent.ConcurrentHashMap
                .newKeySet<String>()
        private val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Read every profile again, e.g. when Blink comes back from the private space unlock screen. */
        fun refresh() {
            refreshes.tryEmit(Unit)
        }

        /** Package names whose activities or icons may have changed. */
        val packageChanges: SharedFlow<String> = _packageChanges.asSharedFlow()

        private val _packageRemovals = MutableSharedFlow<PackageRemoval>(extraBufferCapacity = 64)

        /** Packages uninstalled from a profile (not updates, not an unmounted SD card). */
        val packageRemovals: SharedFlow<PackageRemoval> = _packageRemovals.asSharedFlow()

        private val snapshot: StateFlow<Snapshot> =
            callbackFlow {
                val callback =
                    object : LauncherApps.Callback() {
                        fun changed(vararg packages: String) {
                            pendingChanges += packages
                            trySend(Unit)
                        }

                        // Only a real uninstall: an update calls onPackageChanged instead.
                        override fun onPackageRemoved(
                            packageName: String,
                            user: UserHandle,
                        ) {
                            changed(packageName)
                            val serial = serialOf(user)
                            if (serial >= 0) _packageRemovals.tryEmit(PackageRemoval(packageName, serial))
                        }

                        override fun onPackageAdded(
                            packageName: String,
                            user: UserHandle,
                        ) = changed(packageName)

                        override fun onPackageChanged(
                            packageName: String,
                            user: UserHandle,
                        ) = changed(packageName)

                        override fun onPackagesAvailable(
                            packageNames: Array<out String>,
                            user: UserHandle,
                            replacing: Boolean,
                        ) = changed(*packageNames)

                        override fun onPackagesUnavailable(
                            packageNames: Array<out String>,
                            user: UserHandle,
                            replacing: Boolean,
                        ) = changed(*packageNames)
                    }
                var retries: Job? = null
                val profileReceiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            context: Context,
                            intent: Intent,
                        ) {
                            trySend(Unit)
                            // Right after an unlock the profile may still report quiet mode or no apps.
                            retries?.cancel()
                            retries =
                                launch {
                                    for (wait in PROFILE_RETRY_MS) {
                                        delay(wait)
                                        trySend(Unit)
                                    }
                                }
                        }
                    }
                val filter =
                    IntentFilter().apply {
                        addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                        addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                        addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
                        addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
                        addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
                        // Private space lock/unlock (Android 15+).
                        addAction(ACTION_PROFILE_AVAILABLE)
                        addAction(ACTION_PROFILE_UNAVAILABLE)
                        addAction(ACTION_PROFILE_ACCESSIBLE)
                        addAction(ACTION_PROFILE_INACCESSIBLE)
                        addAction(Intent.ACTION_USER_UNLOCKED)
                    }
                launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
                ContextCompat.registerReceiver(context, profileReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                send(Unit)
                launch { refreshes.collect { trySend(Unit) } }
                awaitClose {
                    launcherApps.unregisterCallback(callback)
                    context.unregisterReceiver(profileReceiver)
                }
            }.conflate()
                // A failed read (Binder overflow, a profile going away) keeps the last good list.
                .map {
                    // Taken before the read, so every package reported here was changed before
                    // loadAll started. One that changes during the read stays pending: its callback
                    // queues another pass, which reads it again and reports it then.
                    val changed = takePendingChanges()
                    val loaded = runCatching { loadAll() }.getOrNull()
                    if (loaded == null) {
                        // Kept for the next successful read, so their icons still reload.
                        pendingChanges += changed
                    } else {
                        changed.forEach { _packageChanges.tryEmit(it) }
                    }
                    loaded
                }.filterNotNull()
                .flowOn(Dispatchers.Default)
                .stateIn(scope, SharingStarted.Eagerly, Snapshot(emptyList(), emptyList()))

        val profiles: StateFlow<List<ProfileState>> =
            snapshot.map { it.profiles }.stateIn(scope, SharingStarted.Eagerly, emptyList())

        /** Every app with renames applied, including hidden and paused ones. */
        val allApps: StateFlow<ImmutableList<App>> =
            combine(snapshot, overrides.overrides) { snap, over -> applyOverrides(snap.apps, over) }
                .flowOn(Dispatchers.Default)
                .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

        val hiddenKeys: StateFlow<Set<String>> =
            overrides.overrides
                .map { over ->
                    over.values
                        .filter { it.hidden }
                        .map { it.appKey }
                        .toSet()
                }.stateIn(scope, SharingStarted.Eagerly, emptySet())

        /** What Blink shows and learns from. */
        val apps: StateFlow<ImmutableList<App>> =
            combine(allApps, hiddenKeys, profiles) { all, hidden, profiles ->
                val paused = profiles.filter { it.paused }.map { it.userSerial }.toSet()
                all.filter { it.key.flatten() !in hidden && it.key.userSerial !in paused }.toImmutableList()
            }.flowOn(Dispatchers.Default)
                .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

        private fun takePendingChanges(): List<String> {
            val changed = pendingChanges.toList()
            pendingChanges.removeAll(changed.toSet())
            return changed
        }

        fun activityInfo(key: AppKey): LauncherActivityInfo? = infos[key]

        override fun userFor(serial: Long): UserHandle? = systemCall(null) { userManager.getUserForSerialNumber(serial) }

        override fun serialOf(user: UserHandle): Long = systemCall(-1L) { userManager.getSerialNumberForUser(user) }

        private fun isPrivateProfile(user: UserHandle): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return false
            return runCatching {
                launcherApps.getLauncherUserInfo(user)?.userType ==
                    UserManager.USER_TYPE_PROFILE_PRIVATE
            }.getOrDefault(false)
        }

        /** Pause or resume the work profile, or lock/unlock private space. Allowed for the default home app. */
        fun setWorkPaused(
            serial: Long,
            paused: Boolean,
        ): Boolean {
            val user = userFor(serial) ?: return false
            return runCatching { userManager.requestQuietModeEnabled(paused, user) }.getOrDefault(false)
        }

        private fun loadAll(): Snapshot {
            val me = Process.myUserHandle()
            val byKey = HashMap<AppKey, LauncherActivityInfo>()
            val list = ArrayList<App>()
            val profiles = ArrayList<ProfileState>()
            for (user in launcherApps.profiles) { // system-call-ok: loadAll runs in runCatching; a failure keeps the last good list
                // One unreadable profile is skipped, not the whole app list.
                val serial = systemCall(-1L) { userManager.getSerialNumberForUser(user) }
                if (serial < 0) continue
                val isPrivate = user != me && isPrivateProfile(user)
                val isWork = user != me && !isPrivate
                val paused = user != me && runCatching { userManager.isQuietModeEnabled(user) }.getOrDefault(false)
                profiles += ProfileState(serial, isWork, paused, isPrivate)
                val activities = runCatching { launcherApps.getActivityList(null, user) }.getOrDefault(emptyList())
                for (info in activities) {
                    val component = info.componentName
                    if (component.packageName == context.packageName) continue
                    val key = AppKey(component.packageName, component.className, serial)
                    byKey[key] = info
                    list += App(key, info.label.toString(), isWorkProfile = isWork, isPrivate = isPrivate)
                }
            }
            infos = byKey
            return Snapshot(list, profiles)
        }

        private fun applyOverrides(
            apps: List<App>,
            overrides: Map<String, AppOverrideEntity>,
        ): ImmutableList<App> {
            val collator = Collator.getInstance()
            return apps
                .map { app -> overrides[app.key.flatten()]?.customLabel?.let { app.copy(label = it) } ?: app }
                .sortedWith(compareBy<App> { ScriptIndex.of(it.label) }.thenBy(collator) { it.label })
                .toImmutableList()
        }
    }
