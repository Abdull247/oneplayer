package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPositionStoreTest {
    private val duration = 600_000L

    @Test fun nearStartIsCleared() {
        assertEquals(PositionDecision.CLEAR, decidePositionSave(0L, duration))
        assertEquals(PositionDecision.CLEAR, decidePositionSave(2_999L, duration))
    }

    @Test fun startThresholdIsInclusiveForSave() {
        assertEquals(PositionDecision.SAVE, decidePositionSave(3_000L, duration))
    }

    @Test fun middleIsSaved() {
        assertEquals(PositionDecision.SAVE, decidePositionSave(300_000L, duration))
    }

    @Test fun nearEndIsCleared() {
        assertEquals(PositionDecision.SAVE, decidePositionSave(596_999L, duration))
        assertEquals(PositionDecision.CLEAR, decidePositionSave(597_000L, duration))
        assertEquals(PositionDecision.CLEAR, decidePositionSave(duration, duration))
    }

    @Test fun unknownDurationOnlyAppliesNearStartRule() {
        assertEquals(PositionDecision.SAVE, decidePositionSave(500_000L, 0L))
        assertEquals(PositionDecision.SAVE, decidePositionSave(500_000L, -1L))
        assertEquals(PositionDecision.CLEAR, decidePositionSave(1_000L, 0L))
    }

    @Test fun shortVideoIsAlwaysCleared() {
        // Shorter than twice the threshold: every position is near the start or near the end
        assertEquals(PositionDecision.CLEAR, decidePositionSave(3_000L, 5_000L))
    }
}
