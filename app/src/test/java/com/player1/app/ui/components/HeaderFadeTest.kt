package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeaderFadeTest {
    @Test fun smoothstepEndpointsAndMidpoint() {
        assertEquals(0f, smoothstep(0f), 0f)
        assertEquals(0.5f, smoothstep(0.5f), 1e-6f)
        assertEquals(1f, smoothstep(1f), 0f)
        assertEquals(1f, smoothstep(2f), 0f)
    }

    @Test fun fadeStopsAreSolidThenDecayMonotonically() {
        val stops = headerFadeStops(0.6f)
        assertEquals(0f to 1f, stops.first())
        assertEquals(1f, stops.last().first, 1e-6f)
        assertEquals(0f, stops.last().second, 1e-6f)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.first >= a.first && b.second <= a.second })
        // Gentle start: the first step after the plateau loses very little
        assertTrue(stops[2].second > 0.95f)
    }
}
