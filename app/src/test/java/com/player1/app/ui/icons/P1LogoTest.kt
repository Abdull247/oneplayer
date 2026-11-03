package com.player1.app.ui.icons

import com.player1.app.ui.components.BrandIntroGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P1LogoTest {

    @Test
    fun launcherForegroundStaysInsideSafeZone() {
        assertTrue(P1Logo.MAX_RADIUS * P1Logo.LAUNCHER_SCALE <= P1Logo.SAFE_RADIUS_DP)
        // with air around it: the farthest ink point is about 53% of the 36 dp visible radius, not more than 60%
        val share = P1Logo.MAX_RADIUS * P1Logo.LAUNCHER_SCALE / 36f
        assertTrue(share in 0.4f..0.6f)
    }

    @Test
    fun circleLogoUsesTheLaunchersMarkToCircleRatio() {
        val launcher = P1Logo.MAX_RADIUS * P1Logo.LAUNCHER_SCALE / 36f
        val circle = P1Logo.MAX_RADIUS * P1Logo.CIRCLE_MARK_SCALE / (P1Logo.FRAME / 2f)
        assertEquals(launcher, circle, 0.002f)
    }

    @Test
    fun markViewportCoversTheInk() {
        // ink bounds in the 420 frame: x 136..335, y 95..335
        assertTrue(P1Logo.VIEWPORT_X <= 136f && P1Logo.VIEWPORT_X + P1Logo.VIEWPORT >= 335f)
        assertTrue(P1Logo.VIEWPORT_Y <= 95f && P1Logo.VIEWPORT_Y + P1Logo.VIEWPORT >= 335f)
        assertTrue(P1Logo.CENTRE_X in P1Logo.VIEWPORT_X..P1Logo.VIEWPORT_X + P1Logo.VIEWPORT)
    }

    @Test
    fun layersAreSquareAndLayered() {
        for (v in listOf(P1Logo.Base, P1Logo.Accent)) {
            assertEquals(P1Logo.VIEWPORT, v.viewportWidth, 0f)
            assertEquals(P1Logo.VIEWPORT, v.viewportHeight, 0f)
        }
        assertEquals(P1Logo.WORDMARK_WIDTH, P1Logo.WordmarkBase.viewportWidth, 0f)
    }

    @Test
    fun lockupGapsAreRoomierThanTheFirstVersion() {
        // was 34 and 20 units; about +0.07 of the mark's width (188 units) each side
        assertTrue(P1Logo.ONE_GAP >= 34f * 1.35f && P1Logo.ONE_GAP <= 34f * 1.5f)
        assertTrue(P1Logo.LAYER_GAP >= 20f + 0.06f * 188f && P1Logo.LAYER_GAP <= 20f + 0.08f * 188f)
        assertEquals(188.4f, P1Logo.MARK_RIGHT - P1Logo.MARK_LEFT, 0.01f)
    }

    @Test
    fun splashIsHeldOnlyForAMissingThemeAndOnlyBriefly() {
        assertFalse(BrandIntroGate.holdSplash(themeReady = true, elapsedMs = 0))
        assertTrue(BrandIntroGate.holdSplash(themeReady = false, elapsedMs = 100))
        assertFalse(BrandIntroGate.holdSplash(themeReady = false, elapsedMs = BrandIntroGate.SplashHoldMaxMs))
    }

    @Test
    fun introRunsOnlyOnAPlainFirstLaunch() {
        assertTrue(BrandIntroGate.shouldShow(restoredState = false, viewIntent = false, animationsOn = true, alreadyDecided = false))
        assertFalse(BrandIntroGate.shouldShow(true, false, true, false))
        assertFalse(BrandIntroGate.shouldShow(false, true, true, false))
        assertFalse(BrandIntroGate.shouldShow(false, false, false, false))
        assertFalse(BrandIntroGate.shouldShow(false, false, true, true))
    }
}
