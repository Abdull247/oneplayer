package com.player1.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SpeedPresetTest {
    @Test fun presetsAreTheNineExpected() {
        assertEquals(listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f), SPEED_PRESETS)
        assertFalse(1.75f in SPEED_PRESETS)
        assertFalse(2.5f in SPEED_PRESETS)
    }

    @Test fun presetsMapToThemselves() {
        SPEED_PRESETS.forEach { assertEquals(it, snapSpeedPreset(it), 0f) }
    }

    @Test fun removedPresetsMapToTheNearestOne() {
        assertEquals(1.5f, snapSpeedPreset(1.75f), 0f)
        assertEquals(2.0f, snapSpeedPreset(2.5f), 0f)
    }

    @Test fun arbitraryAndOutOfRangeValuesAreClamped() {
        assertEquals(1.0f, snapSpeedPreset(1.1f), 0f)
        assertEquals(3.0f, snapSpeedPreset(2.8f), 0f)
        assertEquals(0.25f, snapSpeedPreset(0.1f), 0f)
        assertEquals(4.0f, snapSpeedPreset(8f), 0f)
    }
}
