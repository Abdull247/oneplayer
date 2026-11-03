package com.player1.app.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.sqrt

/** Share of the centre play button's diameter that rises past the bar's edge. */

const val PlayButtonRaiseFraction = 0.29f

/** Free space between the play button and the glass that curves around it. */
val PlayButtonNotchGap: Dp = 5.dp

/**
 * Geometry of the concave notch cut into a bar's edge around the play button, in px along the edge ([u], from the
 * edge's start) and depth ([v], into the bar). The button circle (radius [buttonRadius]) has its centre [centreDepth]
 * inside the bar edge (= radius - raise); the notch follows a circle [gap] larger, meeting the edge at +-[halfChord]
 * from [centreU] and eased in by a fillet of [fillet] px along the edge.
 */
data class NotchGeometry(val centreU: Float, val buttonRadius: Float, val raise: Float, val gap: Float, val fillet: Float) {
    val notchRadius: Float get() = buttonRadius + gap
    val centreDepth: Float get() = buttonRadius - raise
    /** Half the length of the edge the notch cuts away (before the fillets). */
    val halfChord: Float get() = sqrt((notchRadius * notchRadius - centreDepth * centreDepth).coerceAtLeast(0f))
    /** Deepest point of the notch below the edge. */
    val depth: Float get() = centreDepth + notchRadius
    /** Angle (degrees, y down, 0 = +u, clockwise positive) of the notch circle where it meets the edge on the left and right. */
    val leftAngle: Float get() = Math.toDegrees(atan2(-centreDepth, -halfChord).toDouble()).toFloat()
    val rightAngle: Float get() = Math.toDegrees(atan2(-centreDepth, halfChord).toDouble()).toFloat()
    val filletAngle: Float get() = Math.toDegrees((fillet / notchRadius).toDouble()).toFloat()
}

/**
 * Rounded bar [length] x [thickness] (corner radius [corner], 0 for square ends) with its top edge (v = 0) dipping around
 * the notch described by [notch]. Canonical orientation: the notch is on the edge along u at v = 0, the bar extends to +v.
 */
fun notchedBarPath(length: Float, thickness: Float, corner: Float, notch: NotchGeometry): Path {
    val c = corner.coerceAtMost(minOf(length, thickness) / 2f)
    val cx = notch.centreU
    val hc = notch.halfChord
    val f = notch.fillet
    val r = notch.notchRadius
    val cy = notch.centreDepth
    val a0 = notch.leftAngle - notch.filletAngle
    val a1 = notch.rightAngle + notch.filletAngle
    fun onCircle(deg: Float): Pair<Float, Float> {
        val rad = Math.toRadians(deg.toDouble())
        return (cx + r * Math.cos(rad)).toFloat() to (cy + r * Math.sin(rad)).toFloat()
    }
    val start = onCircle(a0)
    val end = onCircle(a1)
    return Path().apply {
        moveTo(c, 0f)
        lineTo(cx - hc - f, 0f)
        quadraticTo(cx - hc, 0f, start.first, start.second)
        // counter-clockwise (negative sweep) from the left edge point down around the bottom to the right edge point
        arcTo(Rect(cx - r, cy - r, cx + r, cy + r), a0, a1 - a0 - 360f, false)
        quadraticTo(cx + hc, 0f, cx + hc + f, 0f)
        lineTo(length - c, 0f)
        if (c > 0f) arcTo(Rect(length - 2 * c, 0f, length, 2 * c), -90f, 90f, false)
        lineTo(length, thickness - c)
        if (c > 0f) arcTo(Rect(length - 2 * c, thickness - 2 * c, length, thickness), 0f, 90f, false)
        lineTo(c, thickness)
        if (c > 0f) arcTo(Rect(0f, thickness - 2 * c, 2 * c, thickness), 90f, 90f, false)
        lineTo(0f, c)
        if (c > 0f) arcTo(Rect(0f, 0f, 2 * c, 2 * c), 180f, 90f, false)
        close()
    }
}

/**
 * Glass outline of the floating phone pill: fully rounded ends and a notch in the top edge that curves around the raised
 * play button. The notch is centred on the bar; the button circle is [buttonDiameter] with [raise] above the edge.
 */
data class NotchedBarShape(
    val buttonDiameter: Dp,
    val raise: Dp,
    val gap: Dp = PlayButtonNotchGap
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val notch = with(density) {
            NotchGeometry(size.width / 2f, buttonDiameter.toPx() / 2f, raise.toPx(), gap.toPx(), 12.dp.toPx())
        }
        return Outline.Generic(notchedBarPath(size.width, size.height, size.height / 2f, notch))
    }
}
