package com.blink.launcher.core.data.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.util.SizeF
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.model.WidgetProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.max

/**
 * The AppWidgetHost and the bind → configure flow. A third-party launcher usually cannot bind
 * silently, so [needsBindPermission] callers launch [bindIntent], then [configure] if needed.
 */
@Singleton
class WidgetHostRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val launcherApps: LauncherApps,
        private val apps: AppsRepository,
    ) {
        private val manager = AppWidgetManager.getInstance(context)
        private val host = AppWidgetHost(context, HOST_ID)
        private var pendingConfigure: CompletableDeferred<Boolean>? = null

        /**
         * Installed widget providers, fetched once per picker visit. The list is large (often 150+
         * entries) and travels over Binder: asking again for every preview overflowed the binder
         * buffer and crashed Blink (BadParcelableException / DeadObjectException).
         */
        @Volatile
        private var providerInfos: List<AppWidgetProviderInfo>? = null
        private val providersLock = Mutex()

        /** Previews decode bitmaps; a few at a time keeps memory and Binder traffic low. */
        private val previewSlots = Semaphore(MAX_PARALLEL_PREVIEWS)

        private suspend fun installed(refresh: Boolean = false): List<AppWidgetProviderInfo> =
            providersLock.withLock {
                providerInfos?.takeUnless { refresh } ?: withContext(Dispatchers.IO) {
                    launcherApps.profiles
                        .flatMap { user -> runCatching { manager.getInstalledProvidersForProfile(user) }.getOrDefault(emptyList()) }
                        .also { providerInfos = it }
                }
            }

        fun startListening() {
            runCatching { host.startListening() }
        }

        fun stopListening() {
            runCatching { host.stopListening() }
        }

        /** Every installed widget, freshly read: called when the picker opens. */
        suspend fun providers(): List<WidgetProvider> {
            val infos = installed(refresh = true)
            return withContext(Dispatchers.Default) {
                infos
                    .mapNotNull { runCatching { toProvider(it) }.getOrNull() }
                    .sortedWith(compareBy({ it.appLabel.lowercase() }, { it.label.lowercase() }))
            }
        }

        fun toProvider(info: AppWidgetProviderInfo): WidgetProvider {
            val pm = context.packageManager
            val appLabel =
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
                    .getOrDefault(info.provider.packageName)
            return WidgetProvider(
                provider = info.provider.flattenToString(),
                userSerial = apps.serialOf(info.profile),
                label = info.loadLabel(pm),
                appLabel = appLabel,
                packageName = info.provider.packageName,
                spanX = spanFor(info.targetCellWidth, info.minWidth),
                spanY = spanFor(info.targetCellHeight, info.minHeight),
                resizable = info.resizeMode != AppWidgetProviderInfo.RESIZE_NONE,
            )
        }

        suspend fun preview(
            provider: WidgetProvider,
            sizePx: Int,
        ): ImageBitmap? {
            val info = info(provider) ?: return null
            return previewSlots.withPermit {
                withContext(Dispatchers.IO) {
                    // A broken provider (bad resources, an uninstall mid-way) must not take the picker down.
                    runCatching {
                        val dpi = context.resources.displayMetrics.densityDpi
                        val drawable =
                            info.loadPreviewImage(context, dpi) ?: info.loadIcon(context, dpi) ?: return@runCatching null
                        val w = drawable.intrinsicWidth.coerceAtLeast(1)
                        val h = drawable.intrinsicHeight.coerceAtLeast(1)
                        val scale = sizePx.toFloat() / max(w, h)
                        drawable
                            .toBitmap(
                                (w * scale).toInt().coerceAtLeast(1),
                                (h * scale).toInt().coerceAtLeast(1),
                            ).asImageBitmap()
                    }.getOrNull()
                }
            }
        }

        /** A new widget id, or null if the system refused (it can, under memory pressure). */
        fun allocate(): Int? = runCatching { host.allocateAppWidgetId() }.getOrNull()

        /** True when the widget was bound without asking (rare for third-party launchers). */
        suspend fun bindIfAllowed(
            appWidgetId: Int,
            provider: WidgetProvider,
        ): Boolean {
            val info = info(provider) ?: return false
            return runCatching {
                manager.bindAppWidgetIdIfAllowed(appWidgetId, info.profile, info.provider, null)
            }.getOrDefault(false)
        }

        suspend fun bindIntent(
            appWidgetId: Int,
            provider: WidgetProvider,
        ): Intent? {
            val info = info(provider) ?: return null
            return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        }

        fun needsConfigure(appWidgetId: Int): Boolean {
            val info = runCatching { manager.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return false
            val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
            return info.configure != null && !optional
        }

        /** Runs the provider's configure activity; completes with its result via [onConfigureResult]. */
        suspend fun configure(
            activity: Activity,
            appWidgetId: Int,
        ): Boolean {
            val deferred = CompletableDeferred<Boolean>()
            pendingConfigure = deferred
            val started =
                runCatching {
                    host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, REQUEST_CONFIGURE, null)
                }.isSuccess
            if (!started) return true
            return deferred.await()
        }

        fun onConfigureResult(
            requestCode: Int,
            resultCode: Int,
        ) {
            if (requestCode != REQUEST_CONFIGURE) return
            pendingConfigure?.complete(resultCode == Activity.RESULT_OK)
            pendingConfigure = null
        }

        fun delete(appWidgetId: Int) {
            runCatching { host.deleteAppWidgetId(appWidgetId) }
        }

        fun createView(
            context: Context,
            appWidgetId: Int,
        ): AppWidgetHostView? {
            val info = runCatching { manager.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
            return runCatching { host.createView(context, appWidgetId, info) }.getOrNull()
        }

        /** Tells the widget its size in dp so it can pick a layout. */
        fun reportSize(
            view: AppWidgetHostView,
            widthDp: Float,
            heightDp: Float,
        ) {
            runCatching { view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp))) }
        }

        /** From the list fetched when the picker opened: no Binder call per widget. */
        private suspend fun info(provider: WidgetProvider): AppWidgetProviderInfo? {
            val component = ComponentName.unflattenFromString(provider.provider) ?: return null
            val user = apps.userFor(provider.userSerial) ?: return null
            return installed().firstOrNull { it.provider == component && it.profile == user }
        }

        /** Launcher3's approximation: n cells span 70·n − 30 dp. */
        private fun spanFor(
            target: Int,
            minPx: Int,
        ): Int {
            if (target > 0) return target
            val dp = minPx / context.resources.displayMetrics.density
            return ceil((dp + CELL_GAP_DP) / CELL_DP).toInt().coerceAtLeast(1)
        }

        companion object {
            const val REQUEST_CONFIGURE = 4_201
            private const val HOST_ID = 1_024
            private const val CELL_DP = 70f
            private const val CELL_GAP_DP = 30f
            private const val MAX_PARALLEL_PREVIEWS = 3
        }
    }
