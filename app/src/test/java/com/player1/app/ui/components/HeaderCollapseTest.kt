package com.player1.app.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeaderCollapseTest {
    @Test
    fun progressIsZeroAtTopAndOneAtDistance() {
        assertEquals(0f, collapseProgress(0f, 200f), 0f)
        assertEquals(0.5f, collapseProgress(100f, 200f), 0f)
        assertEquals(1f, collapseProgress(200f, 200f), 0f)
    }

    @Test
    fun progressIsClamped() {
        assertEquals(1f, collapseProgress(5000f, 200f), 0f)
        assertEquals(0f, collapseProgress(-40f, 200f), 0f)
        assertEquals(1f, collapseProgress(Float.POSITIVE_INFINITY, 200f), 0f)
    }

    @Test
    fun zeroDistanceNeverCollapses() {
        assertEquals(0f, collapseProgress(300f, 0f), 0f)
        assertEquals(0f, collapseProgress(300f, -1f), 0f)
    }

    @Test
    fun lazyScrollOffsetIsFullyCollapsedOnceFirstItemIsGone() {
        assertEquals(37f, headerScrollPx(0, 37), 0f)
        assertEquals(1f, collapseProgress(headerScrollPx(1, 0), 200f), 0f)
        assertEquals(0f, collapseProgress(headerScrollPx(0, 0), 200f), 0f)
    }

    @Test
    fun lerpEndpoints() {
        assertEquals(10f, lerpFloat(10f, 4f, 0f), 0f)
        assertEquals(4f, lerpFloat(10f, 4f, 1f), 0f)
        assertEquals(7f, lerpFloat(10f, 4f, 0.5f), 0f)
    }

    @Test
    fun compactWindowKeepsFixed48dpBar() {
        val m = headerMetrics(statusBarTop = 24.dp, screenHeight = 360.dp, compact = true)
        assertEquals(72.dp, m.collapsed)
        assertEquals(m.collapsed, m.expanded)
        assertEquals(0.dp, m.distance)
    }

    @Test
    fun portraitHeaderExpandsToEighteenPercentOfScreen() {
        val m = headerMetrics(statusBarTop = 24.dp, screenHeight = 800.dp, compact = false)
        assertEquals(78.dp, m.collapsed)
        assertEquals(144.dp, m.expanded)
        assertEquals(66.dp, m.distance)
    }

    @Test
    fun expandedIsAtLeastFiftyDpTallerThanCollapsed() {
        val m = headerMetrics(statusBarTop = 24.dp, screenHeight = 400.dp, compact = false)
        assertTrue(m.expanded >= m.collapsed + 50.dp)
        assertEquals(128.dp, m.expanded)
    }
}
