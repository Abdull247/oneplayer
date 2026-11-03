package com.player1.app.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Pure maths for the collapsing screen header (see FrostedHeader.kt); no Compose state, so it is unit-tested. */

fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Gradient stops (fraction of height to alpha) for the header fade: fully opaque down to [fadeStart], then a smoothstep
 * fall to 0 at the bottom edge, sampled at [steps] points.
 */
fun headerFadeStops(fadeStart: Float, steps: Int = 10): List<Pair<Float, Float>> {
    val start = fadeStart.coerceIn(0f, 0.99f)
    return buildList {
        add(0f to 1f)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            add((start + (1f - start) * t) to (1f - smoothstep(t)))
        }
    }
}

/** Collapse progress: 0 = extended, 1 = collapsed. A zero or negative [distancePx] (compact bar) never collapses. */
fun collapseProgress(scrollPx: Float, distancePx: Float): Float =
    if (distancePx > 0f) (scrollPx / distancePx).coerceIn(0f, 1f) else 0f

/**
 * Header scroll offset of a lazy list or grid: once the first item has scrolled out the header is fully collapsed
 * (infinity, clamped by [collapseProgress]); otherwise the first item's scroll offset.
 */
fun headerScrollPx(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int): Float =
    if (firstVisibleItemIndex > 0) Float.POSITIVE_INFINITY else firstVisibleItemScrollOffset.toFloat()

/** Header heights, both including the status bar. [expanded] equals [collapsed] in compact windows. */
data class HeaderMetrics(val collapsed: Dp, val expanded: Dp, val compact: Boolean) {
    val distance: Dp get() = expanded - collapsed
}

/**
 * Short windows (landscape phones) keep a fixed 48dp bar that never expands; otherwise a 54dp short bar and a
 * large-title header of 18% of the screen height (at least 50dp taller than the short bar).
 */
fun headerMetrics(statusBarTop: Dp, screenHeight: Dp, compact: Boolean): HeaderMetrics {
    val collapsed = statusBarTop + if (compact) 48.dp else 54.dp
    val expanded = if (compact) collapsed else (screenHeight * 0.18f).coerceAtLeast(collapsed + 50.dp)
    return HeaderMetrics(collapsed, expanded, compact)
}

/** Scale of the large title at collapse [progress] (1 = full size, [collapsedScale] = the short bar's size). */
fun titleScaleAt(progress: Float, collapsedScale: Float): Float = lerpFloat(1f, collapsedScale, progress)

/**
 * Layout width of the title row so that, once scaled by [scale], it spans [availablePx]: the text keeps its natural glyph
 * run at every progress and only gets an ellipsis when it is truly too long for the final size. Never below 1 px; an
 * unbounded constraint stays unbounded.
 */
fun titleLayoutWidthPx(availablePx: Int, scale: Float): Int =
    if (availablePx == Int.MAX_VALUE || scale <= 0f) availablePx
    else kotlin.math.ceil(availablePx / scale).toLong().coerceIn(1L, Int.MAX_VALUE.toLong() - 1).toInt()
