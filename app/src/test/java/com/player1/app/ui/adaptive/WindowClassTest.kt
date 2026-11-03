package com.player1.app.ui.adaptive

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowClassTest {
    @Test fun widthThresholds() {
        assertEquals(WidthClass.Compact, widthClassOf(599))
        assertEquals(WidthClass.Medium, widthClassOf(600))
        assertEquals(WidthClass.Medium, widthClassOf(839))
        assertEquals(WidthClass.Expanded, widthClassOf(840))
    }

    @Test fun heightThresholds() {
        assertEquals(HeightClass.Compact, heightClassOf(479))
        assertEquals(HeightClass.Medium, heightClassOf(480))
        assertEquals(HeightClass.Medium, heightClassOf(899))
        assertEquals(HeightClass.Expanded, heightClassOf(900))
    }

    @Test fun railNeedsWideAndTall() {
        assertTrue(showNavRail(600, 480))
        assertTrue(showNavRail(1000, 700))
        assertFalse(showNavRail(800, 360))   // landscape phone
        assertFalse(showNavRail(599, 900))   // portrait phone / narrow window
        assertFalse(showNavRail(400, 800))
    }

    @Test fun columnCountHasFloor() {
        // 160dp cells with 12 spacing: 3 fit in 520, 2 in 340, and a narrow window still gets 2
        assertEquals(3, adaptiveColumnCount(availableSize = 520, spacing = 12, minSize = 160, minColumns = 2))
        assertEquals(2, adaptiveColumnCount(availableSize = 340, spacing = 12, minSize = 160, minColumns = 2))
        assertEquals(2, adaptiveColumnCount(availableSize = 200, spacing = 12, minSize = 160, minColumns = 2))
        assertEquals(5,adaptiveColumnCount(availableSize = 1000, spacing = 12, minSize = 160, minColumns = 2))
    }
}

class AdaptiveMinColumnsTest {
    @Test fun valueEquality() {
        assertEquals(adaptiveGridCells(), adaptiveGridCells())
        assertEquals(adaptiveGridCells().hashCode(), adaptiveGridCells().hashCode())
        assertFalse(adaptiveGridCells(160.dp) == adaptiveGridCells(200.dp))
        assertFalse(adaptiveGridCells(minColumns = 2) == adaptiveGridCells(minColumns = 3))
    }
}
