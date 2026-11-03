package com.player1.app.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SidecarsTest {
    private val siblings = listOf(
        "movie.mkv", "movie.srt", "movie.en.srt", "movie.pt-BR.ass", "movie.forced.vtt", "movie.nfo", "movie.jpg",
        "movie 2.srt", "movie.part2.mkv", "movie2.srt", "other.srt", "MOVIE.SRT", "movie.1.srt"
    )

    @Test fun findsSameBaseAndLanguageTaggedSubtitles() {
        assertEquals(
            listOf("movie.srt", "movie.en.srt", "movie.pt-BR.ass", "movie.forced.vtt", "MOVIE.SRT"),
            Sidecars.namesFor("movie.mkv", siblings)
        )
    }

    @Test fun neverReturnsTheVideoItselfOrUnrelatedFiles() {
        val found = Sidecars.namesFor("movie.mkv", siblings)
        for (other in listOf("movie.mkv", "other.srt", "movie2.srt", "movie 2.srt", "movie.nfo", "movie.1.srt")) {
            assertFalse("$other must not follow", other in found)
        }
        assertEquals(emptyList<String>(), Sidecars.namesFor("solo.mp4", siblings))
    }

    @Test fun targetNameFollowsTheVideosNewName() {
        assertEquals("movie (1).srt", Sidecars.targetName("movie.mkv", "movie (1).mkv", "movie.srt"))
        assertEquals("movie (1).en.srt", Sidecars.targetName("movie.mkv", "movie (1).mkv", "movie.en.srt"))
        assertEquals("movie.en.srt", Sidecars.targetName("movie.mkv", "movie.mkv", "movie.en.srt"))
    }
}
