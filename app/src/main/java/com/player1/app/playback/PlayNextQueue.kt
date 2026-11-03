package com.player1.app.playback

import com.player1.app.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory "up next" list: played after the current video and before the folder-order next. Shared by the
 * library actions (Play next, Add to queue) and the player. A video is queued at most once: Play next on one that
 * is already queued moves it to the front, Add to queue leaves it where it is.
 */
class PlayNextQueue {
    private val _items = MutableStateFlow<List<VideoItem>>(emptyList())
    val items: StateFlow<List<VideoItem>> = _items.asStateFlow()

    val size: Int get() = _items.value.size

    /** Puts [videos] (in the given order) in front of everything queued. Returns how many were queued. */
    fun playNext(videos: List<VideoItem>, excludeId: String? = null): Int {
        val fresh = videos.filter { it.id != excludeId }.distinctBy { it.id }
        if (fresh.isEmpty()) return 0
        val ids = fresh.mapTo(HashSet()) { it.id }
        _items.update { current -> fresh + current.filter { it.id !in ids } }
        return fresh.size
    }

    /** Appends [videos] that are not queued yet. Returns how many were added. */
    fun add(videos: List<VideoItem>, excludeId: String? = null): Int {
        var added = 0
        _items.update { current ->
            val known = current.mapTo(HashSet()) { it.id }
            val fresh = videos.filter { it.id != excludeId && known.add(it.id) }
            added = fresh.size
            current + fresh
        }
        return added
    }

    /** Removes and returns the first queued video, or null. */
    fun poll(): VideoItem? {
        var first: VideoItem? = null
        _items.update { current ->
            first = current.firstOrNull()
            if (first == null) current else current.drop(1)
        }
        return first
    }

    /** Rebuilds the queue against the current library: fresh items by id, entries no longer in the library dropped. */
    fun retain(library: List<VideoItem>) {
        val byId = library.associateBy { it.id }
        _items.update { current -> current.mapNotNull { byId[it.id] } }
    }

    fun remove(id: String) {
        _items.update { current -> current.filter { it.id != id } }
    }

    fun clear() {
        _items.value = emptyList()
    }
}
