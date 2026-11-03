package com.player1.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.ui.motion.Motion
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * Pure maths of the elastic switch thumb, kept free of Compose so it can be unit-tested. All lengths are in dp
 * (or px, as long as the caller is consistent); progress 0 = off, 1 = on, and may overshoot while the spring settles.
 */
object SwitchMorph {
    const val TrackWidth = 52f
    const val TrackHeight = 32f
    const val ThumbDiameter = 22f
    const val ThumbInset = 5f

    /** Press squash: wider and shorter by this fraction at full squash. */
    const val SquashAmount = 0.10f
    /** Extra vertical thinning at full stretch, so a stretched thumb keeps roughly the same volume. */
    const val StretchThin = 0.14f
    /** Overshoot cap for geometry, so the thumb never leaves the canvas. */
    const val MaxOvershoot = 0.18f
    /** Progress overshoot at which the drag rubber band saturates. */
    const val RubberLimit = 0.18f

    /** Thumb centre travel: from the inset plus radius to the far side. */
    val minCenterX: Float get() = ThumbInset + ThumbDiameter / 2f
    val maxCenterX: Float get() = TrackWidth - ThumbInset - ThumbDiameter / 2f
    val travel: Float get() = maxCenterX - minCenterX

    fun centerX(progress: Float): Float {
        val p = progress.coerceIn(-MaxOvershoot, 1f + MaxOvershoot)
        return minCenterX + (maxCenterX - minCenterX) * p
    }

    /**
     * Maps a raw finger progress (anything) to a displayed one: identity inside 0..1, and a saturating curve beyond
     * it (slope 1 at the edge, never more than [limit] past it), so dragging past the end feels like stretching rubber.
     */
    fun rubberBand(raw: Float, limit: Float = RubberLimit): Float = when {
        raw < 0f -> -limit * (1f - exp(raw / limit))
        raw > 1f -> 1f + limit * (1f - exp(-(raw - 1f) / limit))
        else -> raw
    }

    /** Where a released thumb settles: flick direction wins, otherwise the nearer end. [velocity] is progress per second. */
    fun settleTarget(shown: Float, velocity: Float, flick: Float = 1.5f): Boolean =
        if (abs(velocity) >= flick) velocity > 0f else shown >= 0.5f

    /** Thumb silhouette: horizontal extent, half height, and which way it leans (+1 toward on, -1 toward off, 0 at rest). */
    data class Thumb(val left: Float, val right: Float, val halfHeight: Float, val lean: Float) {
        val width: Float get() = right - left
        val centerX: Float get() = (left + right) / 2f
    }

    /**
     * The gummy thumb. [lead] is the progress of the edge that leads the motion and [trail] the one that lags; the
     * thumb spans from one to the other, so while they differ it stretches along its travel. [squash] (0..1) is the
     * press: about 10 % wider and shorter.
     */
    fun thumb(lead: Float, trail: Float, squash: Float): Thumb {
        val s = squash.coerceIn(0f, 1f)
        val a = centerX(lead)
        val b = centerX(trail)
        val lo = min(a, b)
        val hi = max(a, b)
        val baseW = ThumbDiameter * (1f + SquashAmount * s)
        val stretch = if (travel > 0f) ((hi - lo) / travel).coerceIn(0f, 1f) else 0f
        val h = ThumbDiameter * (1f - SquashAmount * s) * (1f - StretchThin * stretch)
        val lean = sign(lead - trail) * stretch
        return Thumb(lo - baseW / 2f, hi + baseW / 2f, h / 2f, lean)
    }

    /** Fraction (0..1) of the check mark that is drawn for a given progress. */
    fun checkFraction(progress: Float): Float = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
}

/**
 * Elastic on/off switch drawn on a [Canvas]: a capsule track and a thumb whose silhouette is a morphing path.
 * Pressing squashes the thumb, toggling stretches it along the travel (leading edge first, trailing edge lagging) and
 * lets it overshoot and settle on an underdamped spring, and dragging follows the finger with a rubber band at the ends.
 * Flat theme colours (primary when on, a translucent tint with an outline when off), no gloss.
 * [onCheckedChange] == null makes it read-only. [semanticsFromParent] keeps tap, drag and fling working but hides the
 * switch from accessibility, for rows whose own toggleable is the single labelled node; the row passes the same
 * callback. A haptic [toggle] fires whenever [checked] changes, whoever caused it.
 */
@Composable
fun P1Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    semanticsFromParent: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Finger px to switch progress: one full travel of the thumb is one unit
    val dragPerPx = 1f / with(LocalDensity.current) { SwitchMorph.travel.dp.toPx() }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    val initial = if (checked) 1f else 0f
    val lead = remember { Animatable(initial) }
    val trail = remember { Animatable(initial) }
    val squash = remember { Animatable(0f) }
    // Finger-driven progress while dragging; NaN otherwise
    var dragShown by remember { mutableFloatStateOf(Float.NaN) }
    var dragRaw by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val latestChecked by rememberUpdatedState(checked)
    val latestOnChange by rememberUpdatedState(onCheckedChange)

    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        launch { lead.animateTo(target, Motion.elastic()) }
        launch { trail.animateTo(target, Motion.elasticTrail()) }
    }
    // Haptic on every real change of the value; skipped for the first composition
    var seen by remember { mutableFloatStateOf(initial) }
    LaunchedEffect(checked) {
        val now = if (checked) 1f else 0f
        if (now != seen) {
            haptics.toggle(checked)
            seen = now
        }
    }
    LaunchedEffect(pressed, dragging) {
        squash.animateTo(if (pressed || dragging) 1f else 0f, Motion.toggle())
    }

    val checkPath = remember { Path() }
    val blobPath = remember { Path() }
    val checkSegment = remember { Path() }
    val measure = remember { PathMeasure() }

    var interactive = modifier
        .minimumInteractiveComponentSize()
        .requiredSize(SwitchMorph.TrackWidth.dp, SwitchMorph.TrackHeight.dp)
    if (onCheckedChange != null) {
        val dragState = rememberDraggableState { delta ->
            dragRaw += (if (rtl) -delta else delta) * dragPerPx
            val shown = SwitchMorph.rubberBand(dragRaw)
            val crossed = (shown >= 0.5f) != (dragShown >= 0.5f)
            if (!dragShown.isNaN() && crossed) haptics.tick()
            dragShown = shown
            scope.launch { trail.animateTo(shown, Motion.elasticTrail()) }
        }
        interactive = if (semanticsFromParent) {
            // The parent row owns the accessibility node; this switch only handles its own pointer input. The tap is
            // consumed here so the row's toggleable does not fire a second toggle.
            interactive
                .clearAndSetSemantics {}
                .pointerInput(enabled) {
                    if (enabled) {
                        detectTapGestures(
                            onPress = {
                                val press = PressInteraction.Press(it)
                                source.emit(press)
                                val released = tryAwaitRelease()
                                source.emit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                            },
                            onTap = { latestOnChange?.invoke(!latestChecked) }
                        )
                    }
                }
        } else {
            interactive.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = source,
                indication = null,
                onValueChange = { onCheckedChange(it) }
            )
        }
        interactive = interactive
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                interactionSource = source,
                onDragStarted = {
                    dragRaw = lead.value
                    dragShown = lead.value
                    dragging = true
                },
                onDragStopped = { velocityPx ->
                    val shown = dragShown.takeUnless { it.isNaN() } ?: lead.value
                    val velocity = (if (rtl) -velocityPx else velocityPx) * dragPerPx
                    val target = SwitchMorph.settleTarget(shown, velocity)
                    dragging = false
                    if (target != latestChecked) latestOnChange?.invoke(target)
                    val to = if (target) 1f else 0f
                    scope.launch {
                        lead.snapTo(shown)
                        dragShown = Float.NaN
                        lead.animateTo(to, Motion.elastic(), initialVelocity = velocity.coerceIn(-6f, 6f))
                    }
                    scope.launch { trail.animateTo(to, Motion.elasticTrail()) }
                }
            )
    }

    Canvas(interactive) {
        val u = size.width / SwitchMorph.TrackWidth // px per design unit
        val shownLead = if (dragShown.isNaN()) lead.value else dragShown
        val p01 = shownLead.coerceIn(0f, 1f)
        val alpha = if (enabled) 1f else 0.38f

        val offFill = scheme.onSurfaceVariant.copy(alpha = 0.16f)
        val trackFill = lerp(offFill, scheme.primary, p01)
        val trackStroke = lerp(scheme.outline, scheme.primary, p01)
        val thumbColor = lerp(scheme.outline, scheme.onPrimary, p01)

        val flip = rtl
        val pivot = Offset(size.width / 2f, size.height / 2f)
        val draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
            val r = size.height / 2f
            drawRoundRect(
                color = trackFill.copy(alpha = trackFill.alpha * alpha),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
            )
            val sw = 1.5f * u
            drawRoundRect(
                color = trackStroke.copy(alpha = alpha * (1f - 0.5f * p01)),
                topLeft = Offset(sw / 2f, sw / 2f),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r - sw / 2f, r - sw / 2f),
                style = Stroke(width = sw)
            )

            val t = SwitchMorph.thumb(shownLead, trail.value, squash.value)
            val cy = size.height / 2f
            val l = t.left * u
            val rt = t.right * u
            val hh = t.halfHeight * u
            val topX = (l + rt) / 2f + t.lean * 0.16f * (rt - l)
            // Four cubic arcs: an ellipse that tapers toward its tail while it stretches
            val k = 0.5523f
            val blob = blobPath.apply {
                rewind()
                moveTo(l, cy)
                cubicTo(l, cy - k * hh, topX - k * (topX - l), cy - hh, topX, cy - hh)
                cubicTo(topX + k * (rt - topX), cy - hh, rt, cy - k * hh, rt, cy)
                cubicTo(rt, cy + k * hh, topX + k * (rt - topX), cy + hh, topX, cy + hh)
                cubicTo(topX - k * (topX - l), cy + hh, l, cy + k * hh, l, cy)
                close()
            }
            drawPath(blob, color = thumbColor.copy(alpha = alpha))

            // Check mark inside the thumb, drawn in as the switch turns on
            val frac = SwitchMorph.checkFraction(shownLead)
            if (frac > 0f) {
                val cx = t.centerX * u
                checkPath.rewind()
                checkPath.moveTo(cx - 3.3f * u, cy + 0.2f * u)
                checkPath.lineTo(cx - 1.0f * u, cy + 2.5f * u)
                checkPath.lineTo(cx + 3.4f * u, cy - 2.4f * u)
                measure.setPath(checkPath, false)
                checkSegment.rewind()
                measure.getSegment(0f, measure.length * frac, checkSegment, true)
                drawPath(
                    checkSegment,
                    color = scheme.primary.copy(alpha = alpha),
                    style = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
        if (flip) scale(-1f, 1f, pivot, draw) else draw()
    }
}
