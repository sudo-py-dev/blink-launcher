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

/**
 * Fixed phrasings for media, weather, navigation, nearby places and volume, used when the model
 * abstains. Hebrew prefixes may be glued to the next word ("נווט לחיפה", "מזג האוויר בחיפה").
 */
object VoiceMediaCommands {
    private val volume: Map<String, VolumeChange> =
        (
            listOf(
                "volume up",
                "turn up the volume",
                "louder",
                "increase the volume",
                "raise the volume",
                "make it louder",
                "turn it up",
                "unmute",
                "תגביר",
                "תגבירי",
                "תגביר את הווליום",
                "תעלה את הווליום",
                "יותר חזק",
                "תגביר את הקול",
                "ווליום למעלה",
                "בטל השתקה",
                "תבטל את ההשתקה",
                "громче",
                "plus fort",
                "monte le son",
                "大声点",
                "调高音量",
            ).map { it to VolumeChange.Up } +
                listOf(
                    "volume down",
                    "turn down the volume",
                    "quieter",
                    "lower the volume",
                    "decrease the volume",
                    "make it quieter",
                    "turn it down",
                    "too loud",
                    "תנמיך",
                    "תנמיכי",
                    "תנמיך את הווליום",
                    "תוריד את הווליום",
                    "יותר חלש",
                    "תנמיך את הקול",
                    "ווליום למטה",
                    "חזק מדי",
                    "тише",
                    "moins fort",
                    "baisse le son",
                    "小声点",
                    "调低音量",
                ).map { it to VolumeChange.Down } +
                listOf(
                    "mute",
                    "mute the sound",
                    "mute the volume",
                    "turn off the sound",
                    "sound off",
                    "השתק",
                    "תשתיק",
                    "תשתיקי",
                    "השתקה",
                    "תכבה את הקול",
                    "תכבה את הסאונד",
                    "תשתיק את המוזיקה",
                    "выключи звук",
                    "coupe le son",
                    "静音",
                ).map { it to VolumeChange.Mute }
        ).associate { (phrase, change) -> VoiceCommands.key(phrase) to change }

    private val weatherHere =
        listOf(
            "will it rain today",
            "is it going to rain",
            "is it going to rain today",
            "what's the temperature outside",
            "is it cold outside",
            "יירד גשם היום",
            "יהיה גשם היום",
            "ירד גשם היום",
            "כמה מעלות בחוץ",
            "כמה מעלות",
            "קר בחוץ",
            "חם בחוץ",
            "weather",
            "what's the weather",
            "what is the weather",
            "how's the weather",
            "weather today",
            "what's the weather today",
            "weather forecast",
            "the weather",
            "מזג האוויר",
            "מזג אוויר",
            "מה מזג האוויר",
            "מה מזג האוויר היום",
            "איך מזג האוויר",
            "איך מזג האוויר היום",
            "תחזית מזג אוויר",
            "какая погода",
            "météo",
            "天气怎么样",
        ).map(VoiceCommands::key).toSet()

    private val weatherPrefixes =
        listOf(
            "weather in",
            "weather for",
            "forecast for",
            "what's the weather in",
            "what is the weather in",
            "how's the weather in",
            "what's the weather like in",
            "temperature in",
            "מזג האוויר ב",
            "מזג אוויר ב",
            "מה מזג האוויר ב",
            "איך מזג האוויר ב",
            "מזג אוויר ל",
            "תחזית ל",
            "погода в",
            "la météo à",
        )

    private val navigatePrefixes =
        listOf(
            "how do i get to",
            "איך מגיעים ל",
            "איך מגיעים אל",
            "תעשה לי ניווט ל",
            "navigate to",
            "navigate me to",
            "directions to",
            "get directions to",
            "drive to",
            "start navigation to",
            "נווט ל",
            "תנווט ל",
            "תנווטי ל",
            "ניווט ל",
            "תנווט אותי ל",
            "הוראות הגעה ל",
            "תתחיל ניווט ל",
        )

    private val playAnything =
        listOf(
            "play music",
            "play some music",
            "תנגן מוזיקה",
            "תשמיע מוזיקה",
            "תשמיע לי מוזיקה",
            "תדליק מוזיקה",
            "נגן מוזיקה",
        ).map(VoiceCommands::key).toSet()

    private val playPrefixes =
        listOf(
            "play",
            "put on",
            "i want to listen to",
            "listen to",
            "let me hear",
            "תשמיע לי",
            "תנגן לי",
            "תנגן",
            "תנגני",
            "נגן",
            "תשמיע",
            "תשמיעי",
            "אני רוצה לשמוע",
            "בא לי לשמוע",
        )

    /** "Take me to Tel Aviv" opens an app called that; only with a maps app named is it a drive. */
    private val navigateWithAppPrefixes = listOf("take me to", "קח אותי ל", "תיקח אותי ל", "תקח אותי ל", "תביא אותי ל")

    /** App names that start with "play": said alone they open the app, not a song. */
    private val playApps = listOf("play store", "play games", "play books", "play market", "play movies").map(VoiceCommands::key)

    private val nearbySuffixes =
        listOf(
            "near me",
            "nearby",
            "around here",
            "close by",
            "קרוב אליי",
            "קרוב אלי",
            "בסביבה",
            "באזור",
            "הכי קרובה",
            "הכי קרובים",
            "הכי קרובות",
            "הכי קרוב",
            "קרוב לכאן",
        )
    private val nearbyLeads =
        listOf(
            "find me a",
            "find me",
            "find a",
            "find the",
            "find",
            "is there a",
            "is there",
            "where is the nearest",
            "where's the nearest",
            "תמצא לי",
            "תמצאי לי",
            "תמצא",
            "תמצאי",
            "איפה יש",
            "איפה",
            "יש",
        )
    private val nearbyPrefixes = listOf("where is the nearest", "where's the nearest", "nearest", "the nearest")

    /** A request that names a search ("search for pizza near me") stays a web search. */
    private val searchVerbs = setOf("search", "google", "look", "חפש", "תחפש", "תחפשי", "חפשי", "גגל", "תגגל").map(VoiceCommands::key)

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

    /** Words of [raw] after the [prefix] words; a final Hebrew ל/ב may be glued to the next word. */
    private fun after(
        raw: String,
        prefix: String,
    ): String? {
        val words = Regex("[\\p{L}\\p{N}\\p{M}'’״\"-]+").findAll(raw).map { it.value }.toList()
        val parts = VoiceCommands.key(prefix).split(' ')
        val glue = parts.last().takeIf { it == "ל" || it == "ב" }
        val whole = (if (glue != null) parts.dropLast(1) else parts).joinToString(" ")
        // Compared as normalized text: one spoken word can normalize to two ("what's" → "what s").
        val taken = (1..words.size).firstOrNull { VoiceCommands.key(words.take(it).joinToString(" ")) == whole } ?: return null
        var rest = words.drop(taken)
        if (glue != null) {
            val first = rest.firstOrNull() ?: return null
            rest =
                when {
                    VoiceCommands.key(first) == glue -> rest.drop(1)
                    first.startsWith(glue) && first.length > 1 -> listOf(first.drop(1)) + rest.drop(1)
                    else -> return null
                }
        }
        return rest.joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    fun match(input: String): VoiceCommand? {
        val raw = VoiceCommands.stripFillers(input)
        val text = VoiceCommands.key(raw)
        if (text.isEmpty()) return null
        volume[text]?.let { return VoiceCommand.Volume(it) }
        if (text in weatherHere) return VoiceCommand.Weather(null)
        if (text in playAnything) return VoiceCommand.Play(null, null)
        for (prefix in weatherPrefixes.sortedByDescending { it.length }) {
            after(raw, prefix)?.let { return VoiceCommand.Weather(it) }
        }
        for (prefix in navigatePrefixes.sortedByDescending { it.length }) {
            after(raw, prefix)?.let {
                val (destination, app) = splitNavigationApp(it)
                if (destination.isNotEmpty()) return VoiceCommand.Navigate(destination, app)
            }
        }
        for (prefix in navigateWithAppPrefixes) {
            after(raw, prefix)?.let {
                val (destination, app) = splitNavigationApp(it)
                if (app != null && destination.isNotEmpty()) return VoiceCommand.Navigate(destination, app)
            }
        }
        nearby(raw, text)?.let { return VoiceCommand.Nearby(it) }
        if (playApps.any { text == it || text.startsWith("$it ") }) return null
        for (prefix in playPrefixes.sortedByDescending { it.length }) {
            after(raw, prefix)?.let {
                val (query, app) = splitMediaApp(it)
                return VoiceCommand.Play(query.takeIf(String::isNotEmpty), app)
            }
        }
        return null
    }

    private fun nearby(
        raw: String,
        text: String,
    ): String? {
        if (text.substringBefore(' ') in searchVerbs) return null
        for (prefix in nearbyPrefixes) after(raw, prefix)?.let { return it }
        val suffix = nearbySuffixes.map(VoiceCommands::key).firstOrNull { text.endsWith(" $it") } ?: return null
        var place = text.removeSuffix(" $suffix").trim()
        for (lead in nearbyLeads.map(VoiceCommands::key)) {
            if (place.startsWith("$lead ")) {
                place = place.removePrefix("$lead ").trim()
                break
            }
        }
        return place.takeIf { it.isNotEmpty() }
    }
}
