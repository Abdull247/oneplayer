package com.player1.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class SortChipWidthsTest {
    @Test
    fun equalWidthsWhenNothingSelected() {
        assertEquals(listOf(75f, 75f, 75f, 75f), sortChipWidths(300f, 4, -1, 24f))
    }

    @Test
    fun selectedChipGrowsByExtraAndOthersShrink() {
        val w = sortChipWidths(300f, 4, 1, 24f)
        assertEquals(69f, w[0], 0.001f)
        assertEquals(93f, w[1], 0.001f)
        assertEquals(69f, w[2], 0.001f)
        assertEquals(69f, w[3], 0.001f)
        assertEquals(300f, w.sum(), 0.001f)
    }

    @Test
    fun emptyAndOutOfRange() {
        assertEquals(emptyList<Float>(), sortChipWidths(300f, 0, 0, 24f))
        assertEquals(listOf(150f, 150f), sortChipWidths(300f, 2, 5, 24f))
    }
}
