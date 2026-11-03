package com.player1.app.playback

import androidx.media3.common.VideoSize
import com.player1.app.model.VideoItem

/** Everything the player UI needs to draw, published at most every 500 ms while playing. */
data class PlaybackState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isReady: Boolean = false,
    val videoSize: VideoSize = VideoSize.UNKNOWN,
    val currentVideo: VideoItem? = null,
    val tracksVersion: Int = 0,
    val sleepRemainingMs: Long = 0L,
    /** Short user-facing text when playback failed; the UI offers Retry. Null while playing normally. */
    val errorMessage: String? = null,
    /** A-B repeat points (-1 = not set); the seek bar draws markers for them. */
    val abAMs: Long = -1L,
    val abBMs: Long = -1L,
    /** False for live / unknown-length / non-seekable items: jumps and skip buttons are disabled. durationMs is never negative. */
    val canSeek: Boolean = false,
    /** The playing video track is PQ, HLG or Dolby Vision (drives the "Original" HDR look's brightness lift). */
    val isHdr: Boolean = false,
    /** Audio file attached to the current video (null = none); drives the audio dialog. */
    val externalAudio: ExternalAudio? = null
)

sealed interface PlaybackEvent {
    /** Playback finished and there is nothing to advance to (or back-to-list is on): leave the player. */
    data class Ended(val backToList: Boolean) : PlaybackEvent

    data object SleepExpired : PlaybackEvent

    /** Legacy embedded:g_t subtitle ids were rewritten to stable keys: the UI should store them. */
    data class SubtitleIdsMigrated(val videoId: String, val selectedTrackIds: List<String>) : PlaybackEvent
}
