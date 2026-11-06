package com.blink.launcher.core.data.dock

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.datastore.core.DataStore
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.IconOrder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** Dock contents as flattened [AppKey]s; null until the user first changes it (defaults are used). */
@Serializable
data class DockConfig(
    val keys: List<String>? = null,
)

@Singleton
class DockRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: DataStore<DockConfig>,
        private val apps: AppsRepository,
    ) {
        val dock: Flow<ImmutableList<App>> =
            combine(store.data, apps.apps) { config, all ->
                val byKey = all.associateBy { it.key.flatten() }
                (config.keys ?: defaultKeys(all)).mapNotNull(byKey::get).toImmutableList()
            }

        suspend fun add(key: AppKey) = edit { keys -> if (key.flatten() in keys || keys.size >= MAX_SLOTS) keys else keys + key.flatten() }

        suspend fun place(
            key: AppKey,
            index: Int,
        ): Boolean {
            var placed = false
            edit { keys ->
                val updated = IconOrder.place(keys, key.flatten(), index, MAX_SLOTS)
                placed = updated != null
                updated ?: keys
            }
            return placed
        }

        suspend fun remove(key: AppKey) = edit { keys -> keys - key.flatten() }

        private suspend fun edit(change: (List<String>) -> List<String>) {
            store.updateData { config -> DockConfig(change(config.keys ?: defaultKeys(apps.apps.value))) }
        }

        /** Phone, messages, browser, camera: the user's default app for each, when it has one. */
        private fun defaultKeys(all: List<App>): List<String> {
            val intents =
                listOf(
                    Intent(Intent.ACTION_DIAL),
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
                    Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                )
            val pm = context.packageManager
            return intents
                .mapNotNull { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
                .distinct()
                .mapNotNull { pkg ->
                    all.firstOrNull { it.key.packageName == pkg && !it.isWorkProfile }?.key?.flatten()
                }
        }

        companion object {
            const val MAX_SLOTS = 6
        }
    }
