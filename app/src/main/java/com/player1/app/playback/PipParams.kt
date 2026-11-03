package com.player1.app.playback

import android.app.PictureInPictureParams
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.media3.common.VideoSize
import kotlin.math.roundToInt

// The system throws outside 1:2.39..2.39:1; stay a hair inside so rounding to a Rational cannot cross it
private const val MIN_PIP_RATIO = 0.42f
private const val MAX_PIP_RATIO = 2.38f
private const val DEFAULT_PIP_RATIO = 16f / 9f

/** Display aspect ratio of the video (pixel aspect ratio included), clamped to what PiP accepts. */
internal fun pipAspectRatio(width: Int, height: Int, pixelWidthHeightRatio: Float): Float {
    if (width <= 0 || height <= 0) return DEFAULT_PIP_RATIO
    val par = if (pixelWidthHeightRatio > 0f) pixelWidthHeightRatio else 1f
    return (width * par / height).coerceIn(MIN_PIP_RATIO, MAX_PIP_RATIO)
}

/**
 * Params for entering PiP and for auto-entering on API 31+. [sourceRect] is the video's bounds in
 * window coordinates (smooth transition animation); [autoEnter] should be true only while playing.
 */
@RequiresApi(Build.VERSION_CODES.O)
internal fun buildPipParams(videoSize: VideoSize, sourceRect: Rect?, autoEnter: Boolean): PictureInPictureParams {
    val ratio = pipAspectRatio(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
    val builder = PictureInPictureParams.Builder()
        .setAspectRatio(Rational((ratio * 10000).roundToInt(), 10000))
    if (sourceRect != null && !sourceRect.isEmpty) builder.setSourceRectHint(sourceRect)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(autoEnter)
        builder.setSeamlessResizeEnabled(false)
    }
    return builder.build()
}
