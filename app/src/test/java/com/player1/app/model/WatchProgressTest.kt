package com.player1.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Date

class WatchProgressTest {
    private fun video(id: String, pos: Long = 0L, dur: Long = 100_000L) = VideoItem(
        id = id, title = id, path = "/a/$id.mp4", extension = "mp4", durationMs = dur, sizeBytes = 1,
        dateAdded = Date(0), lastPositionMs = pos
    )

    @Test
    fun barOnlyBetweenStartThresholdAndNinetyFivePercent() {
        assertEquals(0f, watchProgressFraction(0, 100_000), 0f)
        assertEquals(0f, watchProgressFraction(RESUME_THRESHOLD_MS - 1, 100_000), 0f)
        assertEquals(0.03f, watchProgressFraction(RESUME_THRESHOLD_MS, 100_000), 0.0001f)
        assertEquals(0.5f, watchProgressFraction(50_000, 100_000), 0.0001f)
        assertEquals(0f, watchProgressFraction(95_000, 100_000), 0f)
        assertEquals(0f, watchProgressFraction(50_000, 0), 0f)
    }

    @Test
    fun itemProgressUsesTheRule() {
        assertEquals(0.4f, video("a", 40_000).progress, 0.0001f)
        assertEquals(0f, video("b", 1_000).progress, 0f)
    }

    @Test
    fun positionsApplyToEveryVideoInTheBatch() {
        val list = listOf(video("a"), video("b"), video("c", 30_000))
        val out = list.withPositions(mapOf("a" to 10_000L, "b" to 20_000L, "c" to 0L))
        assertNotNull(out)
        assertEquals(listOf(10_000L, 20_000L, 0L), out!!.map { it.lastPositionMs })
    }

    @Test
    fun unchangedOrUnknownPositionsReturnNull() {
        val list = listOf(video("a", 10_000))
        assertNull(list.withPositions(mapOf("a" to 10_000L)))
        assertNull(list.withPositions(mapOf("zzz" to 5_000L)))
        assertNull(list.withPositions(emptyMap()))
    }

    @Test
    fun reapplyClearsAnIdAbsentFromTheStoredMap() {
        val list = listOf(video("a", 10_000), video("b", 20_000))
        val stored = mapOf("a" to 10_000L)
        val out = list.withPositions(list.associate { it.id to (stored[it.id] ?: 0L) })!!
        assertEquals(listOf(10_000L, 0L), out.map { it.lastPositionMs })
    }

    @Test
    fun untouchedItemsKeepIdentity() {
        val a = video("a")
        val b = video("b", 20_000)
        val out = listOf(a, b).withPositions(mapOf("a" to 9_000L))!!
        assertSame(b, out[1])
    }
}
