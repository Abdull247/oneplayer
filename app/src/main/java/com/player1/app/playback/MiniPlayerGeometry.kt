package com.player1.app.playback

import kotlin.math.max
import kotlin.math.min

/** The four resting places of the in-app mini player. Physical sides (not start/end): the layout does not mirror. */
enum class MiniCorner { TopLeft, TopRight, BottomLeft, BottomRight }

data class MiniSize(val width: Float, val height: Float)

/** Top-left position of the mini player in its container. Units are whatever the caller uses (px or dp), consistently. */
data class MiniPos(val x: Float, val y: Float)

/** Space the mini player must keep clear on each side of its container (system bars, header, nav pill or rail), margin excluded. */
data class MiniInsets(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Range the top-left corner of the mini player may take. Never inverted: [maxX] >= [minX] and [maxY] >= [minY]. */
data class MiniBounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)

/** Pure sizing and snapping rules of the mini player (unit-tested; the composable only feeds them numbers). */
object MiniPlayerSpec {
    /** Video width on phones, dp. */
    const val PhoneWidthDp = 200f
    /** Video width on tablets (window at least [TabletBreakpointDp] wide), dp. */
    const val TabletWidthDp = 300f
    const val TabletBreakpointDp = 600f
    /** The mini player never takes more than this share of the window width. */
    const val MaxWindowShare = 0.6f
    /** A portrait video is [PortraitHeightFactor] times the base width tall (a 9:16 clip is then about 0.7 of the base wide). */
    const val PortraitHeightFactor = 1.25f
    const val MinAspect = 0.42f
    const val MaxAspect = 2.38f
    const val DefaultAspect = 16f / 9f
    /** Gap kept between the mini player and the insets, dp. */
    const val MarginDp = 12f
    /** Seconds of fling velocity added to the release position when choosing the corner. */
    const val FlingProjectionSec = 0.12f
}

/** Width of the video part: 200 dp on phones, 300 dp from 600 dp windows, at most 60% of the window. */
fun miniBaseWidth(windowWidthDp: Float): Float {
    val base = if (windowWidthDp >= MiniPlayerSpec.TabletBreakpointDp) MiniPlayerSpec.TabletWidthDp else MiniPlayerSpec.PhoneWidthDp
    return min(base, max(0f, windowWidthDp) * MiniPlayerSpec.MaxWindowShare)
}

/**
 * Size of the video part for a display [aspect] (width / height; unknown or absurd values fall back to 16:9 or are
 * clamped): landscape and square videos are [baseWidth] wide, portrait ones are taller than wide. The result is scaled
 * down (same aspect) to fit [maxWidth] x [maxHeight].
 */
fun miniPlayerSize(aspect: Float, baseWidth: Float, maxWidth: Float = Float.MAX_VALUE, maxHeight: Float = Float.MAX_VALUE): MiniSize {
    val a = if (aspect.isFinite() && aspect > 0f) aspect.coerceIn(MiniPlayerSpec.MinAspect, MiniPlayerSpec.MaxAspect) else MiniPlayerSpec.DefaultAspect
    val width = if (a >= 1f) baseWidth else baseWidth * MiniPlayerSpec.PortraitHeightFactor * a
    val height = if (a >= 1f) baseWidth / a else baseWidth * MiniPlayerSpec.PortraitHeightFactor
    val fit = min(1f, min(max(0f, maxWidth) / width, max(0f, maxHeight) / height))
    return MiniSize(width * fit, height * fit)
}

/** Where the top-left corner may be so a [size] box stays inside the container, [margin] away from the [insets]. */
fun miniBounds(containerWidth: Float, containerHeight: Float, size: MiniSize, insets: MiniInsets, margin: Float): MiniBounds {
    val minX = insets.left + margin
    val minY = insets.top + margin
    // A container too small for the box pins it to the top-left of the allowed area instead of inverting the range
    val maxX = max(minX, containerWidth - insets.right - margin - size.width)
    val maxY = max(minY, containerHeight - insets.bottom - margin - size.height)
    return MiniBounds(minX, minY, maxX, maxY)
}

fun clampMiniPos(pos: MiniPos, bounds: MiniBounds): MiniPos =
    MiniPos(pos.x.coerceIn(bounds.minX, bounds.maxX), pos.y.coerceIn(bounds.minY, bounds.maxY))

fun miniCornerPos(corner: MiniCorner, bounds: MiniBounds): MiniPos = when (corner) {
    MiniCorner.TopLeft -> MiniPos(bounds.minX, bounds.minY)
    MiniCorner.TopRight -> MiniPos(bounds.maxX, bounds.minY)
    MiniCorner.BottomLeft -> MiniPos(bounds.minX, bounds.maxY)
    MiniCorner.BottomRight -> MiniPos(bounds.maxX, bounds.maxY)
}

/** The corner closest to [pos]: left or right by which half of the range x is in, top or bottom likewise for y. */
fun nearestMiniCorner(pos: MiniPos, bounds: MiniBounds): MiniCorner {
    val left = pos.x <= (bounds.minX + bounds.maxX) / 2f
    val top = pos.y <= (bounds.minY + bounds.maxY) / 2f
    return when {
        top && left -> MiniCorner.TopLeft
        top -> MiniCorner.TopRight
        left -> MiniCorner.BottomLeft
        else -> MiniCorner.BottomRight
    }
}

/**
 * The corner a released drag settles in: the release position projected [MiniPlayerSpec.FlingProjectionSec] ahead along
 * the fling velocity (units per second), clamped into the bounds, then the nearest corner. A flick towards a corner
 * therefore wins over a short drag that stopped on the other side of the middle.
 */
fun snapMiniCorner(
    pos: MiniPos,
    velocityX: Float,
    velocityY: Float,
    bounds: MiniBounds,
    projectionSec: Float = MiniPlayerSpec.FlingProjectionSec
): MiniCorner {
    val projected = MiniPos(pos.x + velocityX * projectionSec, pos.y + velocityY * projectionSec)
    return nearestMiniCorner(clampMiniPos(projected, bounds), bounds)
}
