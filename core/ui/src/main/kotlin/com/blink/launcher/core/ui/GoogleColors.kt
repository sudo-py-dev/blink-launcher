package com.blink.launcher.core.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** The four Google accent colors, for avatars and action icons. */
object GoogleColors {
    val Blue = Color(0xFF4285F4)
    val Red = Color(0xFFEA4335)
    val Yellow = Color(0xFFFBBC04)
    val Green = Color(0xFF34A853)

    val accents = listOf(Blue, Red, Yellow, Green)

    /** A stable accent for a name, so the same contact always gets the same color. */
    fun accentFor(key: String): Color = accents[(key.hashCode() and Int.MAX_VALUE) % accents.size]
}

/** Google's Material 3 palette: Google Blue primary, neutral greys, green tertiary, Google red errors. */
internal val GoogleLight: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF0B57D0),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD3E3FD),
        onPrimaryContainer = Color(0xFF041E49),
        secondary = Color(0xFF00639B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFC2E7FF),
        onSecondaryContainer = Color(0xFF001D35),
        tertiary = Color(0xFF146C2E),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC4EED0),
        onTertiaryContainer = Color(0xFF072711),
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        background = Color.White,
        onBackground = Color(0xFF1F1F1F),
        surface = Color.White,
        onSurface = Color(0xFF1F1F1F),
        surfaceVariant = Color(0xFFE1E3E1),
        onSurfaceVariant = Color(0xFF444746),
        surfaceTint = Color(0xFF0B57D0),
        outline = Color(0xFF747775),
        outlineVariant = Color(0xFFC4C7C5),
        surfaceDim = Color(0xFFD3DBE5),
        surfaceBright = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF8FAFD),
        surfaceContainer = Color(0xFFF0F4F9),
        surfaceContainerHigh = Color(0xFFE9EEF6),
        surfaceContainerHighest = Color(0xFFDDE3EA),
        inverseSurface = Color(0xFF303030),
        inverseOnSurface = Color(0xFFF2F2F2),
        inversePrimary = Color(0xFFA8C7FA),
    )

internal val GoogleDark: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFA8C7FA),
        onPrimary = Color(0xFF062E6F),
        primaryContainer = Color(0xFF0842A0),
        onPrimaryContainer = Color(0xFFD3E3FD),
        secondary = Color(0xFF7FCFFF),
        onSecondary = Color(0xFF003355),
        secondaryContainer = Color(0xFF004A77),
        onSecondaryContainer = Color(0xFFC2E7FF),
        tertiary = Color(0xFF6DD58C),
        onTertiary = Color(0xFF0A3818),
        tertiaryContainer = Color(0xFF0F5223),
        onTertiaryContainer = Color(0xFFC4EED0),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        background = Color(0xFF131314),
        onBackground = Color(0xFFE3E3E3),
        surface = Color(0xFF131314),
        onSurface = Color(0xFFE3E3E3),
        surfaceVariant = Color(0xFF444746),
        onSurfaceVariant = Color(0xFFC4C7C5),
        surfaceTint = Color(0xFFA8C7FA),
        outline = Color(0xFF8E918F),
        outlineVariant = Color(0xFF444746),
        surfaceDim = Color(0xFF131314),
        surfaceBright = Color(0xFF37393B),
        surfaceContainerLowest = Color(0xFF0E0E0E),
        surfaceContainerLow = Color(0xFF1B1B1B),
        surfaceContainer = Color(0xFF1E1F20),
        surfaceContainerHigh = Color(0xFF282A2C),
        surfaceContainerHighest = Color(0xFF333537),
        inverseSurface = Color(0xFFE3E3E3),
        inverseOnSurface = Color(0xFF303030),
        inversePrimary = Color(0xFF0B57D0),
    )
