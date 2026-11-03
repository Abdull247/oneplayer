package com.player1.app.ui.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TickGateTest {
    @Test
    fun firstChangeTicks() {
        assertTrue(TickGate().accept(0.1f, 1_000))
    }

    @Test
    fun sameValueNeverTicks() {
        val g = TickGate()
        assertTrue(g.accept(0.5f, 0))
        assertFalse(g.accept(0.5f, 1_000))
    }

    @Test
    fun ticksAreAtMostOnePer40Ms() {
        val g = TickGate(40)
        var ticks = 0
        // A value change every 5 ms for 1 s
        for (i in 0..200) if (g.accept(i * 0.001f, i * 5L)) ticks++
        assertEquals(26, ticks) // t = 0, 40, 80 ... 1000
    }

    @Test
    fun changeAfterIntervalTicksAgain() {
        val g = TickGate(40)
        assertTrue(g.accept(0.1f, 0))
        assertFalse(g.accept(0.2f, 39))
        assertTrue(g.accept(0.3f, 40))
    }

    @Test
    fun throttledChangeDoesNotReplayLater() {
        val g = TickGate(40)
        assertTrue(g.accept(0.1f, 0))
        assertFalse(g.accept(0.2f, 10))
        // The same 0.2 arriving again is not a change
        assertFalse(g.accept(0.2f, 100))
    }

    @Test
    fun mediaTimeGateTicksEveryFiveSeconds() {
        val g = MediaTimeTickGate(5_000)
        g.begin(60_000)
        assertFalse(g.accept(62_000, 0, 0))
        assertFalse(g.accept(64_999, 0, 100))
        assertTrue(g.accept(65_000, 0, 200))
        assertFalse(g.accept(67_000, 0, 300))
        assertTrue(g.accept(70_000, 0, 400))
    }

    @Test
    fun mediaTimeGateStepScalesWithDurationAndRateLimits() {
        val g = MediaTimeTickGate()
        val duration = 2 * 60 * 60 * 1000L
        g.begin(0)
        var ticks = 0
        var t = 0L
        // 1 px steps (about 7.2 s each) every 8 ms for 2 s
        for (i in 1..250) {
            t += 8
            if (g.accept(i * 7_200L, duration, t)) ticks++
        }
        assertTrue("ticks=$ticks", ticks <= 2_000 / 70 + 1)
        assertTrue(ticks > 0)
    }

    @Test
    fun mediaTimeGateNeedsLargerStepOnLongVideo() {
        val g = MediaTimeTickGate()
        g.begin(0)
        // 2 h / 40 = 180 s step
        assertFalse(g.accept(100_000, 7_200_000, 1_000))
        assertTrue(g.accept(180_000, 7_200_000, 2_000))
    }

    @Test
    fun mediaTimeGateWorksBackwardsAndResets() {
        val g = MediaTimeTickGate(5_000)
        g.begin(60_000)
        assertTrue(g.accept(54_000, 0, 0))
        g.end()
        // First value after end only anchors
        assertFalse(g.accept(10_000, 0, 100))
        assertFalse(g.accept(12_000, 0, 200))
        assertTrue(g.accept(15_000, 0, 300))
    }
}
