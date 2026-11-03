package com.player1.app.playback

import android.media.MediaFormat
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter

/**
 * True when the decoder should be asked to output SDR for this video. The player surface is a TextureView, which
 * has no HDR path: PQ/HLG frames sampled as SDR come out dark and washed out, on SDR and HDR displays alike.
 * KEY_COLOR_TRANSFER_REQUEST needs API 33; before that the decoder output cannot be steered.
 * Dolby Vision often carries no colorInfo (container-level config), so its mime type counts as HDR.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun shouldRequestSdrOutput(sdkInt: Int, sampleMimeType: String?, colorTransfer: Int?): Boolean {
    if (sdkInt < Build.VERSION_CODES.TIRAMISU) return false
    return isHdrVideo(sampleMimeType, colorTransfer)
}

/** True for PQ, HLG and Dolby Vision video, whatever the API level. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun isHdrVideo(sampleMimeType: String?, colorTransfer: Int?): Boolean =
    colorTransfer == C.COLOR_TRANSFER_ST2084 ||
        colorTransfer == C.COLOR_TRANSFER_HLG ||
        sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION

/**
 * Brightness lift of the "Original" HDR look: the gain added to RGB, 0.15 = 15% brighter. Needs on-device tuning;
 * this is the one place to change it.
 */
internal const val HDR_LIFT_STRENGTH = 0.15f

/**
 * 4x5 ColorMatrix values (row-major, offsets in 0..255 units) for a pure RGB gain of 1 + [strength]. A gain keeps
 * black at black and the contrast ratios intact, unlike an offset, which greys the shadows. Alpha is untouched.
 */
internal fun hdrLiftMatrix(strength: Float = HDR_LIFT_STRENGTH): FloatArray {
    val gain = 1f + strength.coerceIn(0f, 1f)
    return floatArrayOf(
        gain, 0f, 0f, 0f, 0f,
        0f, gain, 0f, 0f, 0f,
        0f, 0f, gain, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )
}

/**
 * Wraps a codec adapter factory to add the SDR transfer request to video decoder configurations.
 * A decoder that does not support the key ignores it, so the request is best effort.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SdrRequestAdapterFactory(
    private val delegate: MediaCodecAdapter.Factory,
    private val enabled: Boolean
) : MediaCodecAdapter.Factory {
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        val format: Format = configuration.format
        if (enabled && configuration.surface != null && MimeTypes.isVideo(format.sampleMimeType) &&
            shouldRequestSdrOutput(Build.VERSION.SDK_INT, format.sampleMimeType, format.colorInfo?.colorTransfer)
        ) {
            configuration.mediaFormat.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        return delegate.createAdapter(configuration)
    }
}
