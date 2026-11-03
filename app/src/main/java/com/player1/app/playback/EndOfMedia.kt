package com.player1.app.playback

import androidx.media3.common.PlaybackException

enum class EndAction { LOOP_AB, BACK_TO_LIST, ADVANCE }

/** What to do when the current video reaches its end. */
fun decideEndAction(abRepeatActive: Boolean, backToList: Boolean): EndAction = when {
    abRepeatActive -> EndAction.LOOP_AB
    backToList -> EndAction.BACK_TO_LIST
    else -> EndAction.ADVANCE
}

/** A container/IO parse error this close to the end of a local file is a corrupt tail, not a failed video. */
const val CORRUPT_TAIL_WINDOW_MS = 30_000L

/**
 * True when a playback error should be handled as the end of the video: a container/IO error (never a decoder
 * or network error) on a local source, after playback had been READY, with the position inside the last
 * [CORRUPT_TAIL_WINDOW_MS] of a known duration. Some MKVs carry junk after their last valid cluster.
 */
fun shouldTreatErrorAsEnd(errorCode: Int, isLocal: Boolean, positionMs: Long, durationMs: Long, wasReady: Boolean): Boolean {
    if (!isLocal || !wasReady || durationMs <= 0 || positionMs < 0) return false
    val containerOrIo = errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
    return containerOrIo && positionMs >= durationMs - CORRUPT_TAIL_WINDOW_MS
}

/** In the PiP window the library must not be shown: the leave-the-player navigation waits until PiP is left. */
fun shouldDeferEndNavigation(inPip: Boolean): Boolean = inPip

/** The deferred navigation runs once a pending end exists and the window is no longer in PiP. */
fun shouldRunDeferredEndNavigation(pending: Boolean, inPip: Boolean): Boolean = pending && !inPip

/**
 * The auto-advance runs posted, after the player's end callback has returned (it may rebuild the player). It
 * only goes ahead when nothing changed in between: the controller is alive, the same video is current, and the
 * user has not already opened something else.
 */
fun shouldAdvanceAfterEnd(released: Boolean, endedVideoId: String?, currentVideoId: String?, opening: Boolean): Boolean =
    !released && !opening && endedVideoId != null && endedVideoId == currentVideoId

/** The position of a video that played to its end was cleared on purpose; saving it again would undo that. */
fun shouldPersistPosition(playbackEnded: Boolean, offerPending: Boolean, opening: Boolean): Boolean =
    !playbackEnded && !offerPending && !opening

/** How far past the video's own duration an attached audio file may play before the video counts as ended. */
const val EXTERNAL_AUDIO_OVERRUN_MS = 500L

/**
 * An attached audio file longer than the video keeps the merged player running after the video's last frame
 * (the position passes the duration and no end callback comes). True when that has happened.
 */
fun externalAudioOutlastsVideo(hasExternalAudio: Boolean, positionMs: Long, durationMs: Long, endHandled: Boolean): Boolean =
    hasExternalAudio && !endHandled && durationMs > 0 && positionMs > durationMs + EXTERNAL_AUDIO_OVERRUN_MS
