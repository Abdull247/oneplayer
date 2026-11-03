package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTierTest {
    @Test fun tierValues() {
        assertEquals(0.38f, GlassTier.Bars.tint, 0f)
        assertEquals(0.12f, GlassTier.Bars.border, 0f)
        assertEquals(0.62f, GlassTier.Surface.tint, 0f)
        assertEquals(0.18f, GlassTier.Surface.border, 0f)
    }

    @Test fun surfaceOverVideoOnOldApiGetsExtraTint() {
        assertEquals(0.72f, glassTintAlpha(GlassTier.Surface, overVideo = true, sdkInt = 30), 0.0001f)
        assertEquals(0.72f, glassTintAlpha(GlassTier.Surface, overVideo = true, sdkInt = 24), 0.0001f)
    }

    @Test fun noExtraTintOnApi31OrWhenNotOverVideo() {
        assertEquals(0.62f, glassTintAlpha(GlassTier.Surface, overVideo = true, sdkInt = 31), 0f)
        assertEquals(0.62f, glassTintAlpha(GlassTier.Surface, overVideo = false, sdkInt = 28), 0f)
    }

    @Test fun barsNeverGetExtraTint() {
        assertEquals(0.38f, glassTintAlpha(GlassTier.Bars, overVideo = true, sdkInt = 28), 0f)
    }
}
