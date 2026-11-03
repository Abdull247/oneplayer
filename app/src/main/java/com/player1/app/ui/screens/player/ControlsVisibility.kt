package com.player1.app.ui.screens.player

/**
 * Whether the auto-hide countdown for the player controls should be running. It runs only while the
 * controls are up and the video plays with nothing else holding them: no open menu, no dialog or panel
 * (or one about to open), no scrub in progress. Closing the menu, panel or dialog makes this true again,
 * so the countdown restarts without each popup having to remember to do it.
 */
internal fun shouldAutoHideControls(
    controlsVisible: Boolean,
    isPlaying: Boolean,
    menuOpen: Boolean,
    dialogOpen: Boolean,
    isScrubbing: Boolean
): Boolean = controlsVisible && isPlaying && !menuOpen && !dialogOpen && !isScrubbing
