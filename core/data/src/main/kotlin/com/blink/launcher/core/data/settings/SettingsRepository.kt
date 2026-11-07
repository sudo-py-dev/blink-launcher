package com.blink.launcher.core.data.settings

import androidx.datastore.core.DataStore
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.ArcHold
import com.blink.launcher.core.model.AutoOpen
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeButtonAction
import com.blink.launcher.core.model.IconLook
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.model.VoiceGender
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** All of Blink's settings (the plan caps them at 25). */
@Serializable
data class BlinkSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val palette: Palette = Palette.Google,
    /** Older versions' themed-icons switch; read through [iconStyle]. */
    val themedIcons: Boolean = false,
    val iconLook: IconLook = IconLook.Original,
    val iconShape: IconShape = IconShape.Squircle,
    val gridPreset: GridPreset = GridPreset.Standard,
    val leftHanded: Boolean = false,
    val contactsInSearch: Boolean = true,
    val directCalls: Boolean = false,
    /** Opt-in to the configured speech provider, which may use the network. */
    val deviceSpeech: Boolean = false,
    val notificationDots: Boolean = true,
    val onboardingDone: Boolean = false,
    /** Package of an ADW/Nova icon pack, or null for app icons. */
    val iconPack: String? = null,
    /** Retired: the suggestion row now shows only with TalkBack. Kept so old settings still load. */
    val predictionRow: Boolean = false,
    val autoOpen: AutoOpen = AutoOpen.Learned,
    /** Swipe up shows the keyboard at once (search first); off shows the app list to browse. */
    val keyboardOnOpen: Boolean = true,
    val arcHold: ArcHold = ArcHold.Quick,
    val haptics: Boolean = true,
    val drawerOrder: List<String> = emptyList(),
    val drawerLayout: DrawerLayout = DrawerLayout.List,
    val appsGrid: AppsGrid = AppsGrid.G4x6,
    val homeButton: HomeButtonAction = HomeButtonAction.Drawer,
    /** The "Suggested" row of 5 apps at the top of the app drawer. */
    val drawerSuggestions: Boolean = true,
    val drawerTransparent: Boolean = true,
    /** The voice that asks "Call Dana?" and says answers aloud. */
    val answerVoice: VoiceGender = VoiceGender.Female,
) {
    /** The built-in style in effect, counting the old themed-icons switch. */
    val iconStyle: IconLook get() = if (iconLook == IconLook.Original && themedIcons) IconLook.Themed else iconLook
}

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
