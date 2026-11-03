package com.player1.app.playback

import com.player1.app.model.PlayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeBoostTest {

    @Test
    fun gainIsZeroUpToHundredAndLinearToNinePointFiveDb() {
        assertEquals(0, boostGainMillibels(0))
        assertEquals(0, boostGainMillibels(100))
        assertEquals(475, boostGainMillibels(125))
        assertEquals(950, boostGainMillibels(150))
        assertEquals(950, boostGainMillibels(400))
    }

    @Test
    fun splitAboveOneKeepsStreamAtMaxAndBoosts() {
        assertEquals(VolumeSplit(15, 130), splitVolumeLevel(1.3f, 15, true))
        assertEquals(VolumeSplit(15, 150), splitVolumeLevel(2f, 15, true))
    }

    @Test
    fun splitWithBoostOffCapsAtHundred() {
        assertEquals(VolumeSplit(15, 100), splitVolumeLevel(1.4f, 15, false))
        assertEquals(VolumeSplit(0, 100), splitVolumeLevel(-1f, 15, false))
    }

    @Test
    fun splitBelowOneIsAStreamStep() {
        assertEquals(VolumeSplit(8, 100), splitVolumeLevel(0.5f, 15, true))
    }

    @Test
    fun levelReadsBoostOnlyAtMaxStream() {
        assertEquals(1.2f, volumeLevelOf(15, 15, 120, true), 0.001f)
        assertEquals(1f, volumeLevelOf(15, 15, 120, false), 0.001f)
        assertEquals(0.4f, volumeLevelOf(6, 15, 150, true), 0.001f)
    }

    @Test
    fun keysStepStreamThenBoostAndBackDownBoostFirst() {
        assertEquals(1f, stepVolumeLevel(14, 15, 100, true, up = true), 0.001f)
        assertEquals(1.1f, stepVolumeLevel(15, 15, 100, true, up = true), 0.001f)
        assertEquals(1.5f, stepVolumeLevel(15, 15, 150, true, up = true), 0.001f)
        assertEquals(1f, stepVolumeLevel(15, 15, 100, false, up = true), 0.001f)
        assertEquals(1f, stepVolumeLevel(15, 15, 110, true, up = false), 0.001f)
        assertEquals(14f / 15f, stepVolumeLevel(15, 15, 100, true, up = false), 0.001f)
        assertEquals(0f, stepVolumeLevel(0, 15, 100, true, up = false), 0.001f)
    }

    @Test
    fun volumeBoostDefaultsOn() {
        assertTrue(PlayerSettings().volumeBoost)
    }
}
