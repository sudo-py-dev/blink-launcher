package com.blink.launcher.core.data.settings

import androidx.datastore.core.DataStore
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** All of Blink's settings (the plan caps them at 25). */
@Serializable
data class BlinkSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val themedIcons: Boolean = false,
    val iconShape: IconShape = IconShape.Squircle,
    val gridPreset: GridPreset = GridPreset.Standard,
    val leftHanded: Boolean = false,
    val contactsInSearch: Boolean = true,
    val notificationDots: Boolean = true,
    val onboardingDone: Boolean = false,
)

@Singleton
class SettingsRepository
    @Inject
    constructor(
        private val store: DataStore<BlinkSettings>,
    ) {
        val settings: Flow<BlinkSettings> = store.data

        suspend fun update(change: (BlinkSettings) -> BlinkSettings) {
            store.updateData(change)
        }
    }
