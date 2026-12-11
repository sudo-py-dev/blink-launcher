package com.blink.launcher.core.data.shortcuts

import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.flow.throttleLatest
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.ShortcutKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App shortcuts. LauncherApps only answers while Blink is the default home
 * (hasShortcutHostPermission); until then everything here is empty.
 */
@Singleton
class ShortcutsRepository
    @Inject
    constructor(
        private val launcherApps: LauncherApps,
        private val apps: AppsRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val infos = ConcurrentHashMap<ShortcutKey, ShortcutInfo>()

        /**
         * Dynamic + manifest shortcuts of all visible apps: the search index for shortcuts.
         * Messaging apps republish their conversation shortcuts on nearly every message, so
         * changes are read at most once per [SETTLE_MS]: the latest change waits, none is lost,
         * and a steady stream of messages cannot keep the list from updating.
         */
        val all: StateFlow<ImmutableList<AppShortcut>> =
            combine(changes().throttleLatest(SETTLE_MS), apps.apps) { _, visible ->
                val visibleKeys = visible.map { it.key }.toSet()
                if (!hasHostPermission()) return@combine persistentListOf()
                val published =
                    systemCall(emptyList()) { launcherApps.profiles }
                        .flatMap { user -> query(ShortcutQuery().setQueryFlags(PUBLISHED), user) }
                // Forget shortcuts the apps no longer publish (old conversations, removed apps);
                // a pinned one dropped here is looked up again when its icon is next drawn.
                infos.keys.retainAll(published.mapTo(hashSetOf()) { it.key })
                published.filter { it.appKey in visibleKeys }.toImmutableList()
            }.conflate()
                .flowOn(Dispatchers.Default)
                .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

        fun hasHostPermission(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

        /** Up to [limit] shortcuts for the long-press popup, in the app's own rank order. */
        suspend fun forApp(
            key: AppKey,
            limit: Int = MAX_POPUP,
        ): List<AppShortcut> =
            withContext(Dispatchers.Default) {
                if (!hasHostPermission()) return@withContext emptyList()
                val user = apps.userFor(key.userSerial) ?: return@withContext emptyList()
                val q =
                    ShortcutQuery()
                        .setPackage(key.packageName)
                        .setActivity(android.content.ComponentName(key.packageName, key.className))
                        .setQueryFlags(PUBLISHED)
                query(q, user).take(limit)
            }

        /** Resolves a pinned shortcut (home item) so its icon can be drawn; null when it is gone. */
        suspend fun resolvePinned(key: ShortcutKey): ShortcutInfo? =
            infos[key] ?: withContext(Dispatchers.Default) {
                val user = apps.userFor(key.userSerial) ?: return@withContext null
                val q =
                    ShortcutQuery()
                        .setPackage(key.packageName)
                        .setShortcutIds(listOf(key.id))
                        .setQueryFlags(PUBLISHED or ShortcutQuery.FLAG_MATCH_PINNED)
                runCatching { launcherApps.getShortcuts(q, user) }.getOrNull()?.firstOrNull()?.also { infos[key] = it }
            }

        suspend fun pin(key: ShortcutKey): Boolean =
            withContext(Dispatchers.Default) {
                val user = apps.userFor(key.userSerial) ?: return@withContext false
                systemCall(false) {
                    val existing =
                        launcherApps
                            .getShortcuts(
                                ShortcutQuery().setPackage(key.packageName).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED),
                                user,
                            ).orEmpty()
                            .map { it.id }
                    launcherApps.pinShortcuts(key.packageName, (existing + key.id).distinct(), user)
                    true
                }
            }

        fun info(key: ShortcutKey): ShortcutInfo? = infos[key]

        fun start(
            key: ShortcutKey,
            origin: LaunchOrigin?,
        ): Boolean {
            val user = apps.userFor(key.userSerial) ?: return false
            return runCatching {
                launcherApps.startShortcut(key.packageName, key.id, origin?.bounds, origin?.toBundle(), user)
            }.isSuccess
        }

        /** Remembers a shortcut pinned through a PinItemRequest so its icon is available at once. */
        fun remember(info: ShortcutInfo): AppShortcut {
            val shortcut = info.toModel()
            infos[shortcut.key] = info
            return shortcut
        }

        private fun query(
            q: ShortcutQuery,
            user: UserHandle,
        ): List<AppShortcut> =
            runCatching { launcherApps.getShortcuts(q, user) }
                .getOrNull()
                .orEmpty()
                .filter { it.isEnabled }
                .sortedBy { it.rank }
                .map(::remember)

        private fun ShortcutInfo.toModel(): AppShortcut {
            val serial = apps.serialOf(userHandle)
            val appKey = activity?.let { AppKey(it.packageName, it.className, serial) }
            return AppShortcut(
                ShortcutKey(`package`, id, serial),
                shortLabel?.toString().orEmpty(),
                longLabel?.toString(),
                appKey,
            )
        }

        private fun changes() =
            callbackFlow {
                val callback =
                    object : LauncherApps.Callback() {
                        override fun onPackageRemoved(
                            packageName: String,
                            user: UserHandle,
                        ) {
                            trySend(Unit)
                        }

                        override fun onPackageAdded(
                            packageName: String,
                            user: UserHandle,
                        ) {
                            trySend(Unit)
                        }

                        override fun onPackageChanged(
                            packageName: String,
                            user: UserHandle,
                        ) {
                            trySend(Unit)
                        }

                        override fun onPackagesAvailable(
                            packageNames: Array<out String>,
                            user: UserHandle,
                            replacing: Boolean,
                        ) {
                            trySend(Unit)
                        }

                        override fun onPackagesUnavailable(
                            packageNames: Array<out String>,
                            user: UserHandle,
                            replacing: Boolean,
                        ) {
                            trySend(Unit)
                        }

                        override fun onShortcutsChanged(
                            packageName: String,
                            shortcuts: MutableList<ShortcutInfo>,
                            user: UserHandle,
                        ) {
                            trySend(Unit)
                        }
                    }
                launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
                send(Unit)
                awaitClose { launcherApps.unregisterCallback(callback) }
            }

        private companion object {
            const val PUBLISHED = ShortcutQuery.FLAG_MATCH_DYNAMIC or ShortcutQuery.FLAG_MATCH_MANIFEST
            const val MAX_POPUP = 4
            const val SETTLE_MS = 1_500L
        }
    }
