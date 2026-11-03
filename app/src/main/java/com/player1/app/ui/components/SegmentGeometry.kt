package com.player1.app.ui.components

import com.player1.app.ui.screens.sortChipWidths
import kotlin.math.abs

/** Pure geometry of the row, kept free of Compose so it can be unit-tested. Lengths are px (or any consistent unit). */
internal object SegmentGeometry {
    /** Width (dp) the selected option gains to fit its trailing icon (16 dp icon plus gap). */
    const val TrailingExtraDp = com.player1.app.ui.screens.SORT_ARROW_EXTRA_DP
    /** How far past the first/last option the pill may bounce, in options. */
    const val Overshoot = NavIndicatorSpec.PillOvershoot

    /** Option centre coordinate of the pill, in option units. */
    fun clampPosition(position: Float, count: Int): Float =
        position.coerceIn(-Overshoot, (count - 1).coerceAtLeast(0) + Overshoot)

    /** Option widths for a (fractional) selection [position]: [sortChipWidths] at the two nearest options, blended. */
    fun widths(total: Float, count: Int, position: Float, extra: Float): List<Float> {
        if (count <= 0) return emptyList()
        if (extra == 0f) return List(count) { total / count }
        val p = position.coerceIn(0f, (count - 1).toFloat())
        val lo = p.toInt()
        val frac = p - lo
        val a = sortChipWidths(total, count, lo, extra)
        if (frac == 0f || lo + 1 >= count) return a
        val b = sortChipWidths(total, count, lo + 1, extra)
        return List(count) { a[it] + (b[it] - a[it]) * frac }
    }

    fun lefts(widths: List<Float>): List<Float> {
        var x = 0f
        return widths.map { w -> x.also { x += w } }
    }

    /** Pill position (option units) for a finger at [x] (unmirrored row): linear between option centres, so the pill centres on the finger. */
    fun positionAt(widths: List<Float>, x: Float): Float {
        if (widths.isEmpty()) return 0f
        val lefts = lefts(widths)
        val centers = widths.indices.map { lefts[it] + widths[it] / 2f }
        if (x <= centers.first()) return 0f
        if (x >= centers.last()) return (widths.size - 1).toFloat()
        val lo = centers.indexOfLast { it <= x }
        val span = centers[lo + 1] - centers[lo]
        return lo + if (span > 0f) (x - centers[lo]) / span else 0f
    }

    /** Left edge and width of the selection pill at [position] (blends between neighbours, then bounces past the ends by the clamped overshoot). */
    fun pill(widths: List<Float>, position: Float): Pair<Float, Float> {
        if (widths.isEmpty()) return 0f to 0f
        val lefts = lefts(widths)
        val last = widths.size - 1
        val p = clampPosition(position, widths.size)
        val base = p.coerceIn(0f, last.toFloat())
        val lo = base.toInt()
        val hi = (lo + 1).coerceAtMost(last)
        val f = base - lo
        val left = lefts[lo] + (lefts[hi] - lefts[lo]) * f
        val width = widths[lo] + (widths[hi] - widths[lo]) * f
        val beyond = p - base
        return (left + beyond * widths[if (p < 0f) 0 else last]) to width
    }

    /** Pill rectangle after the nav-indicator stretch: longer along the row by [stretch] (0..1), centred on the same spot. */
    fun stretched(left: Float, width: Float, stretch: Float): Pair<Float, Float> {
        val w = width * (1f + NavIndicatorSpec.Stretch * stretch)
        return (left + width / 2f - w / 2f) to w
    }

    /** Height multiplier for the pill at [stretch]: thinner while travelling. */
    fun squash(stretch: Float): Float = 1f - NavIndicatorSpec.Squash * stretch

    /** Pill rectangle in the track (px). */
    class PillRect(val left: Float, val top: Float, val width: Float, val height: Float)

    /** Track corner radius: fully round. The resting pill's radius is this minus the inset, so the corners are concentric. */
    fun trackRadius(trackHeight: Float): Float = trackHeight / 2f

    /**
     * The pill drawn at [position]: equal [inset] on all four sides at rest, stretched only along the travel axis (capped
     * at the widest option plus the inset), squashed only thinner (never taller than the track minus both insets), and
     * kept inside the track horizontally, so the springy overshoot can reach the track's edge but never leave it and no
     * clipping is needed (an inset pill with a full radius sits exactly inside the track's rounded end).
     */
    fun pillRect(widths: List<Float>, position: Float, stretch: Float, trackWidth: Float, trackHeight: Float, inset: Float): PillRect {
        if (widths.isEmpty() || trackWidth <= 0f || trackHeight <= 0f) return PillRect(0f, 0f, 0f, 0f)
        val (cellLeft, cellWidth) = pill(widths, position)
        val baseWidth = (cellWidth - 2f * inset).coerceAtLeast(0f)
        val (l, w) = stretched(cellLeft + inset, baseWidth, stretch.coerceIn(0f, 1f))
        val widthCap = minOf(widths.max() + inset, trackWidth)
        val width = w.coerceIn(0f, widthCap)
        val left = (l + w / 2f - width / 2f).coerceIn(0f, trackWidth - width)
        val maxHeight = (trackHeight - 2f * inset).coerceAtLeast(0f)
        val height = maxHeight * squash(stretch.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        return PillRect(left, (trackHeight - height) / 2f, width, height)
    }

    /** Option weight: 1 when the pill is exactly on it, falling linearly to 0 one option away. Drives colour and trailing icon. */
    fun weight(index: Int, position: Float): Float = (1f - abs(position - index)).coerceIn(0f, 1f)

    /** Mirrors a span inside [total] for right-to-left layouts. */
    fun mirror(left: Float, width: Float, total: Float): Float = total - left - width
}
