package com.player1.app.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Persists the newest value [delayMs] after the last [submit]: a slider drag turns into one save instead of one per move.
 * Main thread only. [flush] saves a pending value at once (view model teardown).
 */
class DebouncedSaver<T>(
    private val scope: CoroutineScope,
    private val delayMs: Long,
    private val save: (T) -> Unit
) {
    private var job: Job? = null
    private var pending: T? = null
    private var hasPending = false

    fun submit(value: T) {
        pending = value
        hasPending = true
        job?.cancel()
        job = scope.launch {
            delay(delayMs)
            saveNow()
        }
    }

    fun flush() {
        job?.cancel()
        saveNow()
    }

    private fun saveNow() {
        if (!hasPending) return
        @Suppress("UNCHECKED_CAST")
        val v = pending as T
        hasPending = false
        pending = null
        save(v)
    }
}
