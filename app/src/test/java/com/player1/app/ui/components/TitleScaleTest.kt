package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleScaleTest {
    private val collapsed = 20f / 32f

    @Test fun scaleRunsFromOneToCollapsed() {
        assertEquals(1f, titleScaleAt(0f, collapsed), 1e-6f)
        assertEquals(collapsed, titleScaleAt(1f, collapsed), 1e-6f)
    }

    @Test fun expandedLayoutWidthIsTheAvailableWidth() {
        assertEquals(800, titleLayoutWidthPx(800, 1f))
    }

    @Test fun collapsedLayoutWidthGrowsSoTheScaledRowFillsTheSpace() {
        val w = titleLayoutWidthPx(800, collapsed)
        assertEquals(1280, w)
        assertTrue(w * collapsed >= 800f - 0.01f)
    }

    @Test fun scaledWidthNeverFallsShortOfTheAvailableWidth() {
        for (i in 0..20) {
            val s = titleScaleAt(i / 20f, collapsed)
            assertTrue(titleLayoutWidthPx(1000, s) * s >= 999.99f)
        }
    }

    @Test fun layoutWidthOnlyGrowsAsTheTitleShrinks() {
        var last = 0
        for (i in 0..20) {
            val w = titleLayoutWidthPx(1000, titleScaleAt(i / 20f, collapsed))
            assertTrue(w >= last)
            last = w
        }
    }

    @Test fun unboundedAndDegenerateInputsAreSafe() {
        assertEquals(Int.MAX_VALUE, titleLayoutWidthPx(Int.MAX_VALUE, 0.5f))
        assertEquals(500, titleLayoutWidthPx(500, 0f))
        assertEquals(1, titleLayoutWidthPx(0, 0.5f))
    }
}
