package com.player1.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSupportTest {
    private fun assertInvalid(input: String) =
        assertTrue("expected Invalid for '$input'", validateStreamUrl(input) is UrlCheck.Invalid)

    @Test fun validSchemesAreAccepted() {
        assertEquals(UrlCheck.Valid("http://a.com/v.mp4"), validateStreamUrl("http://a.com/v.mp4"))
        assertEquals(UrlCheck.Valid("https://a.com:8443/live.m3u8?t=1"), validateStreamUrl("  https://a.com:8443/live.m3u8?t=1 "))
        assertEquals(UrlCheck.Valid("RTSP://10.0.0.5:554/cam"), validateStreamUrl("RTSP://10.0.0.5:554/cam"))
    }

    @Test fun invalidInputIsRejected() {
        assertInvalid("")
        assertInvalid("   ")
        assertInvalid("example.com/video.mp4")
        assertInvalid("ftp://a.com/v.mp4")
        assertInvalid("file:///sdcard/v.mp4")
        assertInvalid("javascript://x")
        assertInvalid("http://")
        assertInvalid("https:///path")
        assertInvalid("http://a b.com/v.mp4")
        assertInvalid("http://:80/x")
    }

    @Test fun sanitiseStripsQueryFragmentAndCredentials() {
        assertEquals("https://a.com/v/live.m3u8", sanitizeForRecents("https://a.com/v/live.m3u8?token=secret&x=1#t=5"))
        assertEquals("https://a.com/v.mp4", sanitizeForRecents("https://user:pw@a.com/v.mp4"))
        assertEquals("rtsp://cam.local:554/s", sanitizeForRecents("  rtsp://admin:1234@cam.local:554/s?x=1 "))
        assertEquals("https://a.com", sanitizeForRecents("https://a.com?x=1"))
    }

    @Test fun recentsAreNewestFirstDedupedAndCapped() {
        var list = emptyList<String>()
        for (i in 1..12) list = addRecentLink(list, "https://a.com/$i.mp4?k=$i")
        assertEquals(10, list.size)
        assertEquals("https://a.com/12.mp4", list.first())
        assertEquals("https://a.com/3.mp4", list.last())
        list = addRecentLink(list, "https://a.com/5.mp4?other=1")
        assertEquals("https://a.com/5.mp4", list.first())
        assertEquals(1, list.count { it == "https://a.com/5.mp4" })
        assertEquals(10, list.size)
    }

    @Test fun recentsNeverContainQueryStrings() {
        val list = addRecentLink(emptyList(), "https://a.com/v.m3u8?sig=abc#frag")
        assertTrue(list.none { it.contains('?') || it.contains('#') })
    }

    @Test fun sourceKindMapsSchemes() {
        assertEquals(SourceKind.HTTP, sourceKindOf("http://a.com/v.mp4"))
        assertEquals(SourceKind.HTTP, sourceKindOf("HTTPS://a.com/v.mp4"))
        assertEquals(SourceKind.RTSP, sourceKindOf("rtsp://a.com/s"))
        assertEquals(SourceKind.CONTENT, sourceKindOf("content://media/external/video/1"))
        assertEquals(SourceKind.FILE_URI, sourceKindOf("file:///sdcard/v.mp4"))
        assertEquals(SourceKind.LOCAL_PATH, sourceKindOf("/storage/emulated/0/Movies/v.mp4"))
        assertEquals(SourceKind.OTHER, sourceKindOf("ftp://a.com/v.mp4"))
    }

    @Test fun mimeHintOnlyForManifests() {
        assertEquals("application/x-mpegURL", mimeHintFor("https://a.com/live/index.M3U8?x=1"))
        assertEquals("application/dash+xml", mimeHintFor("https://a.com/manifest.mpd#t"))
        assertNull(mimeHintFor("https://a.com/v.mp4"))
        assertNull(mimeHintFor("https://a.com/play?file=x.m3u8"))
    }

    @Test fun idsAreStableAndRecognised() {
        val id = NetworkIds.idFor("https://a.com/v.mp4")
        assertEquals(id, NetworkIds.idFor("https://a.com/v.mp4"))
        assertTrue(NetworkIds.isNetworkId(id))
        assertFalse(NetworkIds.isNetworkId("12345"))
        assertFalse(NetworkIds.isNetworkId("vault-abc"))
        assertTrue(id.all { it.isLetterOrDigit() || it == '-' })
    }

    @Test fun titleUsesLastSegmentElseHost() {
        assertEquals("My Movie.mp4", titleForStream("https://a.com/dir/My%20Movie.mp4?x=1"))
        assertEquals("a.com", titleForStream("https://a.com/"))
        assertEquals("cam", titleForStream("rtsp://10.0.0.5:554/cam"))
    }

    @Test fun errorMessages() {
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 404, SourceKind.HTTP).contains("not found"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 403, SourceKind.HTTP).contains("refused"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 503, SourceKind.HTTP).contains("server"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null, SourceKind.HTTP).contains("Network"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, null, SourceKind.HTTP).contains("Network"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, null, SourceKind.HTTP).contains("not supported"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, null, SourceKind.HTTP).contains("not supported"))
        assertEquals("Playback failed.", streamErrorMessage(PlaybackException.ERROR_CODE_UNSPECIFIED, null, SourceKind.HTTP))
    }

    @Test fun errorTextIsSourceAware() {
        val code = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        assertEquals("Could not read the video.", streamErrorMessage(code, null, SourceKind.LOCAL_PATH))
        assertEquals("Could not read the video.", streamErrorMessage(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, null, SourceKind.CONTENT))
        assertTrue(streamErrorMessage(code, null, SourceKind.RTSP).contains("Network"))
        assertTrue(streamErrorMessage(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, null, SourceKind.FILE_URI).contains("not supported"))
    }

    @Test fun intentTypesMapToMediaTypes() {
        assertEquals("application/x-mpegURL", mimeForIntentType("application/x-mpegurl"))
        assertEquals("application/x-mpegURL", mimeForIntentType("application/vnd.apple.mpegurl"))
        assertEquals("application/x-mpegURL", mimeForIntentType("Application/X-MpegURL"))
        assertEquals("application/dash+xml", mimeForIntentType("application/dash+xml"))
        assertNull(mimeForIntentType("video/mp4"))
        assertNull(mimeForIntentType(null))
    }

    @Test fun pathWithSchemeLookalikeIsLocal() {
        assertEquals(SourceKind.LOCAL_PATH, sourceKindOf("/a://b.mp4"))
    }
}
