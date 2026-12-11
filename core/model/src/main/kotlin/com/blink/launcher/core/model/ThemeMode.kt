package com.blink.launcher.core.model

/** Appearance chosen in Settings → Look. [System] follows the device's light/dark setting. */
enum class ThemeMode { System, Light, Dark, Black }

/** Where colors come from: Blink, classic Google colors, or wallpaper (dynamic color). */
enum class Palette { Blink, Google, Wallpaper }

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

/** How the app drawer lays out apps. */
enum class DrawerLayout {
    /** A–Z list with letter headers and a fast-scroll rail. */
    List,

    /** A–Z icon grid that scrolls up and down, with letter headers. */
    Grid,

    /** Icon pages that swipe left and right, like Samsung's One UI. */
    Pages,
}

/** Icon grid size for [DrawerLayout.Grid] (columns only) and [DrawerLayout.Pages]. */
enum class AppsGrid(
    val columns: Int,
    val rows: Int,
) {
    G4x5(4, 5),
    G4x6(4, 6),
    G5x5(5, 5),
    G5x6(5, 6),
}

/** What pressing Home does when you are already on the home screen. */
enum class HomeButtonAction {
    /** Open the app drawer (search keyboard follows the "Search on swipe up" setting). */
    Drawer,

    /** Open the drawer with the search keyboard up. */
    Search,

    /** Go back to the first home page. */
    FirstPage,

    /** Pull down the notification shade. */
    Notifications,

    /** Do nothing. */
    Nothing,
}

/** Which voice speaks the voice command's questions and answers. */
enum class VoiceGender {
    Female,
    Male,
}
