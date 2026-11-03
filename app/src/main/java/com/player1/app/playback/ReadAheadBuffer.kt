package com.player1.app.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import android.net.Uri

/**
 * Serves many small reads from one large read of [source] (which returns the bytes read, or -1 at the end).
 * The MKV extractor parses a long Cues element one few-byte integer at a time; against a file each of those
 * is a system call, which took about ten seconds before the first frame of an episode with large Cues.
 */
class ReadAheadBuffer(private val capacity: Int, private val source: (ByteArray, Int, Int) -> Int) {
    private val buffer = ByteArray(capacity)
    private var position = 0
    private var limit = 0

    fun reset() {
        position = 0
        limit = 0
    }

    fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position == limit) {
            // A large read gains nothing from the detour
            if (length >= capacity) return source(target, offset, length)
            val n = source(buffer, 0, capacity)
            if (n <= 0) return n
            position = 0
            limit = n
        }
        val count = minOf(length, limit - position)
        System.arraycopy(buffer, position, target, offset, count)
        position += count
        return count
    }
}

/** Local files and content Uris are read through a [ReadAheadBuffer]; network sources pass through untouched. */
@UnstableApi
class ReadAheadDataSource(private val upstream: DataSource) : DataSource {
    private val readAhead = ReadAheadBuffer(READ_AHEAD_BYTES) { b, o, l -> upstream.read(b, o, l) }
    private var buffered = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme
        buffered = scheme == null || scheme == "file" || scheme == "content"
        readAhead.reset()
        return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        if (buffered) readAhead.read(buffer, offset, length) else upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        readAhead.reset()
        upstream.close()
    }

    private companion object {
        const val READ_AHEAD_BYTES = 64 * 1024
    }
}
