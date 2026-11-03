package com.player1.app.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TolerantTailExtractorsTest {
    private val length = 847_000_000L

    @Test fun tailIsTheLastFiftiethOfALargeFile() {
        val tail = length / TAIL_FRACTION_DENOMINATOR
        assertTrue(isInFileTail(length - tail, length))
        assertFalse(isInFileTail(length - tail - 1, length))
        assertTrue(isInFileTail(length, length))
    }

    @Test fun smallFilesUseTheMinimumTail() {
        assertTrue(isInFileTail(10_000_000L - MIN_TAIL_BYTES, 10_000_000L))
        assertFalse(isInFileTail(10_000_000L - MIN_TAIL_BYTES - 1, 10_000_000L))
    }

    @Test fun unknownLengthOrPositionIsNeverTheTail() {
        assertFalse(isInFileTail(100L, -1L))
        assertFalse(isInFileTail(100L, 0L))
        assertFalse(isInFileTail(-1L, length))
    }

    @Test fun junkNeedsEnoughSuccessfulReadsAndTheTail() {
        assertTrue(isTrailingJunk(MIN_READS_BEFORE_TAIL_RULE, length - 1000, length))
        assertFalse(isTrailingJunk(MIN_READS_BEFORE_TAIL_RULE - 1, length - 1000, length))
        assertFalse(isTrailingJunk(MIN_READS_BEFORE_TAIL_RULE + 500, length / 2, length))
    }
}
