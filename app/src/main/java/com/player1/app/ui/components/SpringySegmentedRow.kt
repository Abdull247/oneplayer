package com.player1.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import kotlin.math.roundToInt

/**
 * One option of a [SpringySegmentedRow]. [selectedTrailing] (e.g. a sort direction arrow) is shown only while the option
 * is selected, and the option grows by [SegmentGeometry.TrailingExtraDp] to fit it.
 */
@Immutable
class SegmentOption(
    val label: String,
    val icon: ImageVector? = null,
    val selectedTrailing: ImageVector? = null
)

private val SegmentHeight = 48.dp
/** Equal gap between the pill and the track on all four sides. */
private val Inset = 4.dp

/**
 * Options in a row with ONE shared selection pill behind them. The pill springs between options with [Motion.indicator]
 * and the nav indicator's stretch/squash, labels crossfade colour with it, and a selected option can grow to show a
 * trailing icon whose [trailingFlipped] state rotates with a spring. Selecting calls [onSelect] (with a tick haptic);
 * tapping the selected option calls [onReselect]. [onSelect] also gets the tapped option's centre in the root, for reveal
 * animations. Each option is a 48 dp high radio-button target.
 */
@Composable
fun SpringySegmentedRow(
    options: List<SegmentOption>,
    selectedIndex: Int,
    onSelect: (index: Int, centerInRoot: Offset) -> Unit,
    modifier: Modifier = Modifier,
    onReselect: (index: Int) -> Unit = {},
    trailingFlipped: Boolean = false,
    role: Role = Role.RadioButton
) {
    val haptics = rememberHaptics()
    val colors = rememberSegmentColors()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val held = remember { IntArray(1) }
    if (selectedIndex >= 0) held[0] = selectedIndex
    // The option chosen by a drag, held as the pill's target until the parent's selectedIndex catches up (so the pill
    // does not snap back to the old option in between)
    var pendingIndex by remember { mutableIntStateOf(-1) }
    val pendingActive = pendingIndex >= 0 && selectedIndex != pendingIndex
    LaunchedEffect(selectedIndex) { if (selectedIndex == pendingIndex) pendingIndex = -1 }
    // Finger-driven pill position (in option units) while dragging, NaN otherwise. The spring chases it, so the pill
    // follows the finger elastically and, once released, the same spring carries it from where it is to the chosen option
    val dragPos = remember { mutableFloatStateOf(Float.NaN) }
    val dragging = !dragPos.floatValue.isNaN()
    val target = if (dragging) dragPos.floatValue else if (pendingActive) pendingIndex.toFloat() else held[0].toFloat()
    val hoverIndex = if (dragging) dragPos.floatValue.roundToInt() else if (pendingActive) pendingIndex else selectedIndex
    val position = animateFloatAsState(target, Motion.indicator(), label = "segmentPosition")
    val pillAlpha = animateFloatAsState(if (selectedIndex >= 0) 1f else 0f, rememberMotion().fast(), label = "segmentPillAlpha")
    val rotation = animateFloatAsState(if (trailingFlipped) 180f else 0f, Motion.indicator(), label = "segmentArrow")
    val density = androidx.compose.ui.platform.LocalDensity.current
    val extraPx = with(density) { SegmentGeometry.TrailingExtraDp.dp.toPx() }
    val hasTrailing = options.any { it.selectedTrailing != null }
    val extra = if (hasTrailing) extraPx else 0f
    // Plain holders: only read from click handlers, so writing them must not invalidate anything
    val geo = remember { RowGeometry() }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val lastHover = remember { IntArray(1) }
    fun centerInRoot(index: Int): Offset {
        val w = SegmentGeometry.widths(geo.size.width.toFloat(), options.size, position.value, extra)
        val l = SegmentGeometry.lefts(w)
        val cx = l[index] + w[index] / 2f
        val x = if (rtl) geo.size.width - cx else cx
        return geo.root + Offset(x, geo.size.height / 2f)
    }
    // Finger x in the unmirrored row (px); options may differ in width, so it is mapped through the real widths
    val fingerX = remember { FloatArray(1) }
    fun dragWidths() = SegmentGeometry.widths(geo.size.width.toFloat(), options.size, position.value, extra)
    val dragState = rememberDraggableState { delta ->
        val totalPx = geo.size.width.toFloat()
        if (totalPx > 0f && !dragPos.floatValue.isNaN()) {
            fingerX[0] = (fingerX[0] + (if (rtl) -delta else delta)).coerceIn(0f, totalPx)
            val clamped = SegmentGeometry.positionAt(dragWidths(), fingerX[0])
            dragPos.floatValue = clamped
            val hover = clamped.roundToInt()
            if (hover != lastHover[0]) {
                lastHover[0] = hover
                haptics.tick()
            }
        }
    }

    val textUnselected = MaterialTheme.colorScheme.onSurfaceVariant
    val textSelected = MaterialTheme.colorScheme.onSurface

    Layout(
        content = {
            options.forEachIndexed { index, option ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(
                    if (index == hoverIndex) textSelected else textUnselected, rememberMotion().standard(), label = "segmentTint"
                )
                Row(
                    modifier = Modifier
                        .semantics {
                            if (selected && option.selectedTrailing != null) {
                                stateDescription = if (trailingFlipped) "Ascending" else "Descending"
                            }
                        }
                        .selectable(
                            selected = selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = role
                        ) {
                            haptics.tick()
                            pendingIndex = -1
                            if (selected) {
                                onReselect(index)
                            } else {
                                currentOnSelect(index, centerInRoot(index))
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (option.icon != null) {
                        Icon(option.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = option.label,
                        color = tint,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (option.selectedTrailing != null) {
                        // Grows from nothing as the pill arrives, so the label slides over instead of jumping
                        Row(
                            modifier = Modifier
                                .layout { measurable, constraints ->
                                    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                                    val w = (p.width * SegmentGeometry.weight(index, position.value)).roundToInt()
                                    layout(w, p.height) { p.place(0, 0) }
                                }
                                .clipToBounds()
                                .graphicsLayer { alpha = SegmentGeometry.weight(index, position.value) }
                        ) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                option.selectedTrailing,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotation.value }
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
            .onGloballyPositioned { geo.root = it.positionInRoot() }
            .selectableGroup()
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = selectedIndex >= 0 && options.size > 1,
                onDragStarted = {
                    pendingIndex = -1
                    val w = dragWidths()
                    val (pillLeft, pillWidth) = SegmentGeometry.pill(w, position.value.coerceIn(0f, (options.size - 1).toFloat()))
                    fingerX[0] = pillLeft + pillWidth / 2f
                    dragPos.floatValue = position.value.coerceIn(0f, (options.size - 1).toFloat())
                    lastHover[0] = dragPos.floatValue.roundToInt()
                },
                onDragStopped = {
                    val pos = dragPos.floatValue
                    if (!pos.isNaN()) {
                        val hover = pos.roundToInt().coerceIn(0, options.size - 1)
                        held[0] = hover
                        dragPos.floatValue = Float.NaN
                        if (hover != currentSelected) {
                            pendingIndex = hover
                            haptics.confirm()
                            currentOnSelect(hover, centerInRoot(hover))
                        }
                    }
                }
            )
            .drawBehind {
                val total = size.width
                val track = CornerRadius(SegmentGeometry.trackRadius(size.height))
                drawRoundRect(color = colors.track, size = size, cornerRadius = track)
                if (options.isEmpty() || pillAlpha.value <= 0f) return@drawBehind
                val widths = SegmentGeometry.widths(total, options.size, position.value, extra)
                val stretch = navIndicatorStretch(position.value, target)
                // Never larger than the track and never outside it, so nothing needs clipping
                val r = SegmentGeometry.pillRect(widths, position.value, stretch, total, size.height, Inset.toPx())
                val left = if (rtl) SegmentGeometry.mirror(r.left, r.width, total) else r.left
                val topLeft = Offset(left, r.top)
                val pillSize = Size(r.width, r.height)
                val corner = CornerRadius(r.height / 2f)
                drawRoundRect(colors.pill.fill, topLeft, pillSize, corner, alpha = pillAlpha.value)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(colors.pill.innerShadow, Color.Transparent),
                        startY = topLeft.y,
                        endY = topLeft.y + r.height * NavIndicatorSpec.ShadowDepth
                    ),
                    topLeft = topLeft, size = pillSize, cornerRadius = corner, alpha = pillAlpha.value
                )
            }
    ) { measurables, constraints ->
        // Unbounded width (e.g. inside a horizontal scroller): fall back to a minimum touch width per option
        val total = if (constraints.hasBoundedWidth) constraints.maxWidth
        else maxOf(constraints.minWidth, measurables.size * SegmentHeight.roundToPx())
        // The position only affects widths when a trailing icon needs room, so plain rows do not re-measure per frame
        val widths = SegmentGeometry.widths(total.toFloat(), measurables.size, if (extra != 0f) position.value else 0f, extra)
        val lefts = SegmentGeometry.lefts(widths)
        val minH = SegmentHeight.roundToPx()
        val placeables = measurables.mapIndexed { i, m ->
            val w = widths[i].roundToInt().coerceAtLeast(0)
            m.measure(Constraints(minWidth = w, maxWidth = w, minHeight = minH))
        }
        val h = placeables.maxOfOrNull { it.height } ?: minH
        geo.size = androidx.compose.ui.unit.IntSize(total, h)
        layout(total, h) {
            placeables.forEachIndexed { i, p ->
                val x = if (rtl) total - lefts[i].roundToInt() - p.width else lefts[i].roundToInt()
                p.place(x, (h - p.height) / 2)
            }
        }
    }
}

private class RowGeometry {
    var root: Offset = Offset.Zero
    var size: androidx.compose.ui.unit.IntSize = androidx.compose.ui.unit.IntSize.Zero
}

private class SegmentColors(val pill: NavIndicatorColors, val track: Color)

@Composable
private fun rememberSegmentColors(): SegmentColors {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    return remember(onSurface, isDark, primary) {
        SegmentColors(navIndicatorColors(onSurface, isDark, primary), onSurface.copy(alpha = if (isDark) 0.06f else 0.05f))
    }
}
