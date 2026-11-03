package com.player1.app.ui.components

import com.player1.app.ui.icons.P1Logo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpticalNudgeTest {
    @Test fun opticalCentreIsAThirdFromTheFlatEdge() {
        val third = P1Logo.TRI_LEFT_X + (P1Logo.TRI_TIP_X - P1Logo.TRI_LEFT_X) / 3f
        assertEquals(third, P1Logo.CENTRE_X, 0.5f)
    }

    @Test fun opticalCentreIsLeftOfTheInkBoundingBox() {
        assertTrue(P1Logo.CENTRE_X < P1Logo.INK_CENTRE_X - 20f)
    }

    @Test fun nudgeMovesTheOpticalCentreOntoTheTarget() {
        val (nx, ny) = opticalNudge(210f, 210f)
        assertEquals(210f, P1Logo.CENTRE_X + nx, 1e-4f)
        assertEquals(210f, P1Logo.CENTRE_Y + ny, 1e-4f)
    }

    @Test fun boxNudgeShiftsTheMarkRightAndBarelyVertically() {
        val (nx, ny) = markBoxNudge()
        assertTrue(nx > 20f && nx < 40f)
        assertTrue(kotlin.math.abs(ny) < 8f)
    }

    @Test fun circleNudgeIsSmallBecauseTheLogoIsAlreadyDrawnCentred() {
        val (nx, ny) = markCircleNudge()
        assertTrue(kotlin.math.abs(nx) < 6f && kotlin.math.abs(ny) < 2f)
    }
}
