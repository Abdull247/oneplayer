package com.player1.app.ui.components

import com.player1.app.ui.screens.sortChipWidths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentGeometryTest {
    private val extra = SegmentGeometry.TrailingExtraDp

    @Test
    fun equalWidthsWithoutTrailing() {
        assertEquals(listOf(60f, 60f, 60f), SegmentGeometry.widths(180f, 3, 1.4f, 0f))
    }

    @Test
    fun integerPositionMatchesSortChipWidths() {
        for (sel in 0..3) assertEquals(sortChipWidths(300f, 4, sel, extra), SegmentGeometry.widths(300f, 4, sel.toFloat(), extra))
    }

    @Test
    fun widthsAlwaysSpanTheRow() {
        for (p in listOf(-0.2f, 0f, 0.3f, 1.5f, 2.9f, 3f, 3.2f)) {
            assertEquals(300f, SegmentGeometry.widths(300f, 4, p, extra).sum(), 0.01f)
        }
    }

    @Test
    fun pillSitsOnTheSelectedOptionAtRest() {
        val w = SegmentGeometry.widths(300f, 4, 2f, extra)
        val (left, width) = SegmentGeometry.pill(w, 2f)
        assertEquals(SegmentGeometry.lefts(w)[2], left, 0.001f)
        assertEquals(w[2], width, 0.001f)
    }

    @Test
    fun pillBlendsBetweenNeighbours() {
        val w = listOf(100f, 100f, 100f)
        val (left, width) = SegmentGeometry.pill(w, 0.5f)
        assertEquals(50f, left, 0.001f)
        assertEquals(100f, width, 0.001f)
    }

    @Test
    fun overshootIsClampedPastTheEnds() {
        val w = listOf(100f, 100f, 100f)
        val max = SegmentGeometry.Overshoot * 100f
        assertEquals(-max, SegmentGeometry.pill(w, -5f).first, 0.001f)
        assertEquals(200f + max, SegmentGeometry.pill(w, 9f).first, 0.001f)
        assertEquals(-SegmentGeometry.Overshoot, SegmentGeometry.clampPosition(-1f, 3), 0.0001f)
        assertEquals(2f + SegmentGeometry.Overshoot, SegmentGeometry.clampPosition(7f, 3), 0.0001f)
    }

    @Test
    fun stretchGrowsAroundTheSameCentre() {
        val (l0, w0) = SegmentGeometry.stretched(100f, 80f, 0f)
        assertEquals(100f, l0, 0.001f)
        assertEquals(80f, w0, 0.001f)
        val (l1, w1) = SegmentGeometry.stretched(100f, 80f, 1f)
        assertTrue(w1 > 80f)
        assertEquals(140f, l1 + w1 / 2f, 0.001f)
        assertTrue(SegmentGeometry.squash(1f) < 1f)
        assertEquals(1f, SegmentGeometry.squash(0f), 0f)
    }

    @Test
    fun weightIsOneOnTheOptionAndFadesOut() {
        assertEquals(1f, SegmentGeometry.weight(2, 2f), 0f)
        assertEquals(0.5f, SegmentGeometry.weight(2, 1.5f), 0.001f)
        assertEquals(0f, SegmentGeometry.weight(0, 2f), 0f)
    }

    @Test
    fun mirrorFlipsForRtl() {
        assertEquals(200f, SegmentGeometry.mirror(0f, 100f, 300f), 0f)
        assertEquals(0f, SegmentGeometry.mirror(200f, 100f, 300f), 0f)
    }

    @Test
    fun restingPillHasEqualInsetOnAllSides() {
        val w = SegmentGeometry.widths(300f, 3, 0f, 0f)
        for (sel in 0..2) {
            val r = SegmentGeometry.pillRect(w, sel.toFloat(), 0f, 300f, 48f, 4f)
            assertEquals(4f, r.top, 0.001f)
            assertEquals(48f - 4f, r.top + r.height, 0.001f)
            assertEquals(sel * 100f + 4f, r.left, 0.001f)
            assertEquals(sel * 100f + 100f - 4f, r.left + r.width, 0.001f)
        }
    }

    @Test
    fun cornersAreConcentric() {
        val r = SegmentGeometry.pillRect(listOf(100f, 100f), 0f, 0f, 200f, 48f, 4f)
        assertEquals(SegmentGeometry.trackRadius(48f), r.height / 2f + 4f, 0.001f)
    }

    @Test
    fun pillNeverExceedsTheTrackWhateverThePositionAndStretch() {
        val widths = SegmentGeometry.widths(300f, 4, 0f, 0f)
        val widest = widths.max()
        var p = -1f
        while (p <= 4f) {
            for (s in listOf(0f, 0.3f, 0.7f, 1f, 1.7f)) {
                val r = SegmentGeometry.pillRect(widths, p, s, 300f, 48f, 4f)
                assertTrue("height ${r.height}", r.height <= 48f - 8f + 1e-3f)
                assertTrue("width ${r.width}", r.width <= widest + 4f + 1e-3f)
                assertTrue("left ${r.left}", r.left >= -1e-3f)
                assertTrue("right ${r.left + r.width}", r.left + r.width <= 300f + 1e-3f)
                assertTrue(r.top >= 4f - 1e-3f)
            }
            p += 0.1f
        }
    }

    @Test
    fun overshootReachesTheTrackEdgeButNotBeyond() {
        val widths = SegmentGeometry.widths(300f, 3, 0f, 0f)
        assertEquals(0f, SegmentGeometry.pillRect(widths, -0.2f, 0f, 300f, 48f, 4f).left, 0.001f)
        val r = SegmentGeometry.pillRect(widths, 2.2f, 0f, 300f, 48f, 4f)
        assertEquals(300f, r.left + r.width, 0.001f)
    }

    @Test
    fun squashOnlyShrinksAndStretchOnlyLengthens() {
        val widths = SegmentGeometry.widths(300f, 3, 0f, 0f)
        val rest = SegmentGeometry.pillRect(widths, 1f, 0f, 300f, 48f, 4f)
        val moving = SegmentGeometry.pillRect(widths, 1f, 1f, 300f, 48f, 4f)
        assertTrue(moving.height < rest.height)
        assertTrue(moving.width >= rest.width)
    }
}

class ThemeHintTest {
    @Test
    fun hintIsFaintAndMoreVisibleInDark() {
        val p = androidx.compose.ui.graphics.Color(0xFFE91E63)
        val light = themeHintColor(p, isDark = false)
        val dark = themeHintColor(p, isDark = true)
        assertTrue(light.alpha in 0.04f..0.06f)
        assertTrue(dark.alpha in 0.06f..0.08f)
        assertEquals(0f, themeHintColor(androidx.compose.ui.graphics.Color.Unspecified, true).alpha, 0f)
    }

    @Test
    fun indicatorFillStaysTranslucentWithTheHint() {
        val onSurface = androidx.compose.ui.graphics.Color(0xFF1C1B1F)
        val p = androidx.compose.ui.graphics.Color(0xFF6750A4)
        assertTrue(navIndicatorColors(onSurface, false, p).fill.alpha in 0.10f..0.18f)
        assertTrue(navIndicatorColors(onSurface, true, p).fill.alpha in 0.12f..0.22f)
    }
}
