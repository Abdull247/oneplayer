package com.player1.app.viewmodel

import com.player1.app.model.NAV_BUTTON_ORDER
import com.player1.app.model.VideoItem
import com.player1.app.model.parseNavButtons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class LibraryFiltersTest {
    private fun video(path: String) = VideoItem(
        id = path, title = path, path = path, extension = "mp4", durationMs = 1, sizeBytes = 1, dateAdded = Date(0)
    )

    @Test
    fun folderItselfAndSubfoldersAreExcluded() {
        val ex = setOf("/sdcard/Movies/a")
        assertTrue(isInExcludedFolder("/sdcard/Movies/a/clip.mp4", ex))
        assertTrue(isInExcludedFolder("/sdcard/Movies/a/deep/er/clip.mp4", ex))
    }

    @Test
    fun prefixBoundaryIsASegment() {
        val ex = setOf("/a/b")
        assertFalse(isInExcludedFolder("/a/bc/clip.mp4", ex))
        assertFalse(isInExcludedFolder("/a/b.mp4", ex))
        assertFalse(isInExcludedFolder("/a/clip.mp4", ex))
        assertTrue(isInExcludedFolder("/a/b/clip.mp4", ex))
    }

    @Test
    fun trailingSlashAndEmptyEntriesAreHarmless() {
        assertTrue(isInExcludedFolder("/a/b/x.mp4", setOf("/a/b/")))
        assertFalse(isInExcludedFolder("/a/b/x.mp4", setOf("", "/")))
        assertFalse(isInExcludedFolder("/a/b/x.mp4", emptySet()))
    }

    @Test
    fun excludingFolderReportsTheCoveringEntry() {
        val ex = setOf("/a/b", "/x")
        assertEquals("/a/b", excludingFolder("/a/b/c", ex))
        assertEquals("/a/b", excludingFolder("/a/b", ex))
        assertNull(excludingFolder("/a/bc", ex))
    }

    @Test
    fun filtersCombineHiddenAndExcluded() {
        val videos = listOf(video("/m/a/1.mp4"), video("/m/b/2.mp4"), video("/m/.h/3.mp4"))
        assertEquals(listOf("/m/b/2.mp4"), applyLibraryFilters(videos, false, setOf("/m/a")).map { it.path })
        assertEquals(listOf("/m/b/2.mp4", "/m/.h/3.mp4"), applyLibraryFilters(videos, true, setOf("/m/a")).map { it.path })
    }

    @Test
    fun folderListCountsAndKeepsEmptyExcludedFolders() {
        val videos = listOf(video("/m/b/1.mp4"), video("/m/b/2.mp4"), video("/m/a/3.mp4"))
        val list = libraryFolders(videos, setOf("/m/gone/"))
        assertEquals(listOf("/m/a", "/m/b", "/m/gone"), list.map { it.path })
        assertEquals(listOf(1, 2, 0), list.map { it.videoCount })
    }

    @Test
    fun navButtonParsing() {
        assertEquals(listOf("prev", "next"), parseNavButtons("prev,next"))
        assertEquals(emptyList<String>(), parseNavButtons(""))
        assertEquals(emptyList<String>(), parseNavButtons(null))
        assertEquals(listOf("prev", "skip_back"), parseNavButtons(" prev, ,skip_back,prev"))
    }

    @Test
    fun navButtonOrderIsFixedAndContainsOldKeys() {
        assertEquals(listOf("prev", "skip_back", "skip_forward", "next", "rotation_lock"), NAV_BUTTON_ORDER)
    }

    @Test
    fun oldSavedButtonListsStillParseAndUnknownIdsAreIgnored() {
        // Old default and an old full list: same ids, order comes from NAV_BUTTON_ORDER at display time
        assertEquals(listOf("prev", "next"), parseNavButtons("prev,next"))
        assertEquals(
            listOf("skip_back", "prev", "next", "skip_forward", "rotation_lock"),
            parseNavButtons("skip_back,prev,next,skip_forward,rotation_lock")
        )
        assertEquals(listOf("next", "skip_forward"), parseNavButtons("next,bogus,skip_forward,,x"))
        assertEquals(
            listOf("prev", "skip_back", "skip_forward", "next"),
            NAV_BUTTON_ORDER.filter { it in parseNavButtons("next,skip_forward,skip_back,prev") }
        )
    }

    @Test
    fun seekStepsSnapToNearestAllowedValue() {
        assertEquals(listOf(3, 5, 10, 15, 30), com.player1.app.model.SEEK_STEP_OPTIONS)
        com.player1.app.model.SEEK_STEP_OPTIONS.forEach { assertEquals(it, com.player1.app.model.snapSeekStep(it)) }
        assertEquals(30, com.player1.app.model.snapSeekStep(60))
        assertEquals(30, com.player1.app.model.snapSeekStep(45))
        assertEquals(3, com.player1.app.model.snapSeekStep(1))
        assertEquals(3, com.player1.app.model.snapSeekStep(-4))
        assertEquals(10, com.player1.app.model.snapSeekStep(12))
        assertEquals(15, com.player1.app.model.snapSeekStep(13))
        assertEquals(3, com.player1.app.model.snapSeekStep(4)) // tie goes to the shorter step
    }
}
