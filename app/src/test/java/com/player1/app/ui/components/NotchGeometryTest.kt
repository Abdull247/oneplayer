package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotchGeometryTest {
    // 58 dp button raised 29%, 5 dp gap (units are dp here; the maths is scale free)
    private val g = NotchGeometry(centreU = 150f, buttonRadius = 29f, raise = 58f * PlayButtonRaiseFraction, gap = 5f, fillet = 8f)

    @Test fun centreSitsInsideTheBarByRadiusMinusRaise() {
        assertEquals(29f - 16.82f, g.centreDepth, 0.01f)
        assertTrue(g.centreDepth > 0f)
    }

    @Test fun notchCircleMeetsTheEdgeAtTheHalfChord() {
        val dx = g.halfChord
        val dy = -g.centreDepth
        assertEquals(g.notchRadius, sqrt(dx * dx + dy * dy), 1e-3f)
    }

    @Test fun notchDepthIsAboveTheBarThicknessWithMargin() {
        // pill 64 dp thick: the notch reaches about 46 dp, leaving the icons' row free below
        assertTrue(g.depth < 50f)
        assertEquals(g.centreDepth + g.notchRadius, g.depth, 1e-4f)
    }

    @Test fun anglesRunFromUpperLeftToUpperRightThroughTheBottom() {
        assertTrue(g.leftAngle < -90f && g.leftAngle > -180f)
        assertTrue(g.rightAngle < 0f && g.rightAngle > -90f)
        // sweeping counter-clockwise from left to right covers more than a half turn
        assertTrue(360f - (g.rightAngle - g.leftAngle) > 180f)
    }


    private fun sqrt(v: Float) = kotlin.math.sqrt(v)
}
