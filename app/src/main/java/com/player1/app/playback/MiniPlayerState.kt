package com.player1.app.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the in-app mini player is up and in which corner. Lives in [PlaybackHolder] (app scope), so it survives
 * navigation and rotation; it holds no view or activity. The video itself stays in [PlayerController].
 */
class MiniPlayerState {
    private val _active = MutableStateFlow(false)
    /** True from "Mini player" in the full player until close, expand, or the controller being released. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _corner = MutableStateFlow(MiniCorner.BottomRight)
    val corner: StateFlow<MiniCorner> = _corner.asStateFlow()

    fun enter() {
        _active.value = true
    }

    fun leave() {
        _active.value = false
    }

    fun setCorner(corner: MiniCorner) {
        _corner.value = corner
    }
}
