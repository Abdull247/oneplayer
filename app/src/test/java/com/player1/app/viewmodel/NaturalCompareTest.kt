package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalCompareTest {
    @Test fun numericRunsCompareByValue() {
        assertTrue(naturalCompare("ep2", "ep10") < 0)
        assertTrue(naturalCompare("ep10", "ep2") > 0)
    }

    @Test fun caseInsensitive() {
        assertEquals(0, naturalCompare("Episode 1", "episode 1"))
        assertTrue(naturalCompare("abc", "ABD") < 0)
    }

    @Test fun leadingZerosIgnored() {
        assertEquals(0, naturalCompare("ep007", "ep7"))
        assertTrue(naturalCompare("ep02", "ep10") < 0)
        assertEquals(0, naturalCompare("000", "0"))
    }

    @Test fun pureText() {
        assertTrue(naturalCompare("apple", "banana") < 0)
        assertTrue(naturalCompare("ab", "abc") < 0)
        assertEquals(0, naturalCompare("same", "same"))
    }

    @Test fun emptyStrings() {
        assertEquals(0, naturalCompare("", ""))
        assertTrue(naturalCompare("", "a") < 0)
        assertTrue(naturalCompare("a", "") > 0)
    }

    @Test fun longDigitRunsBeyondLong() {
        val small = "x" + "9".repeat(25)
        val big = "x" + "1" + "0".repeat(25)
        assertTrue(naturalCompare(small, big) < 0)
        assertTrue(naturalCompare("x" + "1".repeat(30) + "2", "x" + "1".repeat(30) + "3") < 0)
    }

    @Test fun mixedSegments() {
        assertTrue(naturalCompare("s1e2", "s1e10") < 0)
        assertTrue(naturalCompare("s2e1", "s10e1") < 0)
    }
}
