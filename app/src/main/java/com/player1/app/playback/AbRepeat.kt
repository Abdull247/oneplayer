package com.player1.app.playback

/** B must sit at least this far after A, otherwise the tap restarts the loop at the new point. */
const val AB_MIN_GAP_MS = 1000L

/** The poll fallback only pulls a position back that is this close past B (a seek far beyond B leaves the loop). */
const val AB_POLL_WINDOW_MS = 1500L

/**
 * A-B repeat points of the current video. -1 = not set. One long-press on the seek bar calls [advance]:
 * sets A, then B, then clears. Pure, so the sequence is unit-tested.
 */
data class AbRepeat(val aMs: Long = -1L, val bMs: Long = -1L) {
    val hasA: Boolean get() = aMs >= 0L
    val isActive: Boolean get() = aMs >= 0L && bMs > aMs

    fun advance(positionMs: Long): AbRepeat {
        val pos = positionMs.coerceAtLeast(0L)
        return when {
            isActive -> AbRepeat()
            !hasA -> AbRepeat(aMs = pos)
            pos - aMs >= AB_MIN_GAP_MS -> AbRepeat(aMs = aMs, bMs = pos)
            else -> AbRepeat(aMs = pos)
        }
    }

    /** Where to jump when [positionMs] reached or just passed B; null when nothing should happen. */
    fun loopTarget(positionMs: Long): Long? =
        if (isActive && positionMs >= bMs && positionMs < bMs + AB_POLL_WINDOW_MS) aMs else null
}
