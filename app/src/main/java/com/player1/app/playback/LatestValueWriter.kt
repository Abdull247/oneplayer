package com.player1.app.playback

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hands integer values to a single background thread, latest value wins: a burst of [submit] calls turns into at most
 * one [write] per queue turn with the newest value, in order. Keeps binder calls (AudioManager, AudioEffect) off the UI thread.
 */
class LatestValueWriter(private val executor: Executor, private val write: (Int) -> Unit) {
    private val pending = AtomicInteger(NONE)

    fun submit(value: Int) {
        pending.set(value)
        executor.execute {
            val v = pending.getAndSet(NONE)
            if (v != NONE) write(v)
        }
    }

    /** True while a value was submitted and not yet written. */
    fun hasPending(): Boolean = pending.get() != NONE

    companion object {
        private const val NONE = Int.MIN_VALUE

        /** Shared by the volume paths so their calls keep one order. */
        val audioExecutor: Executor by lazy {
            Executors.newSingleThreadExecutor { Thread(it, "p1-audio-calls").apply { isDaemon = true } }
        }
    }
}
