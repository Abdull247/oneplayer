package com.player1.app.model

import java.util.Date

/** 0 when there is nothing to show (unknown duration, near the start, or at/after the watched fraction). */
fun watchProgressFraction(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0 || positionMs < RESUME_THRESHOLD_MS) return 0f
    val fraction = positionMs.toFloat() / durationMs.toFloat()
    return if (fraction >= com.player1.app.playback.WATCHED_FRACTION) 0f else fraction
}

/** The list with [positions] (id -> position, 0 = cleared) applied, or null when nothing changed. */
fun List<VideoItem>.withPositions(positions: Map<String, Long>): List<VideoItem>? {
    if (none { v -> positions[v.id].let { it != null && it != v.lastPositionMs } }) return null
    return map { v -> positions[v.id]?.takeIf { it != v.lastPositionMs }?.let { v.copy(lastPositionMs = it) } ?: v }
}

data class VideoItem(
    val id: String,
    val title: String,
    val path: String,
    val extension: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAdded: Date,
    val width: Int? = null,
    val height: Int? = null,
    val lastPositionMs: Long = 0L,
    /** Played to the end or past 95%; resolved from the watched set by the view model. */
    val isWatched: Boolean = false,
    val isLocked: Boolean = false,
    /** Transient item opened from a link or another app: [path] is a Uri string; never in the library, resume data or the vault. */
    val isNetwork: Boolean = false,
    /** Container MIME type from the incoming intent (HLS/DASH hint); null otherwise. */
    val mimeType: String? = null
) {
    val formattedSize: String
        get() {
            if (sizeBytes < 1024) return "$sizeBytes B"
            if (sizeBytes < 1024 * 1024) return String.format(java.util.Locale.getDefault(), "%.1f KB", sizeBytes / 1024.0)
            if (sizeBytes < 1024 * 1024 * 1024) return String.format(java.util.Locale.getDefault(), "%.1f MB", sizeBytes / (1024.0 * 1024.0))
            return String.format(java.util.Locale.getDefault(), "%.2f GB", sizeBytes / (1024.0 * 1024.0 * 1024.0))
        }

    val aspectRatio: Float
        get() {
            val w = width
            val h = height
            if (w != null && h != null && h > 0) {
                return w.toFloat() / h.toFloat()
            }
            return 16f / 9f
        }

    val isLandscape: Boolean
        get() = aspectRatio >= 1.0f

    /** Watch-progress bar fraction: only a position past the start threshold and short of 95% counts. */
    val progress: Float
        get() = watchProgressFraction(lastPositionMs, durationMs)

    val formattedDuration: String
        get() {
            val totalSeconds = durationMs / 1000
            val h = totalSeconds / 3600
            val m = (totalSeconds % 3600) / 60
            val s = totalSeconds % 60
            return if (h > 0) {
                String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", h, m, s)
            } else {
                String.format(java.util.Locale.getDefault(), "%02d:%02d", m, s)
            }
        }
}
