package com.player1.app.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadAheadBufferTest {
    /** A fake upstream over [data] that counts its read calls. */
    private class Source(val data: ByteArray) {
        var pos = 0
        var calls = 0
        fun read(b: ByteArray, o: Int, l: Int): Int {
            calls++
            if (pos >= data.size) return -1
            val n = minOf(l, data.size - pos)
            System.arraycopy(data, pos, b, o, n)
            pos += n
            return n
        }
    }

    private fun bytes(n: Int) = ByteArray(n) { (it % 251).toByte() }

    @Test fun smallReadsShareOneUpstreamRead() {
        val src = Source(bytes(1000))
        val buf = ReadAheadBuffer(256, src::read)
        val out = ByteArray(1000)
        var got = 0
        val one = ByteArray(1)
        while (got < 200) {
            assertEquals(1, buf.read(one, 0, 1))
            out[got++] = one[0]
        }
        assertEquals(1, src.calls)
        assertArrayEquals(bytes(1000).copyOf(200), out.copyOf(200))
    }

    @Test fun contentIsIdenticalAcrossRefills() {
        val data = bytes(1000)
        val buf = ReadAheadBuffer(64, Source(data)::read)
        val out = java.io.ByteArrayOutputStream()
        val tmp = ByteArray(7)
        while (true) {
            val n = buf.read(tmp, 0, tmp.size)
            if (n < 0) break
            out.write(tmp, 0, n)
        }
        assertArrayEquals(data, out.toByteArray())
    }

    @Test fun largeReadBypassesTheBuffer() {
        val src = Source(bytes(1000))
        val buf = ReadAheadBuffer(64, src::read)
        val out = ByteArray(500)
        assertEquals(500, buf.read(out, 0, 500))
        assertArrayEquals(bytes(1000).copyOf(500), out)
        assertEquals(1, src.calls)
    }

    @Test fun endOfInputIsReportedAndZeroLengthReadsNothing() {
        val src = Source(bytes(3))
        val buf = ReadAheadBuffer(64, src::read)
        assertEquals(0, buf.read(ByteArray(1), 0, 0))
        assertEquals(3, buf.read(ByteArray(8), 0, 8))
        assertEquals(-1, buf.read(ByteArray(8), 0, 8))
    }

    @Test fun resetDropsBufferedBytes() {
        val src = Source(bytes(1000))
        val buf = ReadAheadBuffer(64, src::read)
        buf.read(ByteArray(1), 0, 1)
        buf.reset()
        src.pos = 500 // the source was reopened elsewhere
        val one = ByteArray(1)
        buf.read(one, 0, 1)
        assertEquals(bytes(1000)[500], one[0])
    }
}
