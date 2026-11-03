package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerGeometryTest {
    private val bounds = MiniBounds(minX = 12f, minY = 100f, maxX = 300f, maxY = 600f)

    @Test
    fun baseWidthIsTwoHundredOnPhonesAndLargerOnTablets() {
        assertEquals(200f, miniBaseWidth(360f), 0.001f)
        assertEquals(300f, miniBaseWidth(800f), 0.001f)
    }

    @Test
    fun baseWidthNeverExceedsSixtyPercentOfTheWindow() {
        assertEquals(180f, miniBaseWidth(300f), 0.001f)
        assertEquals(0f, miniBaseWidth(-5f), 0.001f)
    }

    @Test
    fun landscapeVideoKeepsItsAspectAtBaseWidth() {
        val s = miniPlayerSize(16f / 9f, 200f)
        assertEquals(200f, s.width, 0.001f)
        assertEquals(112.5f, s.height, 0.001f)
    }

    @Test
    fun squareVideoIsBaseWidthSquare() {
        val s = miniPlayerSize(1f, 200f)
        assertEquals(200f, s.width, 0.001f)
        assertEquals(200f, s.height, 0.001f)
    }

    @Test
    fun portraitVideoIsTallerThanWide() {
        val s = miniPlayerSize(9f / 16f, 200f)
        assertEquals(250f, s.height, 0.001f)
        assertEquals(250f * 9f / 16f, s.width, 0.001f)
        assertEquals(9f / 16f, s.width / s.height, 0.001f)
    }

    @Test
    fun extremeAspectsAreClamped() {
        val wide = miniPlayerSize(10f, 200f)
        assertEquals(MiniPlayerSpec.MaxAspect, wide.width / wide.height, 0.001f)
        val tall = miniPlayerSize(0.1f, 200f)
        assertEquals(MiniPlayerSpec.MinAspect, tall.width / tall.height, 0.001f)
    }

    @Test
    fun unknownAspectFallsBackToSixteenByNine() {
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val s = miniPlayerSize(bad, 160f)
            assertEquals(16f / 9f, s.width / s.height, 0.001f)
        }
    }

    @Test
    fun sizeIsScaledDownToFitKeepingAspect() {
        val s = miniPlayerSize(9f / 16f, 200f, maxWidth = 500f, maxHeight = 125f)
        assertEquals(125f, s.height, 0.001f)
        assertEquals(9f / 16f, s.width / s.height, 0.001f)
        val unchanged = miniPlayerSize(16f / 9f, 200f, maxWidth = 500f, maxHeight = 500f)
        assertEquals(200f, unchanged.width, 0.001f)
    }

    @Test
    fun boundsKeepTheBoxInsideTheInsetsAndMargin() {
        val b = miniBounds(
            containerWidth = 400f, containerHeight = 800f, size = MiniSize(200f, 100f),
            insets = MiniInsets(left = 10f, top = 50f, right = 20f, bottom = 120f), margin = 12f
        )
        assertEquals(22f, b.minX, 0.001f)
        assertEquals(62f, b.minY, 0.001f)
        assertEquals(400f - 20f - 12f - 200f, b.maxX, 0.001f)
        assertEquals(800f - 120f - 12f - 100f, b.maxY, 0.001f)
    }

    @Test
    fun boundsNeverInvertWhenTheContainerIsTooSmall() {
        val b = miniBounds(100f, 100f, MiniSize(200f, 200f), MiniInsets(0f, 0f, 0f, 0f), 12f)
        assertEquals(b.minX, b.maxX, 0.001f)
        assertEquals(b.minY, b.maxY, 0.001f)
    }

    @Test
    fun clampPullsAPositionIntoTheBounds() {
        assertEquals(MiniPos(12f, 100f), clampMiniPos(MiniPos(-50f, 0f), bounds))
        assertEquals(MiniPos(300f, 600f), clampMiniPos(MiniPos(999f, 999f), bounds))
        assertEquals(MiniPos(150f, 300f), clampMiniPos(MiniPos(150f, 300f), bounds))
    }

    @Test
    fun cornerPositionsAreTheBoundsCorners() {
        assertEquals(MiniPos(12f, 100f), miniCornerPos(MiniCorner.TopLeft, bounds))
        assertEquals(MiniPos(300f, 100f), miniCornerPos(MiniCorner.TopRight, bounds))
        assertEquals(MiniPos(12f, 600f), miniCornerPos(MiniCorner.BottomLeft, bounds))
        assertEquals(MiniPos(300f, 600f), miniCornerPos(MiniCorner.BottomRight, bounds))
    }

    @Test
    fun nearestCornerFollowsTheHalvesOfTheRange() {
        assertEquals(MiniCorner.TopLeft, nearestMiniCorner(MiniPos(20f, 120f), bounds))
        assertEquals(MiniCorner.TopRight, nearestMiniCorner(MiniPos(290f, 120f), bounds))
        assertEquals(MiniCorner.BottomLeft, nearestMiniCorner(MiniPos(20f, 580f), bounds))
        assertEquals(MiniCorner.BottomRight, nearestMiniCorner(MiniPos(290f, 580f), bounds))
    }

    @Test
    fun exactlyOnTheMiddleLinePrefersTopLeft() {
        assertEquals(MiniCorner.TopLeft, nearestMiniCorner(MiniPos(156f, 350f), bounds))
    }

    @Test
    fun aFlickBeatsAShortDragAcrossTheMiddle() {
        // Released just right of centre, but flung hard to the left
        val pos = MiniPos(170f, 580f)
        assertEquals(MiniCorner.BottomRight, snapMiniCorner(pos, 0f, 0f, bounds))
        assertEquals(MiniCorner.BottomLeft, snapMiniCorner(pos, -1500f, 0f, bounds))
    }

    @Test
    fun snapProjectionIsClampedToTheBounds() {
        assertEquals(MiniCorner.TopRight, snapMiniCorner(MiniPos(200f, 200f), 100000f, -100000f, bounds))
    }

    @Test
    fun snapWithNoVelocityIsTheNearestCorner() {
        assertEquals(MiniCorner.TopLeft, snapMiniCorner(MiniPos(40f, 150f), 0f, 0f, bounds))
    }

    @Test
    fun stateTracksActiveAndCorner() {
        val state = MiniPlayerState()
        assertFalse(state.active.value)
        assertEquals(MiniCorner.BottomRight, state.corner.value)
        state.enter()
        state.setCorner(MiniCorner.TopLeft)
        assertTrue(state.active.value)
        state.leave()
        assertFalse(state.active.value)
        // The corner is remembered for the next time
        assertEquals(MiniCorner.TopLeft, state.corner.value)
    }
}
