package com.blink.launcher.feature.launcher.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** Settings → Launch → Haptics. */
val LocalHapticsEnabled = compositionLocalOf { true }

/** Compose haptics that respect the user's setting. */
@Composable
fun rememberBlinkHaptics(): HapticFeedback {
    val system = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    return remember(system, enabled) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (enabled) system.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
}
