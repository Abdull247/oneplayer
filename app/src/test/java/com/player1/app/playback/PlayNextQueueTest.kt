package com.player1.app.playback

import com.player1.app.model.VideoItem
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayNextQueueTest {
    private fun v(id: String) = VideoItem(id, "t$id", "/p/$id.mp4", "mp4", 1000, 10, Date(0))
    private fun PlayNextQueue.ids() = items.value.map { it.id }

    @Test fun addAppendsInOrder() {
        val q = PlayNextQueue()
        assertEquals(2, q.add(listOf(v("1"), v("2"))))
        assertEquals(1, q.add(listOf(v("3"))))
        assertEquals(listOf("1", "2", "3"), q.ids())
    }

    @Test fun playNextGoesInFrontKeepingGroupOrder() {
        val q = PlayNextQueue()
        q.add(listOf(v("1"), v("2")))
        q.playNext(listOf(v("8"), v("9")))
        assertEquals(listOf("8", "9", "1", "2"), q.ids())
        q.playNext(listOf(v("7")))
        assertEquals(listOf("7", "8", "9", "1", "2"), q.ids())
    }

    @Test fun playNextOnAQueuedVideoMovesItToTheFront() {
        val q = PlayNextQueue()
        q.add(listOf(v("1"), v("2"), v("3")))
        q.playNext(listOf(v("3")))
        assertEquals(listOf("3", "1", "2"), q.ids())
    }

    @Test fun addSkipsVideosAlreadyQueuedAndDuplicatesInTheCall() {
        val q = PlayNextQueue()
        q.add(listOf(v("1")))
        assertEquals(1, q.add(listOf(v("1"), v("2"), v("2"))))
        assertEquals(listOf("1", "2"), q.ids())
    }

    @Test fun currentVideoIsNeverQueued() {
        val q = PlayNextQueue()
        assertEquals(1, q.add(listOf(v("1"), v("2")), excludeId = "1"))
        assertEquals(1, q.playNext(listOf(v("2"), v("5")), excludeId = "2"))
        assertEquals(listOf("5", "2"), q.ids())
        assertEquals(0, q.playNext(listOf(v("5")), excludeId = "5"))
    }

    @Test fun pollRemovesFromTheFront() {
        val q = PlayNextQueue()
        q.add(listOf(v("1"), v("2")))
        assertEquals("1", q.poll()?.id)
        assertEquals("2", q.poll()?.id)
        assertNull(q.poll())
        assertEquals(0, q.size)
    }

    @Test fun removeAndClear() {
        val q = PlayNextQueue()
        q.add(listOf(v("1"), v("2"), v("3")))
        q.remove("2")
        assertEquals(listOf("1", "3"), q.ids())
        q.remove("missing")
        assertEquals(listOf("1", "3"), q.ids())
        q.clear()
        assertEquals(emptyList<String>(), q.ids())
    }

    @Test fun queueOrderBeforeFolderOrder() {
        // Mirrors PlayerController.next(): the queue is drained before the folder-order next is used
        val q = PlayNextQueue()
        q.playNext(listOf(v("x")))
        q.add(listOf(v("y")))
        val played = mutableListOf<String>()
        while (true) played += (q.poll() ?: break).id
        assertEquals(listOf("x", "y"), played)
    }

    @Test fun retainSwapsInFreshItemsAndDropsMissing() {
        val q = PlayNextQueue()
        q.add(listOf(v("1"), v("2"), v("3")))
        val renamed = v("2").copy(title = "new", path = "/p/new.mp4")
        q.retain(listOf(v("3"), renamed))
        assertEquals(listOf("2", "3"), q.ids())
        assertEquals("new", q.items.value.first().title)
        q.retain(emptyList())
        assertEquals(emptyList<String>(), q.ids())
    }
}
