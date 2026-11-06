package com.blink.launcher.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode

/** Generous Google-style rounding: pill buttons and search bar, 24–32 dp cards and sheets. */
private val BlinkShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

/**
 * Material 3 with either Google's palette (default) or the wallpaper-derived dynamic scheme.
 * Uses the system font; Blink bundles no fonts.
 */
@Composable
fun BlinkTheme(
    mode: ThemeMode = ThemeMode.System,
    palette: Palette = Palette.Google,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark =
        when (mode) {
            ThemeMode.Light -> false
            ThemeMode.Dark, ThemeMode.Black -> true
            ThemeMode.System -> isSystemInDarkTheme()
        }
    val base =
        when (palette) {
            Palette.Google -> if (dark) GoogleDark else GoogleLight
            Palette.Wallpaper -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
    val scheme = if (mode == ThemeMode.Black) base.toBlack() else base
    CompositionLocalProvider(LocalBlinkTokens provides BlinkTokens()) {
        MaterialTheme(colorScheme = scheme, shapes = BlinkShapes, content = content)
    }
}

/** Access point for tokens: `BlinkTheme.tokens.spaceL`. */
object BlinkTheme {
    val tokens: BlinkTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalBlinkTokens.current
}

/** OLED black: pure-black backgrounds and surfaces, accents kept. */
private fun ColorScheme.toBlack(): ColorScheme =
    copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0A0A0A),
        surfaceContainer = Color(0xFF121212),
    )
