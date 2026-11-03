package com.player1.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailFrameTimeTest {
    @Test fun epochZeroKeepsTheOriginalSecond() {
        assertEquals(DefaultThumbnailTimeUs, thumbnailFrameTimeUs("42", 0, 600_000))
    }

    @Test fun unknownDurationKeepsTheOriginalSecond() {
        assertEquals(DefaultThumbnailTimeUs, thumbnailFrameTimeUs("42", 3, 0))
        assertEquals(DefaultThumbnailTimeUs, thumbnailFrameTimeUs("42", 3, -1))
    }

    @Test fun laterEpochsStayWithinTenToFiftyFivePercent() {
        val durationUs = 600_000L * 1000L
        for (id in listOf("1", "42", "9001", "x")) for (epoch in 1..50) {
            val t = thumbnailFrameTimeUs(id, epoch, 600_000)
            assertTrue("$id/$epoch -> $t", t >= (durationUs * 0.10).toLong() && t < (durationUs * 0.55).toLong())
        }
    }

    @Test fun sameInputsGiveTheSameTime() {
        assertEquals(thumbnailFrameTimeUs("42", 2, 90_000), thumbnailFrameTimeUs("42", 2, 90_000))
    }

    @Test fun differentEpochsAndVideosGiveDifferentTimes() {
        val times = (1..5).map { thumbnailFrameTimeUs("42", it, 600_000) }.toSet()
        assertEquals(5, times.size)
        assertNotEquals(thumbnailFrameTimeUs("42", 1, 600_000), thumbnailFrameTimeUs("43", 1, 600_000))
    }

    @Test fun pseudoRandomIsInUnitRange() {
        for (i in 0..200) {
            val v = pseudoRandomUnit("id$i", i)
            assertTrue(v >= 0.0 && v < 1.0)
        }
    }
}
