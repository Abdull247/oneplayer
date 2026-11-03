package com.player1.app.ui.screens.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlsVisibilityTest {
    private fun hide(
        visible: Boolean = true, playing: Boolean = true, menu: Boolean = false,
        dialog: Boolean = false, scrub: Boolean = false
    ) = shouldAutoHideControls(visible, playing, menu, dialog, scrub)

    @Test fun playingWithControlsUpCountsDown() = assertTrue(hide())
    @Test fun hiddenControlsNeedNoCountdown() = assertFalse(hide(visible = false))
    @Test fun pausedKeepsControls() = assertFalse(hide(playing = false))
    @Test fun openMenuHolds() = assertFalse(hide(menu = true))
    @Test fun openPanelOrDialogHolds() = assertFalse(hide(dialog = true))
    @Test fun scrubHolds() = assertFalse(hide(scrub = true))
    @Test fun closingThePanelResumesTheCountdown() {
        assertFalse(hide(dialog = true))
        assertTrue(hide(dialog = false))
    }
}
