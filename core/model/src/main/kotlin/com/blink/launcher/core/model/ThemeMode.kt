package com.blink.launcher.core.model

/** Appearance chosen in Settings → Look. [System] follows the device's light/dark setting. */
enum class ThemeMode { System, Light, Dark, Black }

/** Where colors come from: the Google palette, or the wallpaper (dynamic color). */
enum class Palette { Google, Wallpaper }
