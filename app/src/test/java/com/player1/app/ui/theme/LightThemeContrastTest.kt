package com.player1.app.ui.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.player1.app.model.ThemePreset
import com.player1.app.ui.components.GlassTier
import com.player1.app.ui.components.LightBarsBorder
import com.player1.app.ui.components.LightBarsTint
import com.player1.app.ui.components.effectiveGlassColor
import com.player1.app.ui.components.glassBorderAlpha
import com.player1.app.ui.components.glassTierTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightThemeContrastTest {
    private val extremeSeeds = listOf(Color.White, Color.Black, Color(0xFF808080), Color(0xFFFFFF00), Color(0xFF0000FF), Color(0xFFFF0000))

    private fun allSeeds(): List<Pair<String, Color>> =
        ThemePreset.entries.mapNotNull { p -> p.seedColor?.let { p.name to Color(it) } } +
            extremeSeeds.map { "custom $it" to it }

    @Test
    fun lightTextIsCrispForEverySeed() {
        for ((name, seed) in allSeeds()) {
            val s = getSchemeForSeed(seed, isDark = false)
            val onSurface = contrastRatio(s.onSurface, s.background)
            val variant = contrastRatio(s.onSurfaceVariant, s.background)
            assertTrue("$name onSurface $onSurface", onSurface >= 12f)
            assertTrue("$name onSurfaceVariant $variant", variant >= 7f)
            assertTrue("$name outline", contrastRatio(s.outline, s.background) >= 4.49f)
        }
    }

    @Test
    fun navIconsReadOnThePillGlass() {
        for ((name, seed) in allSeeds()) {
            val s = getSchemeForSeed(seed, isDark = false)
            val glass = effectiveGlassColor(s.background, s.primary, isDark = false)
            val inactive = contrastRatio(s.onSurfaceVariant, glass)
            val active = contrastRatio(s.primary, glass)
            assertTrue("$name inactive icon/glass $inactive", inactive >= 4.5f)
            assertTrue("$name active icon/glass $active", active >= 4.5f)
            // A mid-grey blurred backdrop under the glass still keeps the icons readable
            val greyGlass = effectiveGlassColor(Color(0xFF808080), s.primary, isDark = false)
            assertTrue("$name inactive icon/grey glass", contrastRatio(s.onSurfaceVariant, greyGlass) >= 4.5f)
        }
    }

    @Test
    fun lightGlassIsBrighterThanThePageAndStrongerThanDark() {
        val bg = Color(0xFFFBFCFD)
        val glass = effectiveGlassColor(bg, Color(0xFF6750A4), isDark = false)
        assertTrue(relativeLuminance(glass) > 0.9f)
        assertEquals(LightBarsTint, glassTierTint(GlassTier.Bars, isDark = false), 0f)
        assertEquals(GlassTier.Bars.tint, glassTierTint(GlassTier.Bars, isDark = true), 0f)
        assertEquals(LightBarsBorder, glassBorderAlpha(GlassTier.Bars, isDark = false), 0f)
        assertEquals(GlassTier.Bars.border, glassBorderAlpha(GlassTier.Bars, isDark = true), 0f)
        assertEquals(GlassTier.Surface.tint, glassTierTint(GlassTier.Surface, isDark = false), 0f)
        assertTrue(LightBarsTint in 0.62f..0.74f)
    }

    @Test
    fun hardenedDynamicLightSchemeMeetsTheSameRatios() {
        // A pale, low-contrast stand-in for a wallpaper-derived scheme
        val weak = lightColorScheme(
            primary = Color(0xFF9EC6A0),
            surface = Color(0xFFF4FBF3),
            background = Color(0xFFF4FBF3),
            surfaceVariant = Color(0xFFDDE5DB),
            onSurface = Color(0xFF7A827A),
            onBackground = Color(0xFF7A827A),
            onSurfaceVariant = Color(0xFF9AA39A),
            outline = Color(0xFFB0B8B0)
        )
        val s = hardenLightScheme(weak)
        assertTrue(contrastRatio(s.onSurface, s.surface) >= 12f)
        assertTrue(contrastRatio(s.onSurfaceVariant, s.surface) >= 7f)
        assertTrue(contrastRatio(s.onSurfaceVariant, s.surfaceVariant) >= 7f)
        assertTrue(contrastRatio(s.outline, s.surface) >= 4.49f)
        assertTrue(contrastRatio(s.primary, s.surface) >= 4.49f)
        assertTrue(contrastRatio(s.onPrimary, s.primary) >= 4.49f)
    }

    @Test
    fun darkSchemesAreUnchangedByTheLightPass() {
        // The dark Bars tier keeps the original 0.38 veil and 0.12 border
        assertEquals(0.38f, glassTierTint(GlassTier.Bars, isDark = true), 0f)
        assertEquals(0.12f, glassBorderAlpha(GlassTier.Bars, isDark = true), 0f)
    }
}
