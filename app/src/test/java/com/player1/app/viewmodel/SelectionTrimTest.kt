package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionTrimTest {
    @Test fun dropsHiddenIds() {
        assertEquals(setOf("1", "3"), trimSelection(setOf("1", "2", "3"), listOf("1", "3", "9")))
    }

    @Test fun nothingVisibleEmptiesTheSelection() {
        assertEquals(emptySet<String>(), trimSelection(setOf("1", "2"), emptyList()))
    }

    @Test fun fullyVisibleSelectionIsUnchanged() {
        assertEquals(setOf("1", "2"), trimSelection(setOf("1", "2"), listOf("2", "1")))
    }

    @Test fun emptySelectionStaysEmpty() {
        assertEquals(emptySet<String>(), trimSelection(emptySet(), listOf("1")))
    }
}
