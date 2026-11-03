package com.player1.app.ui.screens.player

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOrientationTest {
    @Test fun lockedLandscapeVideoUsesSensorLandscape() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, resolvePlayerOrientation(true, true, false))
    }

    @Test fun lockedPortraitVideoUsesPortrait() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, resolvePlayerOrientation(true, false, false))
    }

    @Test fun lockedUnknownShapeLeavesOrientationAlone() {
        assertNull(resolvePlayerOrientation(true, null, false))
    }

    @Test fun unlockedFollowsSensorWhateverTheShape() {
        for (shape in listOf(true, false, null)) {
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, resolvePlayerOrientation(false, shape, false))
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, resolvePlayerOrientation(false, shape, true))
        }
    }

    @Test fun lockedAtCurrentKeepsCurrentOrientation() {
        for (shape in listOf(true, false, null)) {
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, resolvePlayerOrientation(true, shape, true))
        }
    }

    @Test fun shapeFromSize() {
        assertEquals(true, videoShapeLandscape(1920, 1080))
        assertEquals(false, videoShapeLandscape(1080, 1920))
        assertEquals(true, videoShapeLandscape(1080, 1080))
        assertNull(videoShapeLandscape(0, 0))
    }

    @Test fun shapeHonoursRotationAndPixelRatio() {
        assertEquals(false, videoShapeLandscape(1920, 1080, rotationDegrees = 90))
        assertEquals(true, videoShapeLandscape(1080, 1920, rotationDegrees = 270))
        assertEquals(true, videoShapeLandscape(1080, 1920, rotationDegrees = 180).let { !it!! })
        assertEquals(true, videoShapeLandscape(720, 720, pixelRatio = 1.5f))
    }

    @Test fun defaultsLockedWithRotationButtonOn() {
        val s = com.player1.app.model.PlayerSettings()
        assertTrue(s.rotationLocked)
        assertTrue("rotation_lock" in s.visibleNavButtons)
        assertEquals(listOf("prev", "next", "rotation_lock"), com.player1.app.model.parseNavButtons("prev,next,rotation_lock"))
    }

    @Test fun menuItemOnlyWhenButtonDisabled() {
        assertFalse(showRotationLockInMenu(listOf("prev", "next", "rotation_lock")))
        assertTrue(showRotationLockInMenu(listOf("prev", "next")))
    }
}
