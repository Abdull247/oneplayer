package com.player1.app.ui.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticPatternsTest {
    @Test
    fun everyKindHasConsistentWaveform() {
        for (kind in HapticKind.entries) {
            val spec = HapticPatterns.spec(kind)
            assertEquals(kind.name, spec.timings.size, spec.amplitudes.size)
            assertTrue(kind.name, spec.timings.all { it >= 0 })
            assertTrue(kind.name, spec.amplitudes.all { it in 0..255 })
            assertTrue(kind.name, spec.amplitudes.any { it > 0 })
        }
    }

    @Test
    fun kindsFeelDistinct() {
        val feels = HapticKind.entries.map {
            val s = HapticPatterns.spec(it)
            Triple(s.predefined, s.timings, s.amplitudes)
        }
        assertEquals(feels.size, feels.toSet().size)
    }

    @Test
    fun tickIsLighterThanTap() {
        assertTrue(HapticPatterns.spec(HapticKind.Tick).amplitudes.max() < HapticPatterns.spec(HapticKind.Tap).amplitudes.max())
    }

    @Test
    fun legacyPulseUsesOnTimeOnly() {
        assertEquals(10L + 18L, HapticPatterns.onTimeMs(HapticPatterns.spec(HapticKind.ToggleOn)))
        assertEquals(10L, HapticPatterns.onTimeMs(HapticPatterns.spec(HapticKind.Tick)))
    }
}
