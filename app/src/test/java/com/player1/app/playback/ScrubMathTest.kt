package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubMathTest {
    @Test fun commitReachesEndInsideSnapWindow() {
        assertTrue(scrubCommitReachesEnd(true, 10_000L, 10_000L))
        assertTrue(scrubCommitReachesEnd(true, 10_000L - SCRUB_END_SNAP_MS, 10_000L))
        assertFalse(scrubCommitReachesEnd(true, 10_000L - SCRUB_END_SNAP_MS - 1, 10_000L))
    }

    @Test fun commitReachesEndNeedsCommitAndKnownDuration() {
        assertFalse(scrubCommitReachesEnd(false, 10_000L, 10_000L))
        assertFalse(scrubCommitReachesEnd(true, 0L, 0L))
        assertFalse(scrubCommitReachesEnd(true, 5L, -1L))
    }

    @Test fun finalSecondsSeekExact() {
        assertTrue(scrubCommitNeedsExactSeek(true, 60_000L - SCRUB_END_EXACT_WINDOW_MS, 60_000L))
        assertFalse(scrubCommitNeedsExactSeek(true, 60_000L - SCRUB_END_EXACT_WINDOW_MS - 1, 60_000L))
        assertFalse(scrubCommitNeedsExactSeek(false, 60_000L, 60_000L))
        assertFalse(scrubCommitNeedsExactSeek(true, 1_000L, 0L))
    }

    @Test fun clampKeepsTargetInsideDuration() {
        assertEquals(0L, clampScrubTarget(-500L, 10_000L))
        assertEquals(10_000L, clampScrubTarget(12_000L, 10_000L))
        assertEquals(4_000L, clampScrubTarget(4_000L, 10_000L))
    }

    @Test fun clampWithUnknownDurationOnlyFloorsAtZero() {
        assertEquals(0L, clampScrubTarget(-1L, 0L))
        assertEquals(99_000L, clampScrubTarget(99_000L, 0L))
    }

    @Test fun firstSeekIsAlwaysDispatched() {
        assertTrue(shouldDispatchScrubSeek(-1L, 0L))
    }

    @Test fun smallDeltasAreSkipped() {
        assertFalse(shouldDispatchScrubSeek(1_000L, 1_000L))
        assertFalse(shouldDispatchScrubSeek(1_000L, 1_000L + SCRUB_MIN_DELTA_MS - 1))
        assertFalse(shouldDispatchScrubSeek(1_000L, 1_000L - SCRUB_MIN_DELTA_MS + 1))
    }

    @Test fun thresholdDeltaIsDispatchedBothDirections() {
        assertTrue(shouldDispatchScrubSeek(1_000L, 1_000L + SCRUB_MIN_DELTA_MS))
        assertTrue(shouldDispatchScrubSeek(1_000L, 1_000L - SCRUB_MIN_DELTA_MS))
    }

    @Test fun clampWithNegativeDurationNeverThrows() {
        assertEquals(500L, clampScrubTarget(500L, -9_223_372_036_854_775_807L))
    }

    @Test fun refineOnlyWhileScrubbingAndNotYetRefined() {
        assertTrue(shouldRefineScrub(scrubbing = true, refined = false, lastScrubMs = 0L))
        assertFalse(shouldRefineScrub(scrubbing = true, refined = true, lastScrubMs = 5_000L))
        assertFalse(shouldRefineScrub(scrubbing = false, refined = false, lastScrubMs = 5_000L))
        assertFalse(shouldRefineScrub(scrubbing = true, refined = false, lastScrubMs = -1L))
    }

    @Test fun finalSeekExactForTapsAndRefinedScrubs() {
        assertTrue(finalSeekIsExact(commit = true, scrubSeekCount = 0, refined = false))
        assertTrue(finalSeekIsExact(commit = true, scrubSeekCount = 1, refined = false))
        assertFalse(finalSeekIsExact(commit = true, scrubSeekCount = 5, refined = false))
        assertTrue(finalSeekIsExact(commit = true, scrubSeekCount = 5, refined = true))
        assertFalse(finalSeekIsExact(commit = false, scrubSeekCount = 1, refined = true))
    }

    @Test fun deltaFormatting() {
        assertEquals("+00:30", formatScrubDelta(30_000L))
        assertEquals("+00:00", formatScrubDelta(0L))
        assertEquals("-01:05", formatScrubDelta(-65_000L))
        assertEquals("+00:00", formatScrubDelta(999L))
        assertEquals("+1:02:03", formatScrubDelta(3_723_000L))
        assertEquals("-1:00:00", formatScrubDelta(-3_600_000L))
    }
}
