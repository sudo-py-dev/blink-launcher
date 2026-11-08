package com.blink.launcher.core.prediction.voice

/** Where a song or video plays. */
enum class MediaApp(
    val packageName: String,
) {
    YouTube("com.google.android.youtube"),
    YouTubeMusic("com.google.android.apps.youtube.music"),
    Spotify("com.spotify.music"),
}

enum class NavigationApp(
    val packageName: String,
) {
    Waze("com.waze"),
    GoogleMaps("com.google.android.apps.maps"),
}

enum class VolumeChange { Up, Down, Mute }

/** Resolves app entities from model-selected media and navigation commands. */
object VoiceMediaCommands {
    private val mediaApps =
        listOf(
            "youtube music" to MediaApp.YouTubeMusic,
            "יוטיוב מיוזיק" to MediaApp.YouTubeMusic,
            "youtube" to MediaApp.YouTube,
            "יוטיוב" to MediaApp.YouTube,
            "spotify" to MediaApp.Spotify,
            "ספוטיפיי" to MediaApp.Spotify,
        )
    private val navigationApps =
        listOf(
            "google maps" to NavigationApp.GoogleMaps,
            "גוגל מפות" to NavigationApp.GoogleMaps,
            "גוגל מאפס" to NavigationApp.GoogleMaps,
            "maps" to NavigationApp.GoogleMaps,
            "מפות" to NavigationApp.GoogleMaps,
            "waze" to NavigationApp.Waze,
            "ווייז" to NavigationApp.Waze,
            "וויז" to NavigationApp.Waze,
            "ווז" to NavigationApp.Waze,
        )
    private val joiners = listOf("on", "with", "using", "in", "via", "עם", "דרך", "באמצעות", "ב")

    fun mediaApp(name: String): MediaApp? = app(name, mediaApps)

    fun navigationApp(name: String): NavigationApp? = app(name, navigationApps)

    private fun <T> app(
        name: String,
        apps: List<Pair<String, T>>,
    ): T? {
        val wanted = VoiceCommands.key(name).replace(" ", "")
        return apps
            .firstOrNull { (alias, _) ->
                VoiceCommands.key(alias).replace(" ", "") in listOf(wanted, wanted.removePrefix("ב"))
            }?.second
    }

    /** "עזריאלי בווייז" → ("עזריאלי", Waze); "Queen on Spotify" → ("Queen", Spotify). */
    fun <T> splitApp(
        text: String,
        apps: List<Pair<String, T>>,
    ): Pair<String, T?> {
        val words = text.trim().split(Regex("\\s+"))
        for (take in 2 downTo 1) {
            if (words.size <= take) continue
            val tail = words.takeLast(take).joinToString(" ")
            val found = app(tail, apps) ?: continue
            var rest = words.dropLast(take)
            if (rest.size > 1 && VoiceCommands.key(rest.last()) in joiners) rest = rest.dropLast(1)
            return rest.joinToString(" ") to found
        }
        return text.trim() to null
    }

    /** Also drops Hebrew's object marker: "את אייל גולן ביוטיוב" → ("אייל גולן", YouTube). */
    fun splitMediaApp(text: String): Pair<String, MediaApp?> {
        val (query, app) = splitApp(text, mediaApps)
        return query.removePrefix("את ").trim() to app
    }

    fun splitNavigationApp(text: String) = splitApp(text, navigationApps)
}
