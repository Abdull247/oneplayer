package com.player1.app.model

import androidx.media3.ui.CaptionStyleCompat
import com.player1.app.ui.screens.player.captionEdgeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SubtitleStyleTest {

    @Test
    fun defaultsAreClearBackgroundWithShadow() {
        val d = SubtitleSettings()
        assertEquals(SUBTITLE_WHITE, subtitleArgb(d.textColor, d.textOpacityPct))
        assertEquals(0, subtitleArgb(d.backgroundColor, d.backgroundOpacityPct) ushr 24)
        assertEquals(SubtitleEdgeStyle.DROP_SHADOW, d.edgeStyle)
        assertEquals(DEFAULT_SUBTITLE_POSITION, d.positionFraction, 0f)
        assertEquals(24f, d.fontSizeSp, 0f)
        assertEquals(d, d.sanitized())
    }

    @Test
    fun opacityComposesIntoAlpha() {
        assertEquals(0xFFFFEB3B.toInt(), subtitleArgb(0xFFFFEB3B.toInt(), 100))
        assertEquals(0x00FFEB3B, subtitleArgb(0xFFFFEB3B.toInt(), 0))
        assertEquals(0x80FFEB3B.toInt(), subtitleArgb(0xFFFFEB3B.toInt(), 50))
        // The colour's own alpha is ignored; out-of-range opacity is clamped
        assertEquals(0xFF123456.toInt(), subtitleArgb(0x12123456, 250))
        assertEquals(0x00123456, subtitleArgb(0x12123456, -5))
    }

    @Test
    fun opacityIsMonotonic() {
        var last = -1
        for (p in 0..100) {
            val a = subtitleArgb(0, p) ushr 24
            org.junit.Assert.assertTrue(a >= last)
            last = a
        }
        assertEquals(255, last)
    }

    @Test
    fun edgeStylesMapToMedia3Types() {
        assertEquals(CaptionStyleCompat.EDGE_TYPE_NONE, captionEdgeType(SubtitleEdgeStyle.NONE))
        assertEquals(CaptionStyleCompat.EDGE_TYPE_OUTLINE, captionEdgeType(SubtitleEdgeStyle.OUTLINE))
        assertEquals(CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, captionEdgeType(SubtitleEdgeStyle.DROP_SHADOW))
        assertEquals(CaptionStyleCompat.EDGE_TYPE_RAISED, captionEdgeType(SubtitleEdgeStyle.RAISED))
        assertEquals(CaptionStyleCompat.EDGE_TYPE_DEPRESSED, captionEdgeType(SubtitleEdgeStyle.DEPRESSED))
        assertEquals(SubtitleEdgeStyle.entries.size, SubtitleEdgeStyle.entries.map(::captionEdgeType).toSet().size)
    }

    @Test
    fun sanitizingClampsAndForcesOpaqueColours() {
        val s = SubtitleSettings(
            fontSizeSp = 400f, textColor = 0x00FF0000, textOpacityPct = 900,
            backgroundColor = 0x11000000, backgroundOpacityPct = -3, edgeColor = 0x0000FF00
        ).sanitized()
        assertEquals(48f, s.fontSizeSp, 0f)
        assertEquals(0xFFFF0000.toInt(), s.textColor)
        assertEquals(100, s.textOpacityPct)
        assertEquals(SUBTITLE_BLACK, s.backgroundColor)
        assertEquals(0, s.backgroundOpacityPct)
        assertEquals(0xFF00FF00.toInt(), s.edgeColor)
        assertEquals(24f, SubtitleSettings(fontSizeSp = Float.NaN).sanitized().fontSizeSp, 0f)
    }

    @Test
    fun fractionMapsBottomToTopMonotonically() {
        assertEquals(SUBTITLE_BOTTOM_FRACTION_MIN, subtitleBottomPaddingFraction(0f), 0f)
        assertEquals(SUBTITLE_BOTTOM_FRACTION_MAX, subtitleBottomPaddingFraction(1f), 1e-6f)
        assertEquals(SUBTITLE_BOTTOM_FRACTION_LOWEST, subtitleBottomPaddingFraction(-3f), 1e-6f)
        assertEquals(SUBTITLE_BOTTOM_FRACTION_MAX, subtitleBottomPaddingFraction(9f), 1e-6f)
        assertEquals(SUBTITLE_BOTTOM_FRACTION_MIN, subtitleBottomPaddingFraction(Float.NaN), 0f)
        var last = -1f
        for (i in -50..100) {
            val f = subtitleBottomPaddingFraction(i / 100f)
            org.junit.Assert.assertTrue(f > last)
            last = f
        }
    }

    // 2.39:1 film on a 1920x1200 screen: the picture is 1920x803 at y 198..1001
    private val filmTop = 198f
    private val filmBottom = 1001f
    private val screenH = 1200f

    private fun assertTrue(b: Boolean) = org.junit.Assert.assertTrue(b)

    @Test
    fun positionsFromZeroUpKeepTheOldLookRelativeToThePicture() {
        val h = filmBottom - filmTop
        for (i in 0..100) {
            val p = i / 100f
            val y = subtitleTextBottom(filmTop, filmBottom, screenH, 0f, 0f, p)
            assertEquals(filmBottom - subtitleBottomPaddingFraction(p) * h, y, 1e-3f)
            // View placement for a frame that is the picture: the old fraction, no shift
            val placement = subtitleViewPlacement(filmTop, filmBottom, y)
            assertEquals(subtitleBottomPaddingFraction(p), placement.bottomPaddingFraction, 1e-5f)
            assertEquals(0f, placement.translationY, 1e-3f)
        }
    }

    @Test
    fun negativePositionsUseTheLetterboxAndStopAtTheScreenEdge() {
        val inset = 48f
        val margin = 16f
        val limit = screenH - inset - margin
        var last = subtitleTextBottom(filmTop, filmBottom, screenH, inset, margin, 0f)
        for (i in -1 downTo -50) {
            val y = subtitleTextBottom(filmTop, filmBottom, screenH, inset, margin, i / 100f)
            assertTrue(y >= last)
            assertTrue(y <= limit + 1e-3f)
            last = y
        }
        // The lowest position sits at the limit: well below the picture, inside the screen
        assertEquals(limit, subtitleTextBottom(filmTop, filmBottom, screenH, inset, margin, SUBTITLE_POSITION_MIN), 1e-3f)
        assertTrue(limit > filmBottom)
        // Below the picture's own frame the view is shifted down instead of padded
        val placement = subtitleViewPlacement(filmTop, filmBottom, limit)
        assertEquals(0f, placement.bottomPaddingFraction, 0f)
        assertEquals(limit - filmBottom, placement.translationY, 1e-3f)
    }

    @Test
    fun aPictureFillingTheScreenNeverPutsTextOutsideIt() {
        for (i in -50..100) {
            val y = subtitleTextBottom(0f, screenH, screenH, 40f, 12f, i / 100f)
            assertTrue(y <= screenH - 52f + 1e-3f)
            assertTrue(y >= 0f)
        }
        // NaN and out-of-range positions behave like 0 and the ends
        assertEquals(subtitleTextBottom(0f, screenH, screenH, 0f, 0f, 0f), subtitleTextBottom(0f, screenH, screenH, 0f, 0f, Float.NaN), 0f)
        assertEquals(subtitleTextBottom(0f, screenH, screenH, 0f, 0f, -0.5f), subtitleTextBottom(0f, screenH, screenH, 0f, 0f, -9f), 0f)
    }

    @Test
    fun cropAndZoomUseTheScreenBottomAsReference() {
        // Crop: the picture runs 200 px past both screen edges; the reference is the screen
        val crop = subtitleTextBottom(-200f, screenH + 200f, screenH, 0f, 0f, 0.05f)
        assertEquals(subtitleTextBottom(0f, screenH, screenH, 0f, 0f, 0.05f), crop, 1e-3f)
        // The frame (the content frame) is bigger than the screen: padding is measured from its own bottom
        val placement = subtitleViewPlacement(-200f, screenH + 200f, crop)
        assertEquals(200f + (screenH - crop), placement.bottomPaddingFraction * (screenH + 400f), 1e-2f)
        // A degenerate picture falls back to the screen
        assertEquals(crop, subtitleTextBottom(500f, 500f, screenH, 0f, 0f, 0.05f), 1e-3f)
    }

    @Test
    fun sidePaddingKeepsACropFrameOnTheScreen() {
        assertEquals(Pair(0, 0), subtitleSidePadding(0f, 1920f, 1920f, 0f, 0f))
        assertEquals(Pair(0, 0), subtitleSidePadding(240f, 1680f, 1920f, 0f, 0f))
        assertEquals(Pair(300, 300), subtitleSidePadding(-300f, 2220f, 1920f, 0f, 0f))
        assertEquals(Pair(80, 80), subtitleSidePadding(0f, 1920f, 1920f, 80f, 80f))
    }

    @Test
    fun defaultPositionSitsOnTheSlidersGrid() {
        // The default sits on the slider's 5% grid
        val steps = SUBTITLE_POSITION_STEPS + 1
        val grid = (SUBTITLE_POSITION_MIN + (1f - SUBTITLE_POSITION_MIN) * (11f / steps))
        assertEquals(DEFAULT_SUBTITLE_POSITION, grid, 1e-5f)
    }

    @Test
    fun storedNegativePositionsStayValidAndOldOnesUntouched() {
        assertEquals(-0.3f, resolveStoredSubtitlePosition(-0.3f, null), 0f)
        assertEquals(SUBTITLE_POSITION_MIN, resolveStoredSubtitlePosition(-9f, null), 0f)
        assertEquals(0.35f, resolveStoredSubtitlePosition(0.35f, null), 0f)
        assertEquals(-0.2f, SubtitleSettings(positionFraction = -0.2f).sanitized().positionFraction, 0f)
        assertEquals(SUBTITLE_POSITION_MIN, SubtitleSettings(positionFraction = -2f).sanitized().positionFraction, 0f)
    }

    @Test
    fun legacyBottomPaddingMigratesToSmallFraction() {
        assertEquals(DEFAULT_SUBTITLE_POSITION, migrateSubtitlePosition(SubtitlePosition.BOTTOM, 20), 0.01f)
        assertEquals(0f, migrateSubtitlePosition(SubtitlePosition.BOTTOM, -50), 0f)
        assertEquals(1f, migrateSubtitlePosition(SubtitlePosition.BOTTOM, 1000), 0f)
        org.junit.Assert.assertTrue(migrateSubtitlePosition(SubtitlePosition.BOTTOM, 100) > migrateSubtitlePosition(SubtitlePosition.BOTTOM, 20))
    }

    @Test
    fun legacyTopMigratesNearTheTop() {
        org.junit.Assert.assertTrue(migrateSubtitlePosition(SubtitlePosition.TOP, 20) >= 0.85f)
    }

    @Test
    fun storedPositionPrefersFractionThenLegacy() {
        assertEquals(0.4f, resolveStoredSubtitlePosition(0.4f, "TOP"), 0f)
        assertEquals(1f, resolveStoredSubtitlePosition(7f, null), 0f)
        assertEquals(migrateSubtitlePosition(SubtitlePosition.TOP, 20), resolveStoredSubtitlePosition(null, "TOP"), 0f)
        assertEquals(DEFAULT_SUBTITLE_POSITION, resolveStoredSubtitlePosition(null, null), 0.01f)
        assertEquals(DEFAULT_SUBTITLE_POSITION, resolveStoredSubtitlePosition(null, "garbage"), 0.01f)
    }

    @Test
    fun sanitizingClampsPosition() {
        assertEquals(1f, SubtitleSettings(positionFraction = 4f).sanitized().positionFraction, 0f)
        assertEquals(DEFAULT_SUBTITLE_POSITION, SubtitleSettings(positionFraction = Float.NaN).sanitized().positionFraction, 0f)
    }

    @Test
    fun swatchesAreOpaqueAndDistinct() {
        listOf(SUBTITLE_TEXT_COLORS, SUBTITLE_BACKGROUND_COLORS, SUBTITLE_EDGE_COLORS).forEach { list ->
            assertEquals(list.size, list.toSet().size)
            list.forEach { assertEquals(0xFF, it ushr 24) }
        }
        assertNotEquals(SUBTITLE_TEXT_COLORS.first(), SUBTITLE_TEXT_COLORS.last())
    }
}
