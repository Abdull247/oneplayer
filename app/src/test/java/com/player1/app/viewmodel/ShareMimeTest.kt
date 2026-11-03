package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareMimeTest {
    @Test fun singleTypeIsKept() {
        assertEquals("video/mp4", combinedShareMime(listOf("video/mp4")))
        assertEquals("video/mp4", combinedShareMime(listOf("video/mp4", "video/mp4")))
    }

    @Test fun mixedTypesFallBackToAnyVideo() {
        assertEquals("video/*", combinedShareMime(listOf("video/mp4", "video/x-matroska")))
    }

    @Test fun emptyFallsBackToAnyVideo() {
        assertEquals("video/*", combinedShareMime(emptyList()))
    }
}

class ShareLimitTest {
    @Test fun capIs500() {
        assertEquals(500, MAX_SHARE_VIDEOS)
        assertEquals(false, exceedsShareLimit(0))
        assertEquals(false, exceedsShareLimit(500))
        assertEquals(true, exceedsShareLimit(501))
    }
}
