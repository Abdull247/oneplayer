package com.player1.app.playback

/**
 * Target of a relative jump (double-tap, skip buttons), or null when there is nothing to seek in: the
 * duration is unknown (live, RTSP, progressive without length: <= 0 or C.TIME_UNSET) or the item is not
 * seekable. Never throws, unlike coerceIn with a negative upper bound.
 */
fun relativeSeekTarget(basePositionMs: Long, deltaMs: Long, durationMs: Long, seekable: Boolean): Long? {
    if (!seekable || durationMs <= 0L) return null
    return (basePositionMs + deltaMs).coerceIn(0L, durationMs)
}
