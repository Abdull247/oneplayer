package com.player1.app.ui.screens.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.player1.app.ui.icons.P1Icons

/**
 * Volume / brightness / seek pill shown over the video. Written by the gesture layer and the
 * seek bar, read by [GestureIndicator]. Created once in PlayerScreen.
 */
@Stable
internal class GestureIndicatorState {
    var gestureType by mutableStateOf<GestureKind?>(null)
    var text by mutableStateOf("")
    var icon by mutableStateOf<ImageVector>(P1Icons.Brightness6)
    var progress by mutableStateOf(0f)
    // Level bar of the volume / brightness pill; boostStart is where the boost tint begins (1 = no boost zone)
    var showBar by mutableStateOf(false)
    var boostStart by mutableStateOf(1f)
    var visible by mutableStateOf(false)
    var seekDeltaText by mutableStateOf("")
}

/** Picture fit modes for the one aspect control; each maps to a PlayerView resize mode. Remembered per session only. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal enum class AspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL),
    CROP("Crop", androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]
}

/** Scrub state shared by the swipe gesture and the seek bar. Created once in PlayerScreen. */
@Stable
internal class SeekState {
    var isSeeking by mutableStateOf(false)
    var seekValue by mutableStateOf(0L)
    var seekStartPosition by mutableStateOf(0L)
}

/** What a swipe on the video does, fixed when the swipe starts. [Ignored]: nothing (a 2x hold, or nothing to scrub). */
internal enum class GestureKind { Volume, Brightness, Seek, Ignored }

/** The dialogs the player screen can show (one at a time). */
internal enum class PlayerDialog { Resume, Subtitle, Speed, Audio, Decoder, SleepTimer }
