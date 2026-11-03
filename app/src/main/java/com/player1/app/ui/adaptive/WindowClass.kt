package com.player1.app.ui.adaptive

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class WidthClass { Compact, Medium, Expanded }

enum class HeightClass { Compact, Medium, Expanded }

/** Window size in size classes (Material breakpoints: width 600/840dp, height 480/900dp). */
data class WindowClass(val width: WidthClass, val height: HeightClass, val widthDp: Int, val heightDp: Int) {
    /** Navigation rail instead of the bottom pill. */
    val showRail: Boolean get() = showNavRail(widthDp, heightDp)
    /** Short window (landscape phone): fixed 48dp top bar, tighter bottom bars. */
    val isShort: Boolean get() = height == HeightClass.Compact
}

fun widthClassOf(widthDp: Int): WidthClass = when {
    widthDp < 600 -> WidthClass.Compact
    widthDp < 840 -> WidthClass.Medium
    else -> WidthClass.Expanded
}

fun heightClassOf(heightDp: Int): HeightClass = when {
    heightDp < 480 -> HeightClass.Compact
    heightDp < 900 -> HeightClass.Medium
    else -> HeightClass.Expanded
}

/** The rail needs room both ways: a landscape phone (wide but ~360dp tall) keeps the bottom pill. */
fun showNavRail(widthDp: Int, heightDp: Int): Boolean = widthDp >= 600 && heightDp >= 480

/** Widest a list, settings page or text column gets before it is centred. */
val ContentMaxWidth: Dp = 840.dp

/** Widest a dialog gets. */
val DialogMaxWidth: Dp = 560.dp

/** Widest a floating bar (selection, search) gets. */
val FloatingBarMaxWidth: Dp = 640.dp

/** Side padding the floating bars add around their visible surface (the cap applies to the visible width). */
val FloatingBarSidePadding: Dp = 28.dp

@Composable
fun rememberWindowClass(): WindowClass {
    val configuration = LocalConfiguration.current
    val w = configuration.screenWidthDp
    val h = configuration.screenHeightDp
    return WindowClass(widthClassOf(w), heightClassOf(h), w, h)
}

/** Number of grid columns: as many [minSize] cells as fit, never fewer than [minColumns]. */
fun adaptiveColumnCount(availableSize: Int, spacing: Int, minSize: Int, minColumns: Int): Int =
    maxOf((availableSize + spacing) / (minSize + spacing).coerceAtLeast(1), minColumns)

/** [GridCells.Adaptive] with a column floor (plain Adaptive collapses to one column in a narrow window). */
fun adaptiveGridCells(minSize: Dp = 160.dp, minColumns: Int = 2): GridCells = AdaptiveMinColumns(minSize, minColumns)

/** Value-equal so the lazy grid does not recompute its slots on every recomposition. */
class AdaptiveMinColumns(private val minSize: Dp, private val minColumns: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = adaptiveColumnCount(availableSize, spacing, minSize.roundToPx(), minColumns)
        val usable = availableSize - spacing * (count - 1)
        val base = usable / count
        val remainder = usable % count
        return List(count) { base + if (it < remainder) 1 else 0 }
    }

    override fun equals(other: Any?): Boolean =
        other is AdaptiveMinColumns && minSize == other.minSize && minColumns == other.minColumns

    override fun hashCode(): Int = 31 * minSize.hashCode() + minColumns
}

/**
 * Caps the width of this node's content at [max] and centres it in the incoming width. Placed after a scroll
 * modifier it keeps the whole width scrollable while the content column stays readable on wide windows.
 */
fun Modifier.centeredMaxWidth(max: Dp = ContentMaxWidth): Modifier = layout { measurable, constraints ->
    val cap = max.roundToPx()
    val outer = constraints.maxWidth
    if (!constraints.hasBoundedWidth || outer <= cap) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val placeable = measurable.measure(constraints.copy(minWidth = cap, maxWidth = cap))
        layout(outer, placeable.height) { placeable.place((outer - placeable.width) / 2, 0) }
    }
}
