package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferredLanguageTest {

    @Test
    fun tagsNormaliseToTwoLetterCodes() {
        assertEquals("en", normalizeLanguageTag("eng"))
        assertEquals("en", normalizeLanguageTag("en-US"))
        assertEquals("en", normalizeLanguageTag(" EN_gb "))
        assertEquals("de", normalizeLanguageTag("ger"))
        assertEquals("de", normalizeLanguageTag("deu"))
        assertEquals("fr", normalizeLanguageTag("fre"))
        assertEquals("zh", normalizeLanguageTag("chi"))
        assertEquals("zh", normalizeLanguageTag("zho"))
        assertEquals("zh", normalizeLanguageTag("zh-Hans"))
        assertEquals("pt", normalizeLanguageTag("por"))
        assertEquals("ja", normalizeLanguageTag("jpn"))
    }

    @Test
    fun undeterminedAndMissingGiveNull() {
        assertNull(normalizeLanguageTag(null))
        assertNull(normalizeLanguageTag(""))
        assertNull(normalizeLanguageTag("und"))
        assertNull(normalizeLanguageTag("UND"))
        assertNull(normalizeLanguageTag("zxx"))
    }

    @Test
    fun wantedLanguageFollowsTheStoredValue() {
        assertEquals("es", resolveWantedLanguage(LANGUAGE_DEVICE, "es-MX"))
        assertEquals("fr", resolveWantedLanguage("fra", "en"))
        assertNull(resolveWantedLanguage(LANGUAGE_OFF, "en"))
        assertNull(resolveWantedLanguage(null, "en"))
        assertNull(resolveWantedLanguage(LANGUAGE_DEVICE, ""))
    }

    @Test
    fun audioMatchesAcrossTwoAndThreeLetterCodes() {
        val tracks = listOf(LanguageTrack("jpn"), LanguageTrack("eng"), LanguageTrack("ger"))
        assertEquals(1, pickPreferredTrack(tracks, "en"))
        assertEquals(2, pickPreferredTrack(tracks, "de"))
        assertEquals(0, pickPreferredTrack(tracks, "ja"))
    }

    @Test
    fun noMatchOrUntaggedLeavesTheDefault() {
        val tracks = listOf(LanguageTrack("und"), LanguageTrack(null), LanguageTrack("eng"))
        assertNull(pickPreferredTrack(tracks, "fr"))
        assertNull(pickPreferredTrack(tracks, null))
        assertNull(pickPreferredTrack(emptyList(), "en"))
        assertNull(pickPreferredTrack(listOf(LanguageTrack("und")), "en"))
    }

    @Test
    fun regularTracksBeatForcedAndCommentary() {
        val tracks = listOf(
            LanguageTrack("eng", forced = true),
            LanguageTrack("eng", commentary = true),
            LanguageTrack("en"),
            LanguageTrack("eng")
        )
        assertEquals(2, pickPreferredTrack(tracks, "en"))
    }

    @Test
    fun forcedOrCommentaryUsedOnlyWhenNothingElseMatches() {
        val tracks = listOf(LanguageTrack("spa"), LanguageTrack("eng", commentary = true), LanguageTrack("eng", forced = true))
        assertEquals(1, pickPreferredTrack(tracks, "en"))
        assertNull(pickPreferredTrack(tracks, "it"))
    }

    @Test
    fun displayNames() {
        assertEquals("Device language", languageDisplayName(LANGUAGE_DEVICE))
        assertEquals("Off", languageDisplayName(LANGUAGE_OFF))
        assertTrue(languageDisplayName("en").isNotBlank())
        assertEquals(PREFERRED_LANGUAGE_CODES.size, PREFERRED_LANGUAGE_CODES.toSet().size)
    }
}
