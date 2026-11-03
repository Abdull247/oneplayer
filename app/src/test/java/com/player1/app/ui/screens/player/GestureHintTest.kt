package com.player1.app.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureHintTest {
    private fun show(shown: Boolean = false, gestures: Boolean = true, init: Boolean = true, pip: Boolean = false, dialog: Boolean = false) =
        shouldShowGestureHint(shown, gestures, init, pip, dialog)

    @Test fun showsOnTheFirstPlay() = assertTrue(show())

    @Test fun neverAgainOnceDismissed() = assertFalse(show(shown = true))

    @Test fun waitsForAReadyPlainScreen() {
        assertFalse(show(init = false))
        assertFalse(show(pip = true))
        assertFalse(show(dialog = true))
    }

    @Test fun nothingToExplainWithGesturesOff() = assertFalse(show(gestures = false))

    @Test fun labelsUseTheSeekSeconds() {
        val l = gestureHintLabels(5, 30)
        assertEquals("Double-tap: back 5s", l.doubleTapBack)
        assertEquals("Double-tap: forward 30s", l.doubleTapForward)
    }
}
