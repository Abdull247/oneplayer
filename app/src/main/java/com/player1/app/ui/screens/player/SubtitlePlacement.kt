package com.player1.app.ui.screens.player

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.ui.PlayerView
import com.player1.app.model.DEFAULT_SUBTITLE_POSITION
import com.player1.app.model.subtitleSidePadding
import com.player1.app.model.subtitleTextBottom
import com.player1.app.model.subtitleViewPlacement

/**
 * Puts the SubtitleView (a child of the PlayerView's content frame, which is the size of the picture) where the
 * Position setting says, relative to the picture as drawn (aspect mode and pinch zoom) and kept on the screen: text may
 * run below the picture into the letterbox but never past the bottom edge, the gesture inset or a cutout. Subtitles are
 * never scaled by the zoom. Pure mapping lives in `model/SubtitleStyle.kt`.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SubtitlePlacer {
    var position: Float = DEFAULT_SUBTITLE_POSITION

    fun apply(view: PlayerView, zoom: VideoZoomState) {
        val subtitles = view.subtitleView ?: return
        val frame = subtitles.parent as? View ?: return
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val density = view.resources.displayMetrics.density
        val insets = ViewCompat.getRootWindowInsets(view)
        val gestures = insets?.getInsets(WindowInsetsCompat.Type.systemGestures())
        val cutout = insets?.getInsets(WindowInsetsCompat.Type.displayCutout())
        val bottomInset = maxOf(gestures?.bottom ?: 0, cutout?.bottom ?: 0).toFloat()

        val frameTop = frame.top.toFloat()
        val frameBottom = frame.bottom.toFloat()
        val textBottom = subtitleTextBottom(
            videoTop = zoomRenderedTop(frameTop, frameBottom, zoom.scale, zoom.offsetY),
            videoBottom = zoomRenderedBottom(frameTop, frameBottom, zoom.scale, zoom.offsetY),
            screenHeight = h,
            bottomInset = bottomInset,
            margin = MARGIN_DP * density,
            position = position
        )
        val placement = subtitleViewPlacement(frameTop, frameBottom, textBottom)
        subtitles.setBottomPaddingFraction(placement.bottomPaddingFraction)
        subtitles.translationY = placement.translationY

        // A frame wider than the screen (Crop) must not push text off the sides
        val (left, right) = subtitleSidePadding(
            frame.left.toFloat(), frame.right.toFloat(), w,
            (cutout?.left ?: 0).toFloat(), (cutout?.right ?: 0).toFloat()
        )
        if (subtitles.paddingLeft != left || subtitles.paddingRight != right || subtitles.paddingTop != 0 || subtitles.paddingBottom != 0) {
            subtitles.setPadding(left, 0, right, 0)
        }
    }

    private companion object {
        /** Clearance kept between the lowest subtitle line (incl. edge and shadow) and the screen edge. */
        const val MARGIN_DP = 8f
    }
}
