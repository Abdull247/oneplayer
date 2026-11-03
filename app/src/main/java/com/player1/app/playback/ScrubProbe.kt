package com.player1.app.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import java.util.concurrent.atomic.AtomicLong

/**
 * Debug-only (PlayerController creates it only when BuildConfig.DEBUG) logging of scrub latency and of
 * the "frame seen == frame resumed" check. Tag P1Scrub. Delete this file and its few call sites in
 * PlayerController to remove it.
 */
@UnstableApi
internal class ScrubProbe : VideoFrameMetadataListener {
    private companion object { const val TAG = "P1Scrub" }

    // Written on the main thread, read on the playback thread
    private val pendingSeekAtMs = AtomicLong(-1L)
    private val pendingSeekTargetMs = AtomicLong(-1L)
    private val lastScrubPtsUs = AtomicLong(Long.MIN_VALUE)
    private val awaitingFinal = AtomicLong(0L)
    private val awaitingRefine = AtomicLong(0L)
    private val finalTargetMs = AtomicLong(-1L)
    private var scrubSeeks = 0

    fun onBegin(startMs: Long, params: String) {
        scrubSeeks = 0
        lastScrubPtsUs.set(Long.MIN_VALUE)
        pendingSeekAtMs.set(-1L)
        awaitingFinal.set(0L)
        awaitingRefine.set(0L)
        Log.d(TAG, "begin startMs=$startMs $params")
    }

    fun onScrubSeek(targetMs: Long) {
        scrubSeeks++
        pendingSeekTargetMs.set(targetMs)
        pendingSeekAtMs.set(SystemClock.elapsedRealtime())
    }

    fun onEnd(targetMs: Long, finalSeekMs: Long, commit: Boolean) {
        Log.d(TAG, "end commit=$commit targetMs=$targetMs finalSeekMs=$finalSeekMs scrubSeeks=$scrubSeeks " +
            "lastScrubPtsMs=${ptsMs(lastScrubPtsUs.get())}")
        pendingSeekAtMs.set(SystemClock.elapsedRealtime())
        pendingSeekTargetMs.set(finalSeekMs)
        finalTargetMs.set(finalSeekMs)
        awaitingRefine.set(0L)
        awaitingFinal.set(1L)
    }

    fun onRefine(targetMs: Long) {
        pendingSeekTargetMs.set(targetMs)
        pendingSeekAtMs.set(SystemClock.elapsedRealtime())
        awaitingRefine.set(1L)
    }

    private fun ptsMs(us: Long) = if (us == Long.MIN_VALUE) "none" else (us / 1000).toString()

    // Playback thread
    override fun onVideoFrameAboutToBeRendered(
        presentationTimeUs: Long,
        releaseTimeNs: Long,
        format: Format,
        mediaFormat: android.media.MediaFormat?
    ) {
        val sentAt = pendingSeekAtMs.getAndSet(-1L)
        val latency = if (sentAt >= 0) SystemClock.elapsedRealtime() - sentAt else -1L
        if (awaitingFinal.compareAndSet(1L, 0L)) {
            val last = lastScrubPtsUs.get()
            val diff = if (last == Long.MIN_VALUE) "n/a" else ((presentationTimeUs - last) / 1000).toString()
            Log.d(TAG, "final frame ptsMs=${presentationTimeUs / 1000} seekTargetMs=${finalTargetMs.get()} " +
                "lastScrubPtsMs=${ptsMs(last)} diffMs=$diff latencyMs=$latency")
        } else if (awaitingRefine.compareAndSet(1L, 0L)) {
            lastScrubPtsUs.set(presentationTimeUs)
            Log.d(TAG, "refine ptsMs=${presentationTimeUs / 1000} targetMs=${pendingSeekTargetMs.get()} " +
                "diffMs=${presentationTimeUs / 1000 - pendingSeekTargetMs.get()} latencyMs=$latency")
        } else {
            lastScrubPtsUs.set(presentationTimeUs)
            if (latency >= 0) {
                Log.d(TAG, "frame ptsMs=${presentationTimeUs / 1000} targetMs=${pendingSeekTargetMs.get()} latencyMs=$latency")
            }
        }
    }
}
