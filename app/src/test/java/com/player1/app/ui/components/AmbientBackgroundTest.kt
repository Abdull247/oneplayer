package com.player1.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientBackgroundTest {

    @Test
    fun blobPathIsClosedOverOneLoop() {
        AmbientSpec.Blobs.forEach { blob ->
            val start = ambientBlobCenter(blob, 0f)
            val end = ambientBlobCenter(blob, 1f)
            assertEquals(start.x, end.x, 1e-4f)
            assertEquals(start.y, end.y, 1e-4f)
        }
    }

    @Test
    fun blobsStayNearTheScreen() {
        AmbientSpec.Blobs.forEach { blob ->
            for (i in 0..200) {
                val c = ambientBlobCenter(blob, i / 200f)
                assertTrue("x=${c.x}", c.x in -0.1f..1.1f)
                assertTrue("y=${c.y}", c.y in -0.1f..1.1f)
            }
        }
    }

    @Test
    fun loopTakesAboutThirtySixSecondsAndFastestAxisAThird() {
        assertTrue(AmbientSpec.LoopMillis in 33_000..39_000)
        AmbientSpec.Blobs.forEach { blob ->
            val fastest = maxOf(blob.fx, blob.fy)
            val cycle = AmbientSpec.LoopMillis / fastest
            assertTrue("cycle $cycle ms", cycle in 6_000..12_000)
        }
    }

    @Test
    fun twoBlobsEachTravelAboutTwoThirdsOfTheScreenAndOverlapSometimes() {
        assertEquals(2, AmbientSpec.Blobs.size)
        AmbientSpec.Blobs.forEach { blob ->
            assertTrue(blob.ampX * 2 in 0.60f..0.76f)
            assertTrue(blob.ampY * 2 in 0.60f..0.76f)
        }
        var closest = Float.MAX_VALUE
        var farthest = 0f
        for (i in 0..1000) {
            val a = ambientBlobCenter(AmbientSpec.Blobs[0], i / 1000f)
            val b = ambientBlobCenter(AmbientSpec.Blobs[1], i / 1000f)
            val d = kotlin.math.hypot(a.x - b.x, a.y - b.y)
            closest = minOf(closest, d)
            farthest = maxOf(farthest, d)
        }
        assertTrue("closest $closest", closest < 0.15f)
        assertTrue("farthest $farthest", farthest > 0.5f)
    }

    @Test
    fun secondGlowIsTheHueComplementOfPrimary() {
        val bg = Color(0xFF121212)
        val red = Color(0xFFE53935)
        val comp = ambientComplement(red, bg)
        val h = rgbToHsl(comp)[0]
        assertTrue("hue $h", h in 165f..195f)
        assertEquals(comp, ambientColors(red, bg)[1].copy(alpha = 1f))
    }

    @Test
    fun greyWhiteAndBlackPrimariesFallBackToABlueGlow() {
        for (seed in listOf(Color.Black, Color.White, Color(0xFF808080))) {
            for (bg in listOf(Color(0xFF121212), Color.Black, Color(0xFFFBFCFD))) {
                val comp = ambientComplement(seed, bg)
                val hsl = rgbToHsl(comp)
                assertTrue("seed $seed bg $bg sat ${hsl[1]}", hsl[1] > 0.1f)
                assertTrue(com.player1.app.ui.theme.contrastRatio(comp, bg) >= 2.9f)
            }
        }
    }

    @Test
    fun hslRoundTrips() {
        val c = Color(0xFF6750A4)
        val hsl = rgbToHsl(c)
        val back = hslToRgb(hsl[0], hsl[1], hsl[2])
        assertEquals(c.red, back.red, 1e-3f)
        assertEquals(c.green, back.green, 1e-3f)
        assertEquals(c.blue, back.blue, 1e-3f)
    }

    @Test
    fun blobsDoNotMoveInLockstep() {
        val a = ambientBlobCenter(AmbientSpec.Blobs[0], 0.3f)
        val b = ambientBlobCenter(AmbientSpec.Blobs[1], 0.3f)
        assertTrue(a != b)
    }

    @Test
    fun alphasStayInTheirBandForEveryMode() {
        val light = ambientAlphas(false, false)
        val dark = ambientAlphas(true, false)
        val amoled = ambientAlphas(true, true)
        assertTrue(light.primary in 0.10f..0.14f)
        assertTrue(dark.primary in 0.22f..0.30f)
        for (a in listOf(light, dark, amoled)) listOf(a.primary, a.tertiary).forEach { assertTrue(it in 0.10f..0.34f) }
        assertTrue(amoled.primary < dark.primary && light.primary < amoled.primary)
    }

    @Test
    fun colorsKeepThemeHueAndGetModeAlpha() {
        val primary = Color(0xFF6750A4)
        val dark = ambientColors(primary, background = Color(0xFF121212))
        assertEquals(AmbientSpec.Blobs.size, dark.size)
        assertEquals(primary.red, dark[0].red, 1e-2f)
        assertEquals(ambientAlphas(true, false).primary, dark[0].alpha, 1e-2f)

        val amoled = ambientColors(primary, background = Color.Black)
        assertEquals(ambientAlphas(true, true).primary, amoled[0].alpha, 1e-2f)

        val light = ambientColors(primary, background = Color(0xFFFBFCFD))
        assertEquals(ambientAlphas(false, false).tertiary, light[1].alpha, 1e-2f)
    }

    @Test
    fun glassCardUsesBarsTierTintAndBorder() {
        val outline = Color(0xFF79747E)
        val (darkFill, border) = glassCardColors(GlassTier.Bars, isDark = true, outline = outline, selectedFill = null)
        assertEquals(Color.White.copy(alpha = DarkCardTint), darkFill)
        assertEquals(outline.copy(alpha = GlassTier.Bars.border), border)
        val (lightFill, _) = glassCardColors(GlassTier.Bars, isDark = false, outline = outline, selectedFill = null)
        assertEquals(Color.White.copy(alpha = LightBarsTint), lightFill)
        val selected = Color(0xFF123456)
        assertEquals(selected, glassCardColors(GlassTier.Bars, true, outline, selected).first)
    }

    @Test
    fun phaseStartsAtStaticPhaseAndWraps() {
        assertEquals(AmbientSpec.StaticPhase, ambientPhaseAt(0), 1e-6f)
        assertEquals(AmbientSpec.StaticPhase, ambientPhaseAt(AmbientSpec.LoopMillis.toLong()), 1e-6f)
        val half = ambientPhaseAt(AmbientSpec.LoopMillis / 2L)
        assertEquals(AmbientSpec.StaticPhase + 0.5f, half, 1e-6f)
        for (ms in listOf(0L, 1L, 17_999L, 35_999L, 36_000L, 12_345_678L)) {
            assertTrue(ambientPhaseAt(ms) in 0f..1f)
        }
    }

    @Test
    fun blobMovesSmoothlyPerTickAndIsNoticeablyFast() {
        var worst = 0f
        AmbientSpec.Blobs.forEach { blob ->
            var t = 0L
            var prev = ambientBlobCenter(blob, ambientPhaseAt(0))
            while (t < AmbientSpec.LoopMillis) {
                t += AmbientTickMillis
                val c = ambientBlobCenter(blob, ambientPhaseAt(t))
                worst = maxOf(worst, kotlin.math.abs(c.x - prev.x), kotlin.math.abs(c.y - prev.y))
                prev = c
            }
        }
        assertTrue("worst step $worst", worst < 0.015f)
        // At least 0.2% of the screen per tick, or the drift cannot be seen
        assertTrue("worst step $worst", worst > 0.002f)
    }
}

class NavIndicatorColorsTest {
    private val onSurface = Color(0xFF1C1B1F)

    @Test
    fun lightIndicatorIsAFaintNeutralTintOfOnSurface() {
        val c = navIndicatorColors(onSurface, isDark = false)
        assertEquals(NavIndicatorSpec.LightFillAlpha, c.fill.alpha, 1e-2f)
        assertEquals(onSurface.red, c.fill.red, 1e-2f)
        assertTrue(c.fill.alpha in 0.08f..0.12f)
    }

    @Test
    fun darkIndicatorIsALowAlphaWhite() {
        val c = navIndicatorColors(onSurface, isDark = true)
        assertEquals(Color.White.red, c.fill.red, 1e-3f)
        assertTrue(c.fill.alpha in 0.10f..0.14f)
    }

    @Test
    fun innerShadowIsDarkAndSubtle() {
        for (dark in listOf(false, true)) {
            val s = navIndicatorColors(onSurface, dark).innerShadow
            assertEquals(0f, s.red, 0f)
            assertTrue(s.alpha in 0.05f..0.35f)
        }
    }

    @Test
    fun stretchIsZeroAtRestAndCapsAtOne() {
        assertEquals(0f, navIndicatorStretch(2f, 2f), 0f)
        assertEquals(1f, navIndicatorStretch(0f, 5f), 0f)
        assertTrue(navIndicatorStretch(2.5f, 3f) in 0.01f..0.99f)
    }

    @Test
    fun indicatorSpringIsUnderdamped() {
        assertTrue(com.player1.app.ui.motion.Motion.IndicatorDamping in 0.5f..0.6f)
        assertTrue(com.player1.app.ui.motion.Motion.IndicatorStiffness in 220f..300f)
    }
}
