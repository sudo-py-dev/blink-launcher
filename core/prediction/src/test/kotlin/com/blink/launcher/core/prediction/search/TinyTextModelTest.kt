package com.blink.launcher.core.prediction.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TinyTextModelTest {
    private val model = TinyTextModel(listOf("whatsapp" to "WhatsApp", "maps" to "Google Maps", "mail" to "Gmail"))

    @Test fun fitsInstalledVocabularyAndRejectsUnrelatedText() {
        assertEquals("whatsapp", model.suggest("whatsap").firstOrNull())
        assertEquals("maps", model.suggest("google map").firstOrNull())
        assertTrue(model.suggest("delete everything").isEmpty())
        assertTrue(model.suggest("a").isEmpty())
        assertTrue(TinyTextModel<String>(emptyList()).suggest("maps").isEmpty())
    }

    @Test fun aliasRowsDoNotConsumeOtherAppsResultSlots() {
        val matcher =
            SearchMatcher(
                listOf(
                    SearchItem("a", "a", "mail"),
                    SearchItem("a", "a", "mail box"),
                    SearchItem("b", "b", "mail reader"),
                ),
            )
        assertEquals(listOf("a", "b"), matcher.search("mail", limit = 2))
    }

    @Test fun exactLabelWinsOverLearnedPrefixAndTyposSupportTranspositions() {
        val matcher = SearchMatcher(listOf("Maps", "Maps Go", "Spotify").map { SearchItem(it, it, it) })
        assertEquals("Maps", matcher.search("Maps", learned = mapOf("Maps Go" to 100)).first())
        assertEquals(listOf("Spotify"), matcher.search("spotfiy"))
        assertTrue(matcher.search("maps", limit = -1).isEmpty())
    }
}
