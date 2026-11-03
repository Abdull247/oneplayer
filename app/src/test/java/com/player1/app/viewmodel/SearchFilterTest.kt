package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterTest {
    private val names = listOf("Holiday 2024", "holiday clip", "Movies", "Camera")

    @Test
    fun blankQueryKeepsEverything() {
        assertEquals(names, filterByQuery(names, "", { it }))
        assertEquals(names, filterByQuery(names, "   ", { it }))
    }

    @Test
    fun matchIsCaseInsensitiveContains() {
        assertEquals(listOf("Holiday 2024", "holiday clip"), filterByQuery(names, "HOLI", { it }))
        assertEquals(listOf("Camera"), filterByQuery(names, "era", { it }))
    }

    @Test
    fun noMatchGivesEmptyList() {
        assertTrue(filterByQuery(names, "zzz", { it }).isEmpty())
    }

    @Test
    fun queryIsTrimmed() {
        assertEquals(listOf("Movies"), filterByQuery(names, " mov ", { it }))
    }

    @Test
    fun keywordMatching() {
        assertTrue(matchesAnyKeyword("", "speed"))
        assertTrue(matchesAnyKeyword("SPE", "default speed", "rate"))
        assertFalse(matchesAnyKeyword("buffer", "speed", "rate"))
    }
}
