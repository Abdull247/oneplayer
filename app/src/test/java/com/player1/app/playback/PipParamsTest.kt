package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PipParamsTest {
    @Test
    fun unknownSizeUsesSixteenByNine() {
        assertEquals(16f / 9f, pipAspectRatio(0, 0, 1f), 0.001f)
    }

    @Test
    fun pixelAspectRatioScalesWidth() {
        assertEquals(2f, pipAspectRatio(1000, 1000, 2f), 0.001f)
    }

    @Test
    fun extremeRatiosAreClamped() {
        assertEquals(2.38f, pipAspectRatio(4000, 1000, 1f), 0.001f)
        assertEquals(0.42f, pipAspectRatio(1000, 4000, 1f), 0.001f)
    }
}
