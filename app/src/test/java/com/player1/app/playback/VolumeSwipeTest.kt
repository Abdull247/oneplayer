package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque
import java.util.concurrent.Executor

class VolumeSwipeTest {

    @Test
    fun streamIsWrittenOnlyWhenTheStepChanges() {
        assertFalse(streamWriteNeeded(7, 7))
        assertTrue(streamWriteNeeded(7, 8))
    }

    @Test
    fun aSwipeOverOneStepWritesOnce() {
        var known = 7
        var writes = 0
        for (i in 0..40) {
            val split = splitVolumeLevel(7f / 15 + i * 0.0005f, 15, true)
            if (streamWriteNeeded(known, split.stream)) {
                known = split.stream
                writes++
            }
        }
        assertTrue("writes=$writes", writes <= 1)
    }

    @Test
    fun boostIsRoundedToWholePercent() {
        assertEquals(VolumeSplit(15, 123), splitVolumeLevel(1.2312f, 15, true))
        assertEquals(VolumeSplit(15, 123), splitVolumeLevel(1.2349f, 15, true))
        assertEquals(boostGainMillibels(123), boostGainMillibels(123))
    }

    @Test
    fun pillPercentIsWholeNumber() {
        assertEquals(47, volumePercentOf(0.4666f))
        assertEquals(47, volumePercentOf(0.4699f))
        assertEquals(150, volumePercentOf(1.5f))
    }

    @Test
    fun ownEchoDoesNotDropTheBoostButAnOutsideChangeDoes() {
        assertFalse(externalVolumeDropsBoost(13, 15, 120, 100L))
        assertTrue(externalVolumeDropsBoost(13, 15, 120, 5_000L))
        assertFalse(externalVolumeDropsBoost(15, 15, 120, 5_000L))
        assertFalse(externalVolumeDropsBoost(10, 15, 100, 5_000L))
    }

    @Test
    fun burstOfSubmitsWritesOnlyTheLatest() {
        val queue = ArrayDeque<Runnable>()
        val written = mutableListOf<Int>()
        val w = LatestValueWriter(Executor { queue.add(it) }) { written.add(it) }
        w.submit(1); w.submit(2); w.submit(3)
        assertTrue(w.hasPending())
        while (queue.isNotEmpty()) queue.poll().run()
        assertEquals(listOf(3), written)
        assertFalse(w.hasPending())
        w.submit(4)
        queue.poll().run()
        assertEquals(listOf(3, 4), written)
    }
}
