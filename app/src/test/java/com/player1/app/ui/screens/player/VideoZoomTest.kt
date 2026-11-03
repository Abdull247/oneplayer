package com.player1.app.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoZoomTest {

    @Test
    fun zoomingInIsContinuousAndCapped() {
        assertEquals(1f, zoomScaleFromRaw(1f), 0f)
        assertEquals(1.37f, zoomScaleFromRaw(1.37f), 0f)
        assertEquals(ZOOM_MAX, zoomScaleFromRaw(9f), 0f)
        assertEquals(1f, zoomScaleFromRaw(Float.NaN), 0f)
    }

    @Test
    fun zoomingOutHoldsAtFitThenContinuesWithoutAJump() {
        // Inside the detent the scale stays at exactly 1.0
        assertEquals(1f, zoomScaleFromRaw(0.99f), 0f)
        assertEquals(1f, zoomScaleFromRaw(1f - ZOOM_DETENT), 0f)
        // Just past the detent it follows the fingers from 1.0, with no step
        assertEquals(1f, zoomScaleFromRaw(1f - ZOOM_DETENT - 0.0001f), 1e-3f)
        assertEquals(0.82f, zoomScaleFromRaw(0.70f), 1e-6f)
        // And never below the minimum
        assertEquals(ZOOM_MIN, zoomScaleFromRaw(0.01f), 0f)
        // Monotonic over the whole raw range
        var last = 0f
        var raw = 0.2f
        while (raw <= 5f) {
            val s = zoomScaleFromRaw(raw)
            assertTrue(s >= last)
            last = s
            raw += 0.005f
        }
    }

    @Test
    fun rawAndShownScalesRoundTrip() {
        for (s in listOf(0.5f, 0.7f, 0.99f, 1f, 1.2f, 3.9f, 4f)) {
            assertEquals(s, zoomScaleFromRaw(zoomRawFromScale(s)), 1e-5f)
        }
    }

    @Test
    fun detentIsEnteredOnlyWhenPinchingOutAcrossFit() {
        assertFalse(zoomInDetent(1.2f))
        assertFalse(zoomInDetent(1f))
        assertTrue(zoomInDetent(0.95f))
        assertTrue(zoomInDetent(1f - ZOOM_DETENT))
        assertFalse(zoomInDetent(0.5f))
    }

    @Test
    fun releaseSettlesToFitNearOneAndBelow() {
        assertEquals(1f, zoomSettleScale(0.5f), 0f)
        assertEquals(1f, zoomSettleScale(0.95f), 0f)
        assertEquals(1f, zoomSettleScale(1.0f), 0f)
        assertEquals(1f, zoomSettleScale(1.049f), 0f)
        assertEquals(1.06f, zoomSettleScale(1.06f), 0f)
        assertEquals(2.5f, zoomSettleScale(2.5f), 0f)
        assertEquals(ZOOM_MAX, zoomSettleScale(7f), 0f)
        assertEquals(1f, zoomSettleScale(Float.NaN), 0f)
    }

    @Test
    fun panKeepsTheCoveredScreenCovered() {
        // 16:9 base on a 1920x1200 screen: width 1920, centre 960. At 2x it is 3840 wide: centre in [1920-1920, 1920]
        assertEquals(-960f, zoomPanAxis(-5000f, 2f, 1920f, 960f, 1920f), 1e-3f)
        assertEquals(960f, zoomPanAxis(5000f, 2f, 1920f, 960f, 1920f), 1e-3f)
        assertEquals(300f, zoomPanAxis(300f, 2f, 1920f, 960f, 1920f), 1e-3f)
        // After the clamp the edges are exactly on the screen edges
        val ox = zoomPanAxis(5000f, 2f, 1920f, 960f, 1920f)
        val half = 1920f * 2f / 2f
        assertEquals(0f, 960f + ox - half, 1e-3f)
    }

    @Test
    fun panIsZeroAtOrBelowFitAndWhileStillShorterThanTheScreen() {
        assertEquals(0f, zoomPanAxis(200f, 1f, 1920f, 960f, 1920f), 0f)
        assertEquals(0f, zoomPanAxis(200f, 0.7f, 1920f, 960f, 1920f), 0f)
        // Letterboxed picture 803 high on a 1200 screen: 1.4x is 1124, still short, so no vertical pan
        assertEquals(0f, zoomPanAxis(80f, 1.4f, 803f, 600f, 1200f), 0f)
        // 2x is 1606 high: pan allowed, within (1606 - 1200) / 2 = 203
        assertEquals(203f, zoomPanAxis(900f, 2f, 803f, 600f, 1200f), 1e-3f)
        assertEquals(-203f, zoomPanAxis(-900f, 2f, 803f, 600f, 1200f), 1e-3f)
    }

    @Test
    fun cropBaseStartsLargerThanTheScreenAndStillCovers() {
        // Crop base 2400 wide on a 1920 screen (centre 960): at 1.2x it is 2880; centre in [1920-1440, 1440]
        assertEquals(-480f, zoomPanAxis(-9999f, 1.2f, 2400f, 960f, 1920f), 1e-3f)
        assertEquals(480f, zoomPanAxis(9999f, 1.2f, 2400f, 960f, 1920f), 1e-3f)
    }

    @Test
    fun focalPointStaysUnderTheFingers() {
        val c = 960f
        // Zoom 1 -> 2 about a finger at 1500 that stays put: the point under it does not move
        val o = zoomOffsetAbout(1500f, 1500f, c, 1f, 0f, 2f)
        val before = c + 0f + 1f * (1500f - c) // screen x of the content point that was under the focal: 1500
        assertEquals(before, 1500f, 1e-3f)
        val pointUnderFocal = c + (1500f - c - 0f) / 1f // content coordinate
        val after = c + o + 2f * (pointUnderFocal - c)
        assertEquals(1500f, after, 1e-3f)
        // The centre as focal needs no offset
        assertEquals(0f, zoomOffsetAbout(c, c, c, 1f, 0f, 3f), 1e-3f)
        // Moving the fingers pans by the same amount at an unchanged scale
        assertEquals(40f, zoomOffsetAbout(500f, 540f, c, 2f, 0f, 2f), 1e-3f)
        // Zooming back out about the same focal undoes the offset
        val back = zoomOffsetAbout(1500f, 1500f, c, 2f, o, 1f)
        assertEquals(0f, back, 1e-3f)
    }

    @Test
    fun renderedEdgesFollowScaleAndOffset() {
        // Picture frame 200..1000 (centre 600), 1x: the same edges
        assertEquals(200f, zoomRenderedTop(200f, 1000f, 1f, 0f), 1e-3f)
        assertEquals(1000f, zoomRenderedBottom(200f, 1000f, 1f, 0f), 1e-3f)
        // 2x about the centre grows 400 each way
        assertEquals(-200f, zoomRenderedTop(200f, 1000f, 2f, 0f), 1e-3f)
        assertEquals(1400f, zoomRenderedBottom(200f, 1000f, 2f, 0f), 1e-3f)
        assertEquals(-150f, zoomRenderedTop(200f, 1000f, 2f, 50f), 1e-3f)
    }
}
