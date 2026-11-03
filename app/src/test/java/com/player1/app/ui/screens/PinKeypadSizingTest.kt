package com.player1.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PinKeypadSizingTest {
    @Test
    fun roomyWindowKeepsMaxKey() {
        assertEquals(72f, keySizeFor(800f, 400f, 16f), 0.001f)
    }

    @Test
    fun shortWindowShrinksToHeight() {
        // (252 - 3*8) / 4 = 57
        assertEquals(57f, keySizeFor(252f, 300f, 8f), 0.001f)
    }

    @Test
    fun narrowWidthLimitsKey() {
        // (200 - 2*24) / 3 = 50.67
        assertEquals(50.667f, keySizeFor(Float.POSITIVE_INFINITY, 200f, 24f), 0.01f)
    }

    @Test
    fun neverBelowMinimum() {
        assertEquals(44f, keySizeFor(100f, 100f, 8f), 0.001f)
    }

    @Test
    fun unboundedHeightUsesWidthAndMax() {
        assertEquals(72f, keySizeFor(Float.POSITIVE_INFINITY, 1000f, 24f), 0.001f)
    }
}
