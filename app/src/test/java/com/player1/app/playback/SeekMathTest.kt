package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekMathTest {
    @Test
    fun clampsToDuration() {
        assertEquals(60_000L, relativeSeekTarget(55_000, 10_000, 60_000, true))
        assertEquals(0L, relativeSeekTarget(3_000, -10_000, 60_000, true))
        assertEquals(25_000L, relativeSeekTarget(15_000, 10_000, 60_000, true))
    }

    @Test
    fun unknownDurationOrNotSeekableIsNull() {
        assertNull(relativeSeekTarget(1_000, 10_000, Long.MIN_VALUE + 1, true)) // C.TIME_UNSET
        assertNull(relativeSeekTarget(1_000, 10_000, -1, true))
        assertNull(relativeSeekTarget(1_000, 10_000, 0, true))
        assertNull(relativeSeekTarget(1_000, 10_000, 60_000, false))
    }
}
