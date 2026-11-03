package com.player1.app.playback

import java.util.Locale
import kotlin.math.abs

/** Pure scrub helpers (no Android types) so they can be unit tested. */

/** Seeks closer than this to the previous scrub seek are not worth a codec round trip. */
const val SCRUB_MIN_DELTA_MS = 50L

/** Clamps a scrub target to the playable range; an unknown duration only clamps at 0. */
fun clampScrubTarget(positionMs: Long, durationMs: Long): Long =
    if (durationMs > 0) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)

/** True when [targetMs] differs enough from the last dispatched scrub seek ([lastMs] < 0 = none yet). */
fun shouldDispatchScrubSeek(lastMs: Long, targetMs: Long, minDeltaMs: Long = SCRUB_MIN_DELTA_MS): Boolean =
    lastMs < 0 || abs(targetMs - lastMs) >= minDeltaMs

/** A paused-finger refine is only useful while scrubbing, not yet refined, and after at least one scrub seek. */
fun shouldRefineScrub(scrubbing: Boolean, refined: Boolean, lastScrubMs: Long): Boolean =
    scrubbing && !refined && lastScrubMs >= 0

/**
 * The final seek lands EXACT for a tap-like scrub (at most one seek) and when the last scrub seek was
 * already refined to EXACT; otherwise it repeats the scrub's CLOSEST_SYNC so the frame shown is the frame resumed.
 */
fun finalSeekIsExact(commit: Boolean, scrubSeekCount: Int, refined: Boolean): Boolean =
    commit && (scrubSeekCount <= 1 || refined)

/** A scrub commit this close to the duration (or beyond) means "the end", not a position to seek to. */
const val SCRUB_END_SNAP_MS = 500L

/** Within this distance of the end a commit seeks EXACT: a CLOSEST_SYNC snap back to the last keyframe can lose many seconds. */
const val SCRUB_END_EXACT_WINDOW_MS = 10_000L

/** True when a committed scrub target reaches the end window of a known duration. */
fun scrubCommitReachesEnd(commit: Boolean, targetMs: Long, durationMs: Long): Boolean =
    commit && durationMs > 0 && targetMs >= durationMs - SCRUB_END_SNAP_MS

/** True when a commit target is in the final seconds, where the final seek must not snap backwards to a keyframe. */
fun scrubCommitNeedsExactSeek(commit: Boolean, targetMs: Long, durationMs: Long): Boolean =
    commit && durationMs > 0 && targetMs >= durationMs - SCRUB_END_EXACT_WINDOW_MS

/** Signed delta for the scrub pill: "+00:30", "-01:05", "+1:02:03". */
fun formatScrubDelta(deltaMs: Long): String {
    val sign = if (deltaMs < 0) "-" else "+"
    val totalSec = abs(deltaMs) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.ROOT, "%s%d:%02d:%02d", sign, h, m, s)
    else String.format(Locale.ROOT, "%s%02d:%02d", sign, m, s)
}
