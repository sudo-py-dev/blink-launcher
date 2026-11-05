package com.blink.launcher.feature.launcher.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.dots.NotificationDotsRepository
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.system.HomeRoleRepository
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.GridPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Settings, onboarding and the app shell's theme all read from here. */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val workspace: WorkspaceRepository,
        private val overrides: AppOverridesRepository,
        private val contacts: ContactsRepository,
        private val dots: NotificationDotsRepository,
        private val homeRole: HomeRoleRepository,
        apps: AppsRepository,
    ) : ViewModel() {
        /** Null until the first read, so the shell does not flash onboarding. */
        val state: StateFlow<BlinkSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        val hiddenApps: StateFlow<ImmutableList<App>> =
            combine(apps.allApps, apps.hiddenKeys) { all, hidden -> all.filter { it.key.flatten() in hidden }.toImmutableList() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), persistentListOf())

        fun update(change: (BlinkSettings) -> BlinkSettings) {
            viewModelScope.launch { settings.update(change) }
        }

        fun setGrid(preset: GridPreset) {
            viewModelScope.launch {
                settings.update { it.copy(gridPreset = preset) }
                workspace.reflow(preset)
            }
        }

        fun unhide(app: App) {
            viewModelScope.launch { overrides.setHidden(app.key, false) }
        }

        fun resetLearning() {
            viewModelScope.launch { overrides.resetLearning() }
        }

        fun onContactsPermissionResult() = contacts.onPermissionChanged()

        fun dotsAccessGranted(): Boolean = dots.isAccessGranted()

        fun dotsAccessIntent(): Intent = dots.accessSettingsIntent()

        fun isDefaultHome(): Boolean = homeRole.isDefaultHome()

        fun requestDefaultHomeIntent(): Intent? = homeRole.requestDefaultHomeIntent()

        fun completeOnboarding(preset: GridPreset) {
            viewModelScope.launch {
                settings.update { it.copy(gridPreset = preset, onboardingDone = true) }
                workspace.reflow(preset)
            }
        }

        private companion object {
            const val STOP_MS = 5_000L
        }
    }
