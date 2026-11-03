package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchMorphTest {
    private val d = SwitchMorph.ThumbDiameter

    @Test
    fun restThumbIsACircleAtEachEnd() {
        val off = SwitchMorph.thumb(0f, 0f, 0f)
        assertEquals(d, off.width, 0.001f)
        assertEquals(d / 2f, off.halfHeight, 0.001f)
        assertEquals(SwitchMorph.minCenterX, off.centerX, 0.001f)
        assertEquals(0f, off.lean, 0f)
        val on = SwitchMorph.thumb(1f, 1f, 0f)
        assertEquals(SwitchMorph.maxCenterX, on.centerX, 0.001f)
        // Thumb stays inside the track at rest
        assertTrue(off.left >= SwitchMorph.ThumbInset - 0.001f)
        assertTrue(on.right <= SwitchMorph.TrackWidth - SwitchMorph.ThumbInset + 0.001f)
    }

    @Test
    fun pressSquashesTenPercentWiderAndShorter() {
        val rest = SwitchMorph.thumb(0f, 0f, 0f)
        val pressed = SwitchMorph.thumb(0f, 0f, 1f)
        assertEquals(rest.width * 1.10f, pressed.width, 0.001f)
        assertEquals(rest.halfHeight * 0.90f, pressed.halfHeight, 0.001f)
        // Squash is centred, the thumb does not shift
        assertEquals(rest.centerX, pressed.centerX, 0.001f)
    }

    @Test
    fun stretchGrowsWithLeadTrailGapAndThinsTheThumb() {
        val rest = SwitchMorph.thumb(0f, 0f, 0f)
        val half = SwitchMorph.thumb(0.6f, 0.2f, 0f)
        val full = SwitchMorph.thumb(1f, 0f, 0f)
        assertTrue(half.width > rest.width)
        assertTrue(full.width > half.width)
        assertTrue(half.halfHeight < rest.halfHeight)
        assertTrue(full.halfHeight < half.halfHeight)
        // Full stretch spans the whole travel
        assertEquals(d + SwitchMorph.travel, full.width, 0.001f)
    }

    @Test
    fun leadingEdgeLeadsTheMotion() {
        val toOn = SwitchMorph.thumb(lead = 0.7f, trail = 0.3f, squash = 0f)
        val toOff = SwitchMorph.thumb(lead = 0.3f, trail = 0.7f, squash = 0f)
        assertTrue(toOn.lean > 0f)
        assertTrue(toOff.lean < 0f)
        // Same silhouette extent either way
        assertEquals(toOn.width, toOff.width, 0.001f)
        // The right edge is where the lead is when heading right
        assertEquals(SwitchMorph.centerX(0.7f) + d / 2f, toOn.right, 0.001f)
        assertEquals(SwitchMorph.centerX(0.3f) - d / 2f, toOn.left, 0.001f)
    }

    @Test
    fun overshootIsCappedSoTheThumbStaysOnTheCanvas() {
        val wild = SwitchMorph.thumb(5f, 5f, 1f)
        assertTrue(wild.right < SwitchMorph.TrackWidth)
        val wildLeft = SwitchMorph.thumb(-5f, -5f, 1f)
        assertTrue(wildLeft.left > 0f)
    }

    @Test
    fun rubberBandIsIdentityInsideAndSaturatesOutside() {
        assertEquals(0.3f, SwitchMorph.rubberBand(0.3f), 0f)
        assertEquals(0f, SwitchMorph.rubberBand(0f), 0f)
        assertEquals(1f, SwitchMorph.rubberBand(1f), 0f)
        val limit = SwitchMorph.RubberLimit
        assertTrue(SwitchMorph.rubberBand(1.1f) in 1f..1.1f)
        assertTrue(SwitchMorph.rubberBand(5f) < 1f + limit + 1e-4f)
        assertTrue(SwitchMorph.rubberBand(-5f) > -limit - 1e-4f)
        // Monotonic, and symmetric at the two ends
        assertTrue(SwitchMorph.rubberBand(1.3f) > SwitchMorph.rubberBand(1.1f))
        assertEquals(SwitchMorph.rubberBand(1.25f) - 1f, -SwitchMorph.rubberBand(-0.25f), 1e-5f)
    }

    @Test
    fun settleTargetUsesFlickThenNearestEnd() {
        assertTrue(SwitchMorph.settleTarget(0.6f, 0f))
        assertFalse(SwitchMorph.settleTarget(0.4f, 0f))
        assertTrue(SwitchMorph.settleTarget(0.2f, 3f))
        assertFalse(SwitchMorph.settleTarget(0.8f, -3f))
        // A slow drift does not override position
        assertFalse(SwitchMorph.settleTarget(0.4f, 0.5f))
    }

    @Test
    fun checkIsDrawnOnlyAfterTheThumbIsWellUnderway() {
        assertEquals(0f, SwitchMorph.checkFraction(0f), 0f)
        assertEquals(0f, SwitchMorph.checkFraction(0.35f), 0f)
        assertEquals(1f, SwitchMorph.checkFraction(1f), 0f)
        assertEquals(1f, SwitchMorph.checkFraction(1.2f), 0f)
        assertTrue(SwitchMorph.checkFraction(0.7f) in 0.4f..0.6f)
    }
}
