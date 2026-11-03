package com.player1.app.service

/** Frame used for a library thumbnail until the thumbnails are refreshed: 1 s in avoids black intro frames. */
const val DefaultThumbnailTimeUs = 1_000_000L

/**
 * Where in the video the library thumbnail is taken, in microseconds. Epoch 0 (never refreshed) or an unknown duration
 * keeps the original 1 s so existing caches stay valid; later epochs pick a seeded point 10% to 55% into the video, a
 * different one per (video, epoch).
 */
fun thumbnailFrameTimeUs(videoId: String, refreshEpoch: Int, durationMs: Long): Long {
    if (refreshEpoch <= 0 || durationMs <= 0L) return DefaultThumbnailTimeUs
    val fraction = 0.10 + 0.45 * pseudoRandomUnit(videoId, refreshEpoch)
    return (durationMs * 1000.0 * fraction).toLong()
}

/** Deterministic value in [0, 1) from a video id and an epoch (a mixed string hash, no Random state). */
fun pseudoRandomUnit(videoId: String, epoch: Int): Double {
    var h = 1125899906842597L
    for (c in videoId) h = 31L * h + c.code
    h = 31L * h + epoch
    // splitmix64 finaliser
    h = (h xor (h ushr 30)) * -4658895280553007687L
    h = (h xor (h ushr 27)) * -7723592293110705685L
    h = h xor (h ushr 31)
    return (h ushr 11).toDouble() / (1L shl 53).toDouble()
}
