package com.player1.app.ui.theme

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeRevealTest {
    @Test
    fun radiusReachesTheFarthestCorner() {
        // Tap at the top-left corner of a 300 x 400 area: the far corner is the bottom-right one (500 away)
        assertEquals(500f, ThemeReveal.maxRadius(Offset(0f, 0f), 300f, 400f), 0.001f)
        assertEquals(500f, ThemeReveal.maxRadius(Offset(300f, 400f), 300f, 400f), 0.001f)
        // Tap in the middle: half the diagonal
        assertEquals(250f, ThemeReveal.maxRadius(Offset(150f, 200f), 300f, 400f), 0.001f)
    }

    @Test
    fun radiusScalesWithProgressAndIsClamped() {
        val o = Offset(0f, 0f)
        assertEquals(0f, ThemeReveal.radius(0f, o, 300f, 400f), 0f)
        assertEquals(250f, ThemeReveal.radius(0.5f, o, 300f, 400f), 0.001f)
        assertEquals(500f, ThemeReveal.radius(1.4f, o, 300f, 400f), 0.001f)
        assertEquals(0f, ThemeReveal.radius(-1f, o, 300f, 400f), 0f)
    }

    @Test
    fun durationIsTheDocumentedException() {
        assertEquals(1100,ThemeReveal.DurationMs)
        assertTrue(ThemeReveal.RingAlpha in 0.2f..0.6f)
    }
}
