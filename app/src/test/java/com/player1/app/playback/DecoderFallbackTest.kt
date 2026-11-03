package com.player1.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderFallbackTest {
    private val decoderCodes = listOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
    )

    @Test fun hardwareFailureSwitchesToSoftware() {
        decoderCodes.forEach {
            assertEquals(DecoderFallbackAction.SWITCH_TO_SOFTWARE, decideDecoderFallback(it, hardwareMode = true, alreadyTried = false))
        }
    }

    @Test fun softwareFailureSwitchesToHardware() {
        decoderCodes.forEach {
            assertEquals(DecoderFallbackAction.SWITCH_TO_HARDWARE, decideDecoderFallback(it, hardwareMode = false, alreadyTried = false))
        }
    }

    @Test fun secondFailureShowsTheError() {
        decoderCodes.forEach {
            assertEquals(DecoderFallbackAction.NONE, decideDecoderFallback(it, hardwareMode = true, alreadyTried = true))
            assertEquals(DecoderFallbackAction.NONE, decideDecoderFallback(it, hardwareMode = false, alreadyTried = true))
        }
    }

    @Test fun nonDecoderErrorsAreNotRetried() {
        listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
            PlaybackException.ERROR_CODE_UNSPECIFIED
        ).forEach {
            assertEquals(DecoderFallbackAction.NONE, decideDecoderFallback(it, hardwareMode = true, alreadyTried = false))
        }
    }
}
