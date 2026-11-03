package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshIndicatorTest {
    @Test
    fun targetFollowsThePullAndClampsToOne() {
        assertEquals(0f, refreshTarget(0f, false), 0f)
        assertEquals(0.4f, refreshTarget(0.4f, false), 0f)
        assertEquals(1f, refreshTarget(1.7f, false), 0f)
        assertEquals(0f, refreshTarget(-0.2f, false), 0f)
    }

    @Test
    fun refreshingHoldsAtOneEvenWithoutADrag() {
        assertEquals(1f, refreshTarget(0f, true), 0f)
        assertEquals(1f, refreshTarget(0.3f, true), 0f)
    }
}
