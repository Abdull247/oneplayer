package com.player1.app.playback

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrPolicyTest {
    @Test fun hdr10AndHlgRequestSdrOnApi33() {
        assertTrue(shouldRequestSdrOutput(33, MimeTypes.VIDEO_H265, C.COLOR_TRANSFER_ST2084))
        assertTrue(shouldRequestSdrOutput(34, MimeTypes.VIDEO_H265, C.COLOR_TRANSFER_HLG))
    }

    @Test fun dolbyVisionWithoutColorInfoRequestsSdr() {
        assertTrue(shouldRequestSdrOutput(33, MimeTypes.VIDEO_DOLBY_VISION, null))
    }

    @Test fun sdrVideoIsLeftAlone() {
        assertFalse(shouldRequestSdrOutput(34, MimeTypes.VIDEO_H264, C.COLOR_TRANSFER_SDR))
        assertFalse(shouldRequestSdrOutput(34, MimeTypes.VIDEO_H265, null))
    }

    @Test fun belowApi33NothingIsRequested() {
        assertFalse(shouldRequestSdrOutput(32, MimeTypes.VIDEO_H265, C.COLOR_TRANSFER_ST2084))
        assertFalse(shouldRequestSdrOutput(24, MimeTypes.VIDEO_DOLBY_VISION, null))
    }
}

class HdrLiftTest {
    @Test fun zeroStrengthIsIdentity() {
        val m = hdrLiftMatrix(0f)
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        org.junit.Assert.assertArrayEquals(identity, m, 0f)
    }

    @Test fun liftIsAPureRgbGainSoBlackStaysBlackAndAlphaIsUntouched() {
        val m = hdrLiftMatrix(HDR_LIFT_STRENGTH)
        val gain = 1f + HDR_LIFT_STRENGTH
        assertTrue(gain > 1f)
        for (i in intArrayOf(0, 6, 12)) org.junit.Assert.assertEquals(gain, m[i], 1e-6f)
        // offsets (column 5) all zero, alpha row is 0 0 0 1 0, no cross-channel terms
        for (i in intArrayOf(4, 9, 14, 19)) org.junit.Assert.assertEquals(0f, m[i], 0f)
        org.junit.Assert.assertEquals(1f, m[18], 0f)
        for (i in intArrayOf(1, 2, 3, 5, 7, 8, 10, 11, 13, 15, 16, 17)) org.junit.Assert.assertEquals(0f, m[i], 0f)
    }

    @Test fun strengthIsClamped() {
        org.junit.Assert.assertEquals(1f, hdrLiftMatrix(-3f)[0], 0f)
        org.junit.Assert.assertEquals(2f, hdrLiftMatrix(9f)[0], 0f)
    }

    @Test fun hdrDetection() {
        assertTrue(isHdrVideo(MimeTypes.VIDEO_H265, C.COLOR_TRANSFER_ST2084))
        assertTrue(isHdrVideo(MimeTypes.VIDEO_H265, C.COLOR_TRANSFER_HLG))
        assertTrue(isHdrVideo(MimeTypes.VIDEO_DOLBY_VISION, null))
        assertFalse(isHdrVideo(MimeTypes.VIDEO_H264, C.COLOR_TRANSFER_SDR))
        assertFalse(isHdrVideo(MimeTypes.VIDEO_H265, null))
    }
}
