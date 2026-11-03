package com.player1.app.security

/** Persisted brute-force state: consecutive failures and the wall-clock time the lockout ends. */
data class LockoutState(val failures: Int = 0, val lockedUntilMs: Long = 0L)

/** Pure lockout maths: 5 free attempts, then 30 s, doubling per further failure, capped at 10 min. */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5
    const val BASE_LOCKOUT_MS = 30_000L
    const val MAX_LOCKOUT_MS = 10 * 60_000L

    /** Lockout length applied by the [failures]-th consecutive failure (0 while attempts remain). */
    fun lockoutDurationMs(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0L
        val doublings = failures - FREE_ATTEMPTS
        if (doublings >= 5) return MAX_LOCKOUT_MS // 30 s * 2^5 = 960 s exceeds the cap
        return minOf(BASE_LOCKOUT_MS shl doublings, MAX_LOCKOUT_MS)
    }

    fun onFailure(state: LockoutState, nowMs: Long): LockoutState {
        val failures = state.failures + 1
        val duration = lockoutDurationMs(failures)
        return LockoutState(failures, if (duration > 0) nowMs + duration else state.lockedUntilMs)
    }

    /** Milliseconds left on the lockout. A stored end time further away than the policy allows (clock moved back) is clamped. */
    fun remainingMs(state: LockoutState, nowMs: Long): Long {
        val remaining = state.lockedUntilMs - nowMs
        if (remaining <= 0L) return 0L
        return minOf(remaining, lockoutDurationMs(state.failures))
    }

    fun onSuccess(): LockoutState = LockoutState()

    /** "0:30" style text for the lockout countdown. */
    fun formatRemaining(remainingMs: Long): String {
        val totalSec = (remainingMs.coerceAtLeast(0L) + 999) / 1000
        return "%d:%02d".format(java.util.Locale.getDefault(), totalSec / 60, totalSec % 60)
    }
}
