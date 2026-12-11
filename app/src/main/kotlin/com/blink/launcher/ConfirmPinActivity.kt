package com.blink.launcher

import android.appwidget.AppWidgetManager
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.data.widgets.WidgetHostRepository
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Accepts "Add to home screen" requests from other apps (pinned shortcuts and widgets) and places
 * them on the first free cell. No UI beyond a toast: the requesting app already asked the user.
 */
@AndroidEntryPoint
class ConfirmPinActivity : ComponentActivity() {
    @Inject lateinit var launcherApps: LauncherApps

    @Inject lateinit var shortcuts: ShortcutsRepository

    @Inject lateinit var widgets: WidgetHostRepository

    @Inject lateinit var workspace: WorkspaceRepository

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pinIntent = intent
        scope.launch {
            withContext(Dispatchers.IO) {
                systemCall(Unit) {
                    acceptPin(pinIntent)
                }
            }
            withContext(Dispatchers.Main) { finish() }
        }
    }

    private suspend fun acceptPin(pinIntent: android.content.Intent) {
        val request = launcherApps.getPinItemRequest(pinIntent)
        if (request != null && request.isValid) {
            when (request.requestType) {
                LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                    val info = request.shortcutInfo
                    if (info != null && request.accept()) {
                        val shortcut = shortcuts.remember(info)
                        workspace.addShortcut(shortcut)
                        withContext(
                            Dispatchers.Main,
                        ) { Toast.makeText(this@ConfirmPinActivity, R.string.pin_added, Toast.LENGTH_SHORT).show() }
                    }
                }

                LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> {
                    val info = request.getAppWidgetProviderInfo(this)
                    val id = widgets.allocate()
                    if (info == null && id != null) widgets.delete(id)
                    if (info != null && id != null) {
                        var placed = false
                        try {
                            val accepted = request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) })
                            if (accepted) {
                                val provider = widgets.toProvider(info)
                                placed = workspace.addWidget(
                                    id,
                                    provider.provider,
                                    provider.userSerial,
                                    provider.spanX,
                                    provider.spanY,
                                    0,
                                ) != null
                                if (placed) {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(this@ConfirmPinActivity, R.string.pin_added, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        } finally {
                            if (!placed) widgets.delete(id)
                        }
                    }
                }
            }
        }
    }
}
