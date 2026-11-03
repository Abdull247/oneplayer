package com.player1.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndOfMediaTest {
    private val io = PlaybackException.ERROR_CODE_IO_UNSPECIFIED
    private val dur = 3_441_000L

    @Test fun ioErrorInTailOfLocalFileIsTheEnd() {
        assertTrue(shouldTreatErrorAsEnd(io, true, 3_430_900L, dur, true))
        assertTrue(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, true, 3_430_900L, dur, true))
        assertTrue(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, true, dur, dur, true))
    }

    @Test fun tailWindowEdges() {
        assertTrue(shouldTreatErrorAsEnd(io, true, dur - CORRUPT_TAIL_WINDOW_MS, dur, true))
        assertFalse(shouldTreatErrorAsEnd(io, true, dur - CORRUPT_TAIL_WINDOW_MS - 1, dur, true))
        assertFalse(shouldTreatErrorAsEnd(io, true, 0L, dur, true))
    }

    @Test fun unknownDurationOrNotReadyOrNetworkIsAnError() {
        assertFalse(shouldTreatErrorAsEnd(io, true, 5_000L, 0L, true))
        assertFalse(shouldTreatErrorAsEnd(io, true, 5_000L, -9_223_372_036_854_775_807L, true))
        assertFalse(shouldTreatErrorAsEnd(io, true, 3_430_900L, dur, false))
        assertFalse(shouldTreatErrorAsEnd(io, false, 3_430_900L, dur, true))
        assertFalse(shouldTreatErrorAsEnd(io, true, -1L, dur, true))
    }

    @Test fun decoderAndNetworkCodesAreNotTheEnd() {
        assertFalse(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, true, dur, dur, true))
        assertFalse(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_DECODING_FAILED, true, dur, dur, true))
        assertFalse(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, true, dur, dur, true))
        assertFalse(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, true, dur, dur, true))
        assertFalse(shouldTreatErrorAsEnd(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED, true, dur, dur, true))
    }

    @Test fun abRepeatLoopsFirst() {
        assertEquals(EndAction.LOOP_AB, decideEndAction(abRepeatActive = true, backToList = true))
    }

    @Test fun backToListLeaves() {
        assertEquals(EndAction.BACK_TO_LIST, decideEndAction(abRepeatActive = false, backToList = true))
    }

    @Test fun otherwiseAdvances() {
        assertEquals(EndAction.ADVANCE, decideEndAction(abRepeatActive = false, backToList = false))
    }

    @Test fun advanceGoesAheadForSameVideo() {
        assertTrue(shouldAdvanceAfterEnd(released = false, endedVideoId = "a", currentVideoId = "a", opening = false))
    }

    @Test fun advanceSkippedWhenAnotherVideoOpened() {
        assertFalse(shouldAdvanceAfterEnd(released = false, endedVideoId = "a", currentVideoId = "b", opening = false))
        assertFalse(shouldAdvanceAfterEnd(released = false, endedVideoId = "a", currentVideoId = "a", opening = true))
        assertFalse(shouldAdvanceAfterEnd(released = true, endedVideoId = "a", currentVideoId = "a", opening = false))
        assertFalse(shouldAdvanceAfterEnd(released = false, endedVideoId = null, currentVideoId = null, opening = false))
    }

    @Test fun endNavigationWaitsOutsidePip() {
        assertTrue(shouldDeferEndNavigation(inPip = true))
        assertFalse(shouldDeferEndNavigation(inPip = false))
        assertFalse(shouldRunDeferredEndNavigation(pending = true, inPip = true))
        assertFalse(shouldRunDeferredEndNavigation(pending = false, inPip = false))
        assertTrue(shouldRunDeferredEndNavigation(pending = true, inPip = false))
    }

    @Test fun endedVideoPositionIsNotSavedAgain() {
        assertFalse(shouldPersistPosition(playbackEnded = true, offerPending = false, opening = false))
        assertFalse(shouldPersistPosition(playbackEnded = false, offerPending = true, opening = false))
        assertFalse(shouldPersistPosition(playbackEnded = false, offerPending = false, opening = true))
        assertTrue(shouldPersistPosition(playbackEnded = false, offerPending = false, opening = false))
    }

    @Test fun attachedAudioRunningPastTheVideoEndIsTheEnd() {
        assertTrue(externalAudioOutlastsVideo(true, 10_600L, 10_000L, endHandled = false))
        assertFalse(externalAudioOutlastsVideo(true, 10_400L, 10_000L, endHandled = false))
        assertFalse(externalAudioOutlastsVideo(false, 40_000L, 10_000L, endHandled = false))
        assertFalse(externalAudioOutlastsVideo(true, 40_000L, 10_000L, endHandled = true))
        assertFalse(externalAudioOutlastsVideo(true, 40_000L, 0L, endHandled = false))
    }
}
