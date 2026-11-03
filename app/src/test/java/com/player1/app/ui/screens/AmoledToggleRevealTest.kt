package com.player1.app.ui.screens

import com.player1.app.model.ThemeModeOption
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmoledToggleRevealTest {
    @Test
    fun darkModeReveals() {
        assertTrue(amoledToggleReveals(ThemeModeOption.DARK, systemDark = false))
        assertTrue(amoledToggleReveals(ThemeModeOption.DARK, systemDark = true))
    }

    @Test
    fun lightModeAppliesInstantly() {
        assertFalse(amoledToggleReveals(ThemeModeOption.LIGHT, systemDark = false))
        assertFalse(amoledToggleReveals(ThemeModeOption.LIGHT, systemDark = true))
    }

    @Test
    fun systemModeFollowsSystem() {
        assertTrue(amoledToggleReveals(ThemeModeOption.SYSTEM, systemDark = true))
        assertFalse(amoledToggleReveals(ThemeModeOption.SYSTEM, systemDark = false))
    }
}
