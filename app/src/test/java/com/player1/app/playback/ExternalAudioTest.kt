package com.player1.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioTest {
    @Test fun roundTrips() {
        val a = ExternalAudio("content://x/doc/1%3Aaudio.mka", "My dub.mka", active = false)
        assertEquals(a, decodeExternalAudio(encodeExternalAudio(a)))
        val b = a.copy(active = true)
        assertEquals(b, decodeExternalAudio(encodeExternalAudio(b)))
    }

    @Test fun nameWithLineBreaksStaysOneLine() {
        val d = decodeExternalAudio(encodeExternalAudio(ExternalAudio("content://x/1", "a\nb\r", true)))!!
        assertEquals("a b ", d.name)
    }

    @Test fun nameMayHoldPipesAndColons() {
        val a = ExternalAudio("content://x/1", "a|b:c", true)
        assertEquals(a, decodeExternalAudio(encodeExternalAudio(a)))
    }

    @Test fun garbageDecodesToNull() {
        assertNull(decodeExternalAudio(null))
        assertNull(decodeExternalAudio(""))
        assertNull(decodeExternalAudio("true\ncontent://x"))
        assertNull(decodeExternalAudio("maybe\ncontent://x\nname"))
        assertNull(decodeExternalAudio("true\n \nname"))
    }

    @Test fun blankNameFallsBackToTheUri() {
        assertEquals("track.mka", decodeExternalAudio("true\ncontent://x/dir/track.mka\n")!!.name)
    }

    @Test fun displayNameWinsElseUriSegment() {
        assertEquals("Dub.flac", externalAudioName("  Dub.flac ", "content://x/1"))
        assertEquals("1", externalAudioName(null, "content://x/1"))
        assertEquals("External audio", externalAudioName("", ""))
    }

    @Test fun mergedAudioIdsAreRecognised() {
        assertTrue(isExternalAudioFormatId("1:0"))
        assertTrue(isExternalAudioFormatId("1:"))
        assertFalse(isExternalAudioFormatId("0:1:2"))
        assertFalse(isExternalAudioFormatId("0:1"))
        assertFalse(isExternalAudioFormatId("2"))
        assertFalse(isExternalAudioFormatId(null))
    }

    @Test fun onlyUnreadableSourcesDropTheFile() {
        assertTrue(isSourceReadError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(isSourceReadError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertFalse(isSourceReadError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(isSourceReadError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
    }

    @Test fun subtitleIdsSurviveTheExtraMergePrefix() {
        assertEquals("custom:/p/x.srt", normalizedFormatId("1:custom:/p/x.srt"))
        assertEquals("custom:/p/x.srt", normalizedFormatId("0:1:custom:/p/x.srt"))
        assertEquals("5", normalizedFormatId("5"))
    }
}
