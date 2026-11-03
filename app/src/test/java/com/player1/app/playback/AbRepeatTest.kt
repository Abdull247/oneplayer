package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbRepeatTest {

    @Test
    fun longPressesSetAThenBThenClear() {
        val a = AbRepeat().advance(10_000)
        assertEquals(AbRepeat(10_000, -1), a)
        assertTrue(a.hasA)
        assertFalse(a.isActive)

        val ab = a.advance(20_000)
        assertEquals(AbRepeat(10_000, 20_000), ab)
        assertTrue(ab.isActive)

        assertEquals(AbRepeat(), ab.advance(30_000))
    }

    @Test
    fun bTooCloseOrBeforeAMovesA() {
        val a = AbRepeat(10_000, -1)
        assertEquals(AbRepeat(10_500, -1), a.advance(10_500))
        assertEquals(AbRepeat(4_000, -1), a.advance(4_000))
        assertEquals(AbRepeat(10_000, 11_000), a.advance(11_000))
    }

    @Test
    fun negativePositionIsClamped() {
        assertEquals(AbRepeat(0, -1), AbRepeat().advance(-50))
    }

    @Test
    fun loopTargetOnlyWhenActiveAndAtB() {
        val ab = AbRepeat(10_000, 20_000)
        assertNull(ab.loopTarget(19_999))
        assertEquals(10_000L, ab.loopTarget(20_000))
        assertEquals(10_000L, ab.loopTarget(20_000 + AB_POLL_WINDOW_MS - 1))
        // A seek far past B leaves the loop alone
        assertNull(ab.loopTarget(20_000 + AB_POLL_WINDOW_MS))
        assertNull(AbRepeat(10_000, -1).loopTarget(50_000))
        assertNull(AbRepeat().loopTarget(0))
    }
}
