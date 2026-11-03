package com.player1.app.ui.screens.player

import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Highest pinch zoom, as a multiple of the aspect mode's base size (1.0 = fit to screen). */
internal const val ZOOM_MAX = 4f
/** Lowest scale shown while pinching below fit; it springs back to 1 on release. */
internal const val ZOOM_MIN = 0.5f
/** Pinching out past 1.0 holds at 1.0 until the raw pinch is this much (fraction of fit) further. */
internal const val ZOOM_DETENT = 0.12f
/** A release closer to 1.0 than this (above it) springs to exactly 1.0. */
internal const val ZOOM_SNAP_BAND = 0.05f

/** The raw pinch scale that [zoomScaleFromRaw] shows as [scale]. */
internal fun zoomRawFromScale(scale: Float): Float = if (scale >= 1f) scale else scale - ZOOM_DETENT

/**
 * Raw pinch scale (start scale times the pinch ratio) -> shown scale. Zooming in is continuous up to [ZOOM_MAX]. Zooming
 * out stops at 1.0 (a magnetic detent) and only goes below once the raw pinch is [ZOOM_DETENT] past it, continuing
 * from 1.0 without a jump, down to [ZOOM_MIN].
 */
internal fun zoomScaleFromRaw(raw: Float): Float = when {
    raw.isNaN() -> 1f
    raw >= 1f -> raw.coerceAtMost(ZOOM_MAX)
    raw >= 1f - ZOOM_DETENT -> 1f
    else -> (raw + ZOOM_DETENT).coerceAtLeast(ZOOM_MIN)
}

/** True while the raw pinch is held at 1.0 by the detent. */
internal fun zoomInDetent(raw: Float): Boolean = raw < 1f && raw >= 1f - ZOOM_DETENT

/** Where a released zoom settles: anything below 1.05 (including every zoom out) goes to exactly 1.0. */
internal fun zoomSettleScale(scale: Float): Float =
    if (scale.isNaN() || scale < 1f + ZOOM_SNAP_BAND) 1f else scale.coerceAtMost(ZOOM_MAX)

/**
 * One axis of the pan limit. The picture's centre is `baseCenter + offset`; at [scale] it is `baseSize * scale` long.
 * Zoomed beyond the screen it must keep covering it, so no edge leaves the screen; at or below fit (or when still
 * shorter than the screen) it stays on its base centre.
 */
internal fun zoomPanAxis(offset: Float, scale: Float, baseSize: Float, baseCenter: Float, screenSize: Float): Float {
    if (scale <= 1f) return 0f
    val half = baseSize * scale / 2f
    if (half * 2f <= screenSize) return 0f
    val center = (baseCenter + offset).coerceIn(screenSize - half, half)
    return center - baseCenter
}

/**
 * New offset on one axis when the scale goes [oldScale] -> [newScale] while the fingers' centre moves
 * [focalOld] -> [focalNow]: the picture point that was under [focalOld] ends up under [focalNow] (zoom about the focal
 * point plus the two-finger pan). [baseCenter] is the base picture's centre on this axis.
 */
internal fun zoomOffsetAbout(
    focalOld: Float,
    focalNow: Float,
    baseCenter: Float,
    oldScale: Float,
    oldOffset: Float,
    newScale: Float
): Float = focalNow - baseCenter - (newScale / oldScale) * (focalOld - baseCenter - oldOffset)

/**
 * Pinch-zoom state of the video picture. Plain fields (no Compose state) because it changes on every pointer move: it
 * writes straight into the video surface view's scale and translation, and the subtitle placement follows through
 * [onChanged]. Only the pill text and visibility are Compose state, read just by [ZoomPill].
 *
 * The scale and offset are relative to the base picture (the player view's content frame as laid out by the aspect mode):
 * the surface is scaled about its own centre and translated by the offset.
 */
@Stable
internal class VideoZoomState {
    var scale = 1f
        private set
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set

    /** True from the second finger down to the end of the pinch; the one-finger gestures stand down meanwhile. */
    var pinching = false
        private set

    var pillText by mutableStateOf("1.0x")
        private set
    var pillVisible by mutableStateOf(false)
        private set

    /** Called after every change (the subtitles re-place themselves). */
    var onChanged: (() -> Unit)? = null

    private var playerView: PlayerView? = null
    private var surface: View? = null

    private var settleJob: Job? = null

    // Frame of the base picture and the screen, captured at the start of a pinch (view coordinates)
    private var baseLeft = 0f
    private var baseTop = 0f
    private var baseRight = 0f
    private var baseBottom = 0f
    private var screenW = 0f
    private var screenH = 0f

    private var raw = 1f
    private var lastSpan = 0f
    private var lastFx = 0f
    private var lastFy = 0f
    private var pillTenths = 10

    /** Binds the zoom to this player view's video surface and puts the current zoom on it. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun attach(view: PlayerView) {
        playerView = view
        surface = view.videoSurfaceView
        writeToSurface()
    }

    fun detach(view: PlayerView? = null) {
        if (view != null && view !== playerView) return
        playerView = null
        surface = null
        onChanged = null
    }

    /** Back to fit at once (new video, aspect mode change, PiP). */
    fun reset() {
        settleJob?.cancel()
        pinching = false
        pillVisible = false
        setTransform(1f, 0f, 0f)
    }

    /** Starts a pinch. False when the view is not laid out (nothing to zoom). */
    fun pinchStart(focalX: Float, focalY: Float, span: Float): Boolean {
        val view = playerView ?: return false
        val frame = surface?.parent as? View ?: return false
        if (view.width <= 0 || view.height <= 0 || span <= 0f) return false
        settleJob?.cancel()
        screenW = view.width.toFloat()
        screenH = view.height.toFloat()
        baseLeft = frame.left.toFloat()
        baseTop = frame.top.toFloat()
        baseRight = frame.right.toFloat()
        baseBottom = frame.bottom.toFloat()
        raw = zoomRawFromScale(scale)
        lastSpan = span
        lastFx = focalX
        lastFy = focalY
        pinching = true
        showPill()
        return true
    }

    /** A finger joined or left: keep the picture where it is and measure from the new fingers. */
    fun pinchRebase(focalX: Float, focalY: Float, span: Float) {
        if (!pinching || span <= 0f) return
        lastSpan = span
        lastFx = focalX
        lastFy = focalY
    }

    /** [onDetent] fires once each time the zoom runs into the 1.0 detent while pinching out. */
    fun pinchMove(focalX: Float, focalY: Float, span: Float, onDetent: () -> Unit) {
        if (!pinching || lastSpan <= 0f || span <= 0f) return
        val wasInDetent = zoomInDetent(raw)
        raw = (raw * (span / lastSpan)).coerceIn(ZOOM_MIN - ZOOM_DETENT, ZOOM_MAX)
        lastSpan = span
        if (!wasInDetent && zoomInDetent(raw)) onDetent()
        val newScale = zoomScaleFromRaw(raw)
        val cx = (baseLeft + baseRight) / 2f
        val cy = (baseTop + baseBottom) / 2f
        val ox = zoomOffsetAbout(lastFx, focalX, cx, scale, offsetX, newScale)
        val oy = zoomOffsetAbout(lastFy, focalY, cy, scale, offsetY, newScale)
        lastFx = focalX
        lastFy = focalY
        setTransform(
            newScale,
            zoomPanAxis(ox, newScale, baseRight - baseLeft, cx, screenW),
            zoomPanAxis(oy, newScale, baseBottom - baseTop, cy, screenH)
        )
    }

    /** The pinch is over: spring to the settled scale and hide the pill shortly after. */
    fun pinchEnd(scope: CoroutineScope) {
        if (!pinching) return
        pinching = false
        settleJob?.cancel()
        settleJob = scope.launch { settle() }
    }

    private suspend fun settle() {
        val s0 = scale
        val x0 = offsetX
        val y0 = offsetY
        val target = zoomSettleScale(s0)
        val cx = (baseLeft + baseRight) / 2f
        val cy = (baseTop + baseBottom) / 2f
        val tx: Float
        val ty: Float
        if (target <= 1f) {
            tx = 0f
            ty = 0f
        } else {
            tx = zoomPanAxis(zoomOffsetAbout(lastFx, lastFx, cx, s0, x0, target), target, baseRight - baseLeft, cx, screenW)
            ty = zoomPanAxis(zoomOffsetAbout(lastFy, lastFy, cy, s0, y0, target), target, baseBottom - baseTop, cy, screenH)
        }
        if (abs(target - s0) > 0.001f || abs(tx - x0) > 0.5f || abs(ty - y0) > 0.5f) {
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { p, _ ->
                val s = s0 + (target - s0) * p
                setTransform(
                    s,
                    zoomPanAxis(x0 + (tx - x0) * p, s, baseRight - baseLeft, cx, screenW),
                    zoomPanAxis(y0 + (ty - y0) * p, s, baseBottom - baseTop, cy, screenH)
                )
            }
        }
        setTransform(target, tx, ty)
        delay(600)
        pillVisible = false
    }

    private fun setTransform(s: Float, ox: Float, oy: Float) {
        scale = s
        offsetX = ox
        offsetY = oy
        writeToSurface()
        val tenths = (s * 10f).roundToInt()
        if (tenths != pillTenths) {
            pillTenths = tenths
            pillText = "${tenths / 10}.${tenths % 10}x"
        }
        onChanged?.invoke()
    }

    private fun writeToSurface() {
        val v = surface ?: return
        v.scaleX = scale
        v.scaleY = scale
        v.translationX = offsetX
        v.translationY = offsetY
    }

    private fun showPill() {
        pillTenths = (scale * 10f).roundToInt()
        pillText = "${pillTenths / 10}.${pillTenths % 10}x"
        pillVisible = true
    }
}

/** Top edge of a base picture [frameTop]..[frameBottom] after the surface is scaled about its centre and shifted. */
internal fun zoomRenderedTop(frameTop: Float, frameBottom: Float, scale: Float, offset: Float): Float =
    (frameTop + frameBottom) / 2f + offset - (frameBottom - frameTop) * scale / 2f

/** Bottom edge, see [zoomRenderedTop]. */
internal fun zoomRenderedBottom(frameTop: Float, frameBottom: Float, scale: Float, offset: Float): Float =
    (frameTop + frameBottom) / 2f + offset + (frameBottom - frameTop) * scale / 2f
