package com.blink.launcher.core.model

/** Appearance chosen in Settings → Look. [System] follows the device's light/dark setting. */
enum class ThemeMode { System, Light, Dark, Black }

/** Where colors come from: the Google palette, or the wallpaper (dynamic color). */
enum class Palette { Google, Wallpaper }

/** When search opens a result by itself, without Enter. */
enum class AutoOpen {
    Off,

    /** Only one app matches what you typed. */
    SingleMatch,

    /** One match, or the result you have picked for these letters before (apps and contacts). */
    Learned,
}

/** How long to hold on home before the Blink arc opens. */
enum class ArcHold(
    val millis: Long,
) {
    Quick(120),
    Normal(200),
    Relaxed(320),
}
