package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchedRulesTest {
    private val duration = 1_000_000L

    @Test fun endMarksUnlessAlreadyWatched() {
        assertEquals(WatchedChange.MARK, decideWatchedChange(0L, 0L, ended = true, currentlyWatched = false))
        assertEquals(WatchedChange.NONE, decideWatchedChange(0L, 0L, ended = true, currentlyWatched = true))
    }

    @Test fun ninetyFivePercentMarks() {
        assertEquals(WatchedChange.NONE, decideWatchedChange(949_999L, duration, false, false))
        assertEquals(WatchedChange.MARK, decideWatchedChange(950_000L, duration, false, false))
        assertEquals(WatchedChange.MARK, decideWatchedChange(999_000L, duration, false, false))
    }

    @Test fun rewatchBelowNinetyPercentUnmarks() {
        assertEquals(WatchedChange.UNMARK, decideWatchedChange(899_999L, duration, false, true))
        assertEquals(WatchedChange.NONE, decideWatchedChange(900_000L, duration, false, true))
        assertEquals(WatchedChange.NONE, decideWatchedChange(960_000L, duration, false, true))
    }

    @Test fun unmarkedStaysUnmarkedBelowThreshold() {
        assertEquals(WatchedChange.NONE, decideWatchedChange(500_000L, duration, false, false))
    }

    @Test fun unknownDurationNeverChanges() {
        assertEquals(WatchedChange.NONE, decideWatchedChange(500_000L, 0L, false, true))
        assertEquals(WatchedChange.NONE, decideWatchedChange(500_000L, -1L, false, false))
    }
}
