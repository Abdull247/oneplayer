package com.player1.app.playback

import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * DefaultRenderersFactory that appends the FFmpeg software audio renderer AFTER the MediaCodec
 * renderers, so it only takes tracks no device decoder supports (AC3, E-AC3, DTS, TrueHD, ...).
 * The decoder artifact is built against media3 1.9.0 while the app uses 1.11.x, so any linkage
 * problem is caught and degrades to "no FFmpeg" instead of crashing.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class FallbackRenderersFactory(context: Context, requestSdrForHdr: Boolean = false) : DefaultRenderersFactory(context) {

    // With the "Tone-mapped" HDR look, HDR video is requested as SDR from the decoder (API 33+), see HdrPolicy.kt
    private val sdrAdapterFactory by lazy { SdrRequestAdapterFactory(super.getCodecAdapterFactory(), requestSdrForHdr) }

    override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory = sdrAdapterFactory

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        super.buildAudioRenderers(
            context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
            audioSink, eventHandler, eventListener, out
        )
        if (!ffmpegUsable()) return
        try {
            out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
        } catch (t: Throwable) {
            disable("renderer construction failed", t)
        }
    }

    private companion object {
        const val TAG = "FFmpegFallback"

        /** null until the first check; the result (and its single log line) is then reused. */
        @Volatile
        var usable: Boolean? = null

        fun ffmpegUsable(): Boolean {
            usable?.let { return it }
            return try {
                FfmpegLibrary.isAvailable().also {
                    usable = it
                    if (it) Log.i(TAG, "FFmpeg audio fallback available (${FfmpegLibrary.getVersion()})")
                    else Log.i(TAG, "FFmpeg audio fallback unavailable, continuing without it")
                }
            } catch (t: Throwable) {
                disable("library check failed", t)
                false
            }
        }

        fun disable(reason: String, t: Throwable) {
            if (usable != false) Log.w(TAG, "FFmpeg audio fallback disabled: $reason", t)
            usable = false
        }
    }
}
