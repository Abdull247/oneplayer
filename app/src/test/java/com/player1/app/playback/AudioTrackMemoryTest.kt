package com.player1.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTrackMemoryTest {

    @Test
    fun encodeDecodeRoundTrip() {
        assertEquals(AudioTrackPref("eng", 2), decodeAudioPref(encodeAudioPref(AudioTrackPref("eng", 2))))
        assertEquals(AudioTrackPref(null, 0), decodeAudioPref(encodeAudioPref(AudioTrackPref(null, 0))))
        assertEquals(AudioTrackPref(null, 1), decodeAudioPref(encodeAudioPref(AudioTrackPref("und", 1))))
        assertEquals("jpn|1", encodeAudioPref(AudioTrackPref(" JPN ", 1)))
    }

    @Test
    fun decodeRejectsGarbage() {
        assertNull(decodeAudioPref(null))
        assertNull(decodeAudioPref(""))
        assertNull(decodeAudioPref("eng"))
        assertNull(decodeAudioPref("eng|x"))
        assertNull(decodeAudioPref("eng|-1"))
    }

    @Test
    fun languageMatchWins() {
        val langs = listOf("eng", "jpn", "eng")
        assertEquals(1, pickAudioTrack(AudioTrackPref("jpn", 1), langs))
        // Same language, other position: the remembered position among its matches, else the first
        assertEquals(2, pickAudioTrack(AudioTrackPref("eng", 2), langs))
        assertEquals(0, pickAudioTrack(AudioTrackPref("eng", 1), langs))
    }

    @Test
    fun languageMovedToAnotherIndexIsFound() {
        assertEquals(0, pickAudioTrack(AudioTrackPref("jpn", 3), listOf("jpn", "eng")))
    }

    @Test
    fun missingLanguageLeavesDefault() {
        assertNull(pickAudioTrack(AudioTrackPref("fra", 0), listOf("eng", "jpn")))
        assertNull(pickAudioTrack(AudioTrackPref("eng", 0), emptyList()))
    }

    @Test
    fun untaggedChoiceFallsBackToPosition() {
        assertEquals(1, pickAudioTrack(AudioTrackPref(null, 1), listOf(null, "und", "eng")))
        assertNull(pickAudioTrack(AudioTrackPref(null, 5), listOf(null, "eng")))
    }
}
