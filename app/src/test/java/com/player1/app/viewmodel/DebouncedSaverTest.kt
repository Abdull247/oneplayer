package com.player1.app.viewmodel

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DebouncedSaverTest {

    @Test
    fun aBurstSavesOnlyTheLastValueAfterTheDelay() = runBlocking {
        val saved = mutableListOf<Int>()
        val saver = DebouncedSaver<Int>(this, 150L) { saved.add(it) }
        saver.submit(1)
        delay(30)
        saver.submit(2)
        delay(30)
        saver.submit(3)
        delay(60)
        assertEquals(emptyList<Int>(), saved)
        delay(300)
        assertEquals(listOf(3), saved)
    }

    @Test
    fun flushSavesAPendingValueOnceAndNothingElse() = runBlocking {
        val saved = mutableListOf<Int>()
        val saver = DebouncedSaver<Int>(this, 100L) { saved.add(it) }
        saver.flush()
        assertEquals(emptyList<Int>(), saved)
        saver.submit(7)
        saver.flush()
        assertEquals(listOf(7), saved)
        delay(300)
        assertEquals(listOf(7), saved)
    }
}
