package com.player1.app.security

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {
    private fun failTimes(n: Int, now: Long = 1_000L): LockoutState {
        var s = LockoutState()
        repeat(n) { s = LockoutPolicy.onFailure(s, now) }
        return s
    }

    @Test
    fun noLockoutForFirstFourFailures() {
        for (n in 1..4) {
            assertEquals(0L, LockoutPolicy.remainingMs(failTimes(n), 1_000L))
        }
    }

    @Test
    fun fifthFailureLocksForThirtySeconds() {
        val s = failTimes(5)
        assertEquals(30_000L, LockoutPolicy.remainingMs(s, 1_000L))
        assertEquals(31_000L, s.lockedUntilMs)
    }

    @Test
    fun lockoutDoublesPerFailure() {
        assertEquals(30_000L, LockoutPolicy.lockoutDurationMs(5))
        assertEquals(60_000L, LockoutPolicy.lockoutDurationMs(6))
        assertEquals(120_000L, LockoutPolicy.lockoutDurationMs(7))
        assertEquals(240_000L, LockoutPolicy.lockoutDurationMs(8))
        assertEquals(480_000L, LockoutPolicy.lockoutDurationMs(9))
    }

    @Test
    fun lockoutIsCappedAtTenMinutes() {
        assertEquals(600_000L, LockoutPolicy.lockoutDurationMs(10))
        assertEquals(600_000L, LockoutPolicy.lockoutDurationMs(50))
        assertEquals(600_000L, LockoutPolicy.lockoutDurationMs(10_000))
    }

    @Test
    fun remainingCountsDownAndEnds() {
        val s = failTimes(5)
        assertEquals(10_000L, LockoutPolicy.remainingMs(s, 21_000L))
        assertEquals(0L, LockoutPolicy.remainingMs(s, 31_000L))
        assertEquals(0L, LockoutPolicy.remainingMs(s, 99_000L))
    }

    @Test
    fun clockMovedBackwardsIsClamped() {
        val s = failTimes(5, now = 1_000_000L)
        assertEquals(30_000L, LockoutPolicy.remainingMs(s, 0L))
    }

    @Test
    fun successResetsState() {
        assertEquals(LockoutState(), LockoutPolicy.onSuccess())
    }

    @Test
    fun formatsRemainingTime() {
        assertEquals("0:30", LockoutPolicy.formatRemaining(30_000L))
        assertEquals("0:01", LockoutPolicy.formatRemaining(1L))
        assertEquals("10:00", LockoutPolicy.formatRemaining(600_000L))
        assertEquals("0:00", LockoutPolicy.formatRemaining(0L))
    }
}
