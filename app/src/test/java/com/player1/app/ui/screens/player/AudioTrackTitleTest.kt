package com.player1.app.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackTitleTest {
    @Test
    fun undefinedLanguageBecomesTrackNumber() {
        assertEquals("Track 2", audioTrackTitle(null, "und", 2))
        assertEquals("Track 1", audioTrackTitle(null, null, 1))
        assertEquals("Track 3", audioTrackTitle("  ", "", 3))
    }

    @Test
    fun labelWinsOverLanguage() {
        assertEquals("Commentary", audioTrackTitle("Commentary", "en", 1))
    }

    @Test
    fun knownLanguageShowsItsName() {
        val name = audioTrackTitle(null, "fr", 1)
        assertEquals(java.util.Locale.forLanguageTag("fr").getDisplayLanguage(java.util.Locale.getDefault()), name)
    }
}
