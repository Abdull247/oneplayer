package com.player1.app.playback

import android.util.Log
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.player1.app.BuildConfig

/**
 * Debug only (`adb logcat -s P1Perf`): dropped frames and audio underruns reported by ExoPlayer, and the main-thread
 * time spent per gesture move. Does nothing in release builds.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object PerfProbe {
    private const val TAG = "P1Perf"
    private var moves = 0
    private var totalNs = 0L
    private var maxNs = 0L

    val analytics: AnalyticsListener = object : AnalyticsListener {
        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            Log.d(TAG, "dropped $droppedFrames frames in $elapsedMs ms")
        }

        override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
            Log.d(TAG, "audio underrun bufferMs=$bufferSizeMs sinceFeed=$elapsedSinceLastFeedMs")
        }
    }

    inline fun timed(block: () -> Unit) {
        if (!BuildConfig.DEBUG) {
            block()
            return
        }
        val t = System.nanoTime()
        block()
        record(System.nanoTime() - t)
    }

    fun record(ns: Long) {
        moves++
        totalNs += ns
        if (ns > maxNs) maxNs = ns
    }

    /** Logs and resets the per-move numbers together with the decoder counters. */
    fun report(label: String, exo: ExoPlayer?) {
        if (!BuildConfig.DEBUG) return
        val c = exo?.videoDecoderCounters
        c?.ensureUpdated()
        Log.d(
            TAG,
            "$label moves=$moves avg=${if (moves > 0) totalNs / moves / 1000 else 0}us max=${maxNs / 1000}us " +
                "dropped=${c?.droppedBufferCount} maxConsecutive=${c?.maxConsecutiveDroppedBufferCount} rendered=${c?.renderedOutputBufferCount}"
        )
        moves = 0
        totalNs = 0
        maxNs = 0
    }
}
