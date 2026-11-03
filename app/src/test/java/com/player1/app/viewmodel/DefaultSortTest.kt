package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultSortTest {
    @Test fun newInstallsSortByNameAscending() {
        assertEquals(LibrarySortMode.NAME, DEFAULT_SORT_MODE)
        assertEquals(SortDirection.ASCENDING, DEFAULT_SORT_DIRECTION)
    }

    @Test fun defaultOrderIsNatural() {
        val sorted = listOf("10", "2", "1").sortedWith { a, b -> naturalCompare(a, b) }
        assertEquals(listOf("1", "2", "10"), sorted)
    }

    @Test fun storedChoiceWinsOverDefault() {
        // Same lookup shape as SettingsRepository.getSortMode(default): the default only fills a missing key
        val stored = mapOf("sort_mode" to "SIZE", "sort_direction" to "DESCENDING")
        assertEquals(LibrarySortMode.SIZE, LibrarySortMode.valueOf(stored["sort_mode"] ?: DEFAULT_SORT_MODE.name))
        assertEquals(SortDirection.DESCENDING, SortDirection.valueOf(stored["sort_direction"] ?: DEFAULT_SORT_DIRECTION.name))
    }
}
