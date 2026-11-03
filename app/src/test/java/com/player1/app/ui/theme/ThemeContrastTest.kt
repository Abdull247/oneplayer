package com.player1.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.player1.app.model.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ThemeContrastTest {
    private val seeds = listOf(Color.White, Color.Black, Color(0xFF808080), Color(0xFFFFFF00), Color(0xFF0000FF))

    private fun assertScheme(name: String, s: androidx.compose.material3.ColorScheme) {
        fun ratio(a: Color, b: Color) = contrastRatio(a, b)
        assertTrue("$name primary/background ${ratio(s.primary, s.background)}", ratio(s.primary, s.background) >= 4.49f)
        assertTrue("$name primary/surface", ratio(s.primary, s.surface) >= 4.49f)
        assertTrue("$name onPrimary/primary", ratio(s.onPrimary, s.primary) >= 4.49f)
        assertTrue("$name onSecondary/secondary", ratio(s.onSecondary, s.secondary) >= 4.49f)
        assertTrue("$name secondary/background", ratio(s.secondary, s.background) >= 4.49f)
        assertTrue("$name onPrimaryContainer/primaryContainer ${ratio(s.onPrimaryContainer, s.primaryContainer)}", ratio(s.onPrimaryContainer, s.primaryContainer) >= 4.49f)
        assertTrue("$name onSurfaceVariant/background", ratio(s.onSurfaceVariant, s.background) >= 4.49f)
        assertTrue("$name onSurfaceVariant/surfaceVariant", ratio(s.onSurfaceVariant, s.surfaceVariant) >= 4.49f)
        assertTrue("$name onSurface/surface", ratio(s.onSurface, s.surface) >= 4.49f)
        assertTrue("$name outline/background ${ratio(s.outline, s.background)}", ratio(s.outline, s.background) >= 2.99f)
        assertTrue("$name primaryContainer distinct ${ratio(s.primaryContainer, s.background)}", ratio(s.primaryContainer, s.background) >= 1.14f)
    }

    @Test
    fun extremeSeedsMeetRatiosInLightAndDark() {
        for (seed in seeds) {
            assertScheme("light $seed", getSchemeForSeed(seed, isDark = false))
            assertScheme("dark $seed", getSchemeForSeed(seed, isDark = true))
        }
    }

    @Test
    fun amoledKeepsRatiosOnBlack() {
        for (seed in seeds) {
            val s = amoledScheme(getSchemeForSeed(seed, isDark = true))
            assertEquals(Color.Black, s.background)
            assertTrue(contrastRatio(s.primary, s.background) >= 4.49f)
            assertTrue(contrastRatio(s.onPrimary, s.primary) >= 4.49f)
            assertTrue(contrastRatio(s.onSurface, s.surface) >= 4.49f)
            assertTrue(contrastRatio(s.onSurfaceVariant, s.surfaceVariant) >= 4.49f)
            assertTrue(contrastRatio(s.outline, s.background) >= 2.99f)
        }
    }

    @Test
    fun presetsMeetRatiosAndStayClose() {
        for (p in ThemePreset.entries) {
            val seed = Color(p.seedColor ?: continue)
            for (dark in listOf(false, true)) {
                val s = getSchemeForSeed(seed, dark)
                assertScheme("${p.name} dark=$dark", s)
                // The pre-guard primary: seed darkened 10 % (light) or lightened 20 % (dark); the guard may only nudge it
                val old = if (dark) Color(
                    seed.red + (1 - seed.red) * 0.2f, seed.green + (1 - seed.green) * 0.2f, seed.blue + (1 - seed.blue) * 0.2f
                ) else Color(seed.red * 0.9f, seed.green * 0.9f, seed.blue * 0.9f)
                val delta = maxOf(abs(old.red - s.primary.red), abs(old.green - s.primary.green), abs(old.blue - s.primary.blue))
                assertTrue("${p.name} dark=$dark primary moved by $delta", delta < 0.2f)
            }
        }
    }

    @Test
    fun ensureContrastIsIdentityWhenAlreadyEnough() {
        val fg = Color(0xFF202020)
        assertEquals(fg, ensureContrast(fg, Color.White, 4.5f))
    }

    @Test
    fun ensureContrastDirectionFollowsBackground() {
        val onLight = ensureContrast(Color(0xFFEEEEEE), Color.White, 4.5f)
        val onDark = ensureContrast(Color(0xFF222222), Color.Black, 4.5f)
        assertTrue(relativeLuminance(onLight) < relativeLuminance(Color(0xFFEEEEEE)))
        assertTrue(relativeLuminance(onDark) > relativeLuminance(Color(0xFF222222)))
    }

    @Test
    fun luminanceAndRatioMatchWcagReferenceValues() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, contrastRatio(Color.White, Color.White), 0.001f)
        // #777777 on white is the classic 4.48:1 example
        assertEquals(4.48f, contrastRatio(Color(0xFF777777), Color.White), 0.02f)
    }

    @Test
    fun onColorPicksReadableSide() {
        assertEquals(Color.Black, onColorFor(Color.White))
        assertEquals(Color.White, onColorFor(Color.Black))
        assertEquals(Color.White, onColorFor(Color(0xFF6750A4)))
    }
}
