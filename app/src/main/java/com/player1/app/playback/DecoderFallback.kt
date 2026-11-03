package com.player1.app.playback

import androidx.media3.common.PlaybackException

enum class DecoderFallbackAction { NONE, SWITCH_TO_SOFTWARE, SWITCH_TO_HARDWARE }

/**
 * What to do after a playback error: a decoder failure that has not been retried for this video switches to the
 * other decoder path (hardware first <-> software first); everything else, or a second failure, shows the error.
 */
fun decideDecoderFallback(errorCode: Int, hardwareMode: Boolean, alreadyTried: Boolean): DecoderFallbackAction {
    if (alreadyTried || !isDecoderError(errorCode)) return DecoderFallbackAction.NONE
    return if (hardwareMode) DecoderFallbackAction.SWITCH_TO_SOFTWARE else DecoderFallbackAction.SWITCH_TO_HARDWARE
}

private fun isDecoderError(errorCode: Int): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> true
    else -> false
}
