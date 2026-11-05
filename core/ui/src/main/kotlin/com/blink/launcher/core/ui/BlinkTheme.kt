package com.blink.launcher.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.blink.launcher.core.model.ThemeMode

/**
 * Material 3 with the wallpaper-derived dynamic color scheme (always available: minSdk is 31).
 * Uses the system font; Blink bundles no fonts.
 */
@Composable
fun BlinkTheme(
    mode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val scheme =
        when (mode) {
            ThemeMode.Light -> dynamicLightColorScheme(context)
            ThemeMode.Dark -> dynamicDarkColorScheme(context)
            ThemeMode.Black -> dynamicDarkColorScheme(context).toBlack()
            ThemeMode.System -> if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
    CompositionLocalProvider(LocalBlinkTokens provides BlinkTokens()) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Access point for tokens: `BlinkTheme.tokens.spaceL`. */
object BlinkTheme {
    val tokens: BlinkTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalBlinkTokens.current
}

/** OLED black: pure-black backgrounds and surfaces, dynamic accents kept. */
private fun ColorScheme.toBlack(): ColorScheme =
    copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0A0A0A),
    )
