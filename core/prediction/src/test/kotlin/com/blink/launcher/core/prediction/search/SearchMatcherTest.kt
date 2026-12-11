package com.blink.launcher.core.prediction.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchMatcherTest {
    private val labels =
        listOf(
            "WhatsApp",
            "Google Maps",
            "Gmail",
            "Maps.me",
            "Spotify",
            "Settings",
            "Calculator",
            "וויז",
            "מצלמה",
            "YouTube",
        )
    private val matcher = SearchMatcher(labels.map { SearchItem(it, it, it) })

    private fun top(
        query: String,
        learned: Map<String, Int> = emptyMap(),
    ) = matcher.search(query, learned).firstOrNull()

    @Test fun prefix() = assertEquals("Spotify", top("spo"))

    @Test fun wordPrefix() = assertEquals("Google Maps", matcher.search("map").first { it != "Maps.me" })

    @Test fun initials() {
        assertEquals("WhatsApp", top("wa"))
        // A label prefix outranks initials.
        assertEquals(listOf("Gmail", "Google Maps"), matcher.search("gm"))
    }

    @Test fun camelCaseInitials() = assertEquals("YouTube", top("yt"))

    @Test fun typo() = assertEquals("Calculator", top("calxulator"))

    @Test fun shortQueriesHaveNoTypoTolerance() = assertEquals(emptyList(), matcher.search("zpo"))

    @Test fun hebrewTypedOnEnglishLayoutMeansWhatsapp() = assertEquals("WhatsApp", top("'ישאדשפפ"))

    @Test fun englishTypedOnHebrewLayoutFindsHebrewLabel() = assertEquals("מצלמה", top("nmknv"))

    @Test fun finalLettersAndNiqqudFold() {
        assertEquals("מצלמה", top("מצלמ"))
        assertEquals("נמ", TextNormalizer.normalize("ןם"))
        assertEquals("שלומ", TextNormalizer.normalize("שָׁלוֹם"))
    }

    @Test fun diacritics() = assertEquals("cafe", TextNormalizer.normalize("Café"))

    @Test fun learnedChoiceWins() = assertEquals("Maps.me", top("ma", learned = mapOf("Maps.me" to 2)))

    @Test fun priorBreaksTies() {
        val ranked = matcher.search("g", prior = { if (it == "Gmail") 1.0 else 0.0 })
        assertEquals("Gmail", ranked.first())
    }

    @Test fun hebrewPhoneticFindsLatinLabels() {
        assertEquals("Spotify", top("ספוטיפיי"))
        assertEquals("WhatsApp", top("וואטסאפ"))
        assertEquals("YouTube", top("יוטיוב"))
    }

    @Test fun phoneticSkeletons() {
        assertEquals(Phonetic.latinSkeleton("spotify"), Phonetic.hebrewSkeleton("ספוטיפי"))
        assertEquals("", Phonetic.latinSkeleton("אבג"))
    }

    @Test fun blankQuery() = assertEquals(emptyList(), matcher.search("  "))

    @Test fun layoutSwapIsNullWhenNothingChanges() = assertNull(KeyboardLayout.swap("123"))
}
