package com.player1.app.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionTest {
    @Test fun rawDurations() {
        assertEquals(120, Motion.FastMs)
        assertEquals(220, Motion.StandardMs)
        assertEquals(320, Motion.EmphasizedMs)
        assertEquals(160, Motion.PopupExitMs)
    }

    @Test fun popupScales() {
        assertEquals(0.92f, Motion.PopupEnterScale, 0f)
        assertEquals(0.96f, Motion.PopupExitScale, 0f)
    }

    @Test fun specsUseUnscaledDurations() {
        val m = MotionSpecs()
        assertEquals(120, m.fast<Float>().durationMillis)
        assertEquals(220, m.standard<Float>().durationMillis)
        assertEquals(320, m.emphasized<Float>().durationMillis)
        assertEquals(160, m.popupExit<Float>().durationMillis)
    }
}
