package com.player1.app.playback

import android.os.SystemClock
import android.util.Log
import com.player1.app.BuildConfig

/**
 * Debug-only timeline from the tap on a video to its first frame (logcat tag P1Start). Every call is a no-op in release.
 * Main thread only (listener callbacks arrive on the application looper).
 */
internal object StartTrace {
    @PublishedApi
    internal const val TAG = "P1Start"
    @PublishedApi
    internal var t0 = 0L

    // The label is a lambda so a release build never builds the string
    inline fun begin(label: () -> String) {
        if (!BuildConfig.DEBUG) return
        t0 = SystemClock.elapsedRealtime()
        Log.d(TAG, "0 ms: ${label()}")
    }

    inline fun mark(label: () -> String) {
        if (!BuildConfig.DEBUG || t0 == 0L) return
        Log.d(TAG, "${SystemClock.elapsedRealtime() - t0} ms: ${label()}")
    }

    /** The last mark of a timeline: later events (seeks, rebuffers) are not part of the start. */
    inline fun end(label: () -> String) {
        mark(label)
        t0 = 0L
    }
}
