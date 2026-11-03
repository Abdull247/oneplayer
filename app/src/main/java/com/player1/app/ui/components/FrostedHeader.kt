package com.player1.app.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.foundation.background
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.ui.adaptive.rememberWindowClass
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.icons.mirrorInRtl

/** How far the blur/tint layer extends below the header bar (drawn without taking layout space). */
private val HeaderFadeExtend = 48.dp

/** The blur and tint stay at full strength until this far above the bar's bottom edge (under the title row). */
private val HeaderFadeInset = 20.dp

/** Extra tint only directly under the title row, tapering to the Bars tint; keeps the title legible over bright content. */
private const val HeaderTitleExtraTint = 0.08f

/** Height above the fade start over which the extra title tint tapers off. */
private val HeaderTitleZone = 56.dp

/**
 * Frosted background for a screen header (status bar area plus title row): a blur and tint that are strongest under
 * the title row and decay along an eased curve over a taller, non-layout layer below the bar, so there is no visible
 * edge and the title stays legible over bright thumbnails. [barHeightPx] is the current header height in px.
 * [hazeState] must be the source wrapping the content that scrolls underneath (not an ancestor of the header itself).
 * API 33+ uses a real progressive blur; below that the same fade is a mask. Below API 31 there is no blur; a faded tint is used.
 */
@Composable
fun FrostedHeaderBackground(
    hazeState: HazeState,
    barHeightPx: () -> Float,
    modifier: Modifier = Modifier,
    collapse: () -> Float = { 0f }
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val baseTint = if (isDark) Color.Black else Color.White
    val backdrop = MaterialTheme.colorScheme.background
    val tier = GlassTier.Bars
    val tintAlpha = glassTintAlpha(tier, LocalGlassOverVideo.current, android.os.Build.VERSION.SDK_INT, isDark)
    val density = LocalDensity.current
    val extendPx = with(density) { HeaderFadeExtend.toPx() }
    val insetPx = with(density) { HeaderFadeInset.toPx() }
    val titleZonePx = with(density) { HeaderTitleZone.toPx() }

    DisposableEffect(hazeState) {
        FrostedGlassTracker.activeGlassCount++
        onDispose { FrostedGlassTracker.activeGlassCount-- }
    }

    Box(
        modifier = modifier
            // Taller than the bar, reporting only the bar's size: the fade tail overlaps the content below
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + extendPx.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .hazeEffect(state = hazeState) {
                // Opaque backdrop inside the blurred layer; the mask fades it out with the blur
                backgroundColor = backdrop
                val bar = barHeightPx()
                val total = bar + extendPx
                val fadeStart = (bar - insetPx).coerceAtLeast(0f)
                // Same Bars tint as the nav pill, slightly higher only under the title zone; fades with the mask
                val strength = 1f
                // Fully transparent when extended; blur, backdrop, tint and fade tail all fade in with the scroll progress
                alpha = collapse().coerceIn(0f, 1f)
                val titleTop = (fadeStart - titleZonePx).coerceAtLeast(0f)
                val base = baseTint.copy(alpha = tintAlpha * strength)
                val titleTint = baseTint.copy(alpha = (tintAlpha + HeaderTitleExtraTint) * strength)
                tints = listOf(
                    HazeTint(
                        Brush.verticalGradient(
                            0f to titleTint,
                            (titleTop / total).coerceIn(0f, 1f) to titleTint,
                            (fadeStart / total).coerceIn(0f, 1f) to base,
                            1f to base,
                            startY = 0f,
                            endY = total
                        )
                    )
                )
                // API < 31 has no blur: a flat tint, faded by the same mask, keeps the header frosted
                fallbackTint = HazeTint(baseTint.copy(alpha = (tintAlpha + FrostedGlassSpec.FallbackExtraTint).coerceAtMost(1f)))
                blurRadius = tier.blur
                // Noise would not fade with the mask and would leave an edge at the bottom
                noiseFactor = 0f
                mask = easedFadeBrush(fadeStart / total, Color.Black)
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    progressive = HazeProgressive.verticalGradient(
                        easing = EaseInOut,
                        startY = fadeStart,
                        startIntensity = 1f,
                        endY = total,
                        endIntensity = 0f
                    )
                }
                inputScale = HazeInputScale.Fixed(BlurInputScale)
            }
    )
}

/** Vertical brush that is [color] down to [fadeStart] (fraction of the height), then fades to transparent along a smoothstep. */
private fun easedFadeBrush(fadeStart: Float, color: Color): Brush {
    val stops = headerFadeStops(fadeStart).map { (at, a) -> at to color.copy(alpha = color.alpha * a) }
    return Brush.verticalGradient(colorStops = stops.toTypedArray())
}

/** Title bar height of the collapsed header; kept for screens that need the short bar. */
@Composable
fun frostedTopBarHeight(): Dp = if (rememberWindowClass().isShort) 48.dp else 64.dp

/** Header heights for the current window and status bar. */
@Composable
fun rememberHeaderMetrics(): HeaderMetrics {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val compact = rememberWindowClass().isShort
    return remember(statusBarTop, screenHeight, compact) { headerMetrics(statusBarTop, screenHeight, compact) }
}

/**
 * Shared collapsing header: a large title that collapses to the short bar as [progress] goes 0 -> 1. [progress] is
 * read only in layout/graphicsLayer lambdas, so scrolling never recomposes. The title is laid out once at the
 * large size and only scaled and translated (no per-frame font-size changes). Compact windows get a fixed bar.
 * [onBack], when set, makes the icon and title a back button; [actions] sit at the end of the title row.
 */
@Composable
fun CollapsingFrostedHeader(
    title: String,
    hazeState: HazeState,
    metrics: HeaderMetrics,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val density = LocalDensity.current
    val sideInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

    val collapsedPx = with(density) { metrics.collapsed.roundToPx() }
    if (metrics.compact) {
        Box(modifier = modifier.fillMaxWidth().height(metrics.collapsed)) {
            FrostedHeaderBackground(hazeState, { collapsedPx.toFloat() }, Modifier.fillMaxSize(), collapse = { 1f })
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .windowInsetsPadding(sideInsets)
                    .padding(horizontal = 24.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    BackClickLayer(onBack)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) {
                            Icon(
                                P1Icons.ArrowBack,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp).mirrorInRtl()
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                actions()
            }
        }
        return
    }

    val expandedPx = with(density) { metrics.expanded.roundToPx() }
    val titleScaleCollapsed = 20f / 32f
    val iconScaleCollapsed = 24f / 28f
    val shiftXPx = with(density) { 8.dp.toPx() }
    val shiftYPx = with(density) { 4.dp.toPx() }
    // Collapsed target (24dp icon + 8dp gap) minus where the scaled row puts the text ((28dp icon + 12dp spacer) * scale)
    val trimPx = with(density) { (24.dp + 8.dp - (28.dp + 12.dp) * titleScaleCollapsed).toPx() }
    val hasBack = onBack != null
    // Height of the unscaled title row (layout size), read in the actions' graphicsLayer to centre them on the title
    val titleHeightPx = remember { mutableIntStateOf(0) }

    // Only the container height changes with the scroll (layout phase); the title is scaled in the draw phase
    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = lerpFloat(expandedPx.toFloat(), collapsedPx.toFloat(), progress()).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, h))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
    ) {
        FrostedHeaderBackground(
            hazeState,
            { lerpFloat(expandedPx.toFloat(), collapsedPx.toFloat(), progress()) },
            Modifier.fillMaxSize(),
            collapse = progress
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(sideInsets)
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            // The row is scaled as one unit; the icon counter-scales so it ends at 24dp, the title gap is re-trimmed.
            // Its layout width is the available width / scale (layout lambda, no recomposition), so the scaled row
            // always fits the space and the text is never cut by the box it is scaled inside.
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val s = titleScaleAt(progress(), titleScaleCollapsed)
                        val maxW = titleLayoutWidthPx(constraints.maxWidth, s)
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = maxW))
                        // Report at most the real constraint: a wider result would be re-centred by the parent (shifting the title left)
                        layout(placeable.width.coerceAtMost(constraints.maxWidth), placeable.height) { placeable.place(0, 0) }
                    }
                    .onSizeChanged { titleHeightPx.intValue = it.height }
                    .graphicsLayer {
                        val p = progress()
                        val s = titleScaleAt(p, titleScaleCollapsed)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 1f)
                        translationX = if (hasBack) -shiftXPx * p else 0f
                        translationY = shiftYPx * p
                    }
            ) {
            BackClickLayer(onBack)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    Icon(
                        P1Icons.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer {
                                val p = progress()
                                val rowScale = lerpFloat(1f, titleScaleCollapsed, p)
                                val s = lerpFloat(1f, iconScaleCollapsed, p) / rowScale
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .mirrorInRtl()
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text(
                    text = title,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        // Collapsed: icon 24dp + 8dp gap (screen px), expressed in the scaled row's own space
                        if (hasBack) {
                            val p = progress()
                            val rowScale = lerpFloat(1f, titleScaleCollapsed, p)
                            translationX = trimPx * p / rowScale
                        }
                    }
                )
            }
            }
            // The actions follow the title's vertical centre: the title row is scaled about its bottom edge and then moved
            // down, so the actions row is moved by the difference between its own centre and the scaled title's centre
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .graphicsLayer {
                        val p = progress()
                        val s = titleScaleAt(p, titleScaleCollapsed)
                        val titleCentre = titleHeightPx.intValue * s / 2f - shiftYPx * p
                        translationY = if (titleHeightPx.intValue > 0) size.height / 2f - titleCentre else 0f
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions()
            }
        }
    }
}

/** The back button's touch and ripple area: rounded to itself, behind the icon and title so it never clips them. */
@Composable
private fun BoxScope.BackClickLayer(onBack: (() -> Unit)?) {
    if (onBack == null) return
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(RoundedCornerShape(16.dp))
            .semantics { contentDescription = "Back" }
            .clickable { onBack() }
    )
}

/**
 * Screen with a collapsing frosted header: content fills the screen and scrolls under the header; [content]
 * receives the top padding it must apply inside its scrollable area so the first item is not hidden at rest.
 * [scrollOffsetPx] reports the content's scroll offset (read lazily, never recomposes): the header is extended at
 * offset 0 and collapsed once the content has scrolled by the collapse distance.
 */
@Composable
fun FrostedHeaderScreen(
    title: String,
    modifier: Modifier = Modifier,
    scrollOffsetPx: () -> Float = { 0f },
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (topPadding: Dp) -> Unit
) {
    val hazeState = remember { HazeState() }
    val metrics = rememberHeaderMetrics()
    val distancePx = with(LocalDensity.current) { metrics.distance.toPx() }
    val currentOffset by rememberUpdatedState(scrollOffsetPx)

    // No background of its own: the shell's ambient background shows through
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal).union(WindowInsets.systemBars.only(WindowInsetsSides.Bottom)))
        ) {
            content(metrics.expanded)
        }

        CollapsingFrostedHeader(
            title = title,
            hazeState = hazeState,
            metrics = metrics,
            progress = { collapseProgress(currentOffset(), distancePx) },
            modifier = Modifier.align(Alignment.TopCenter),
            onBack = onBack,
            actions = actions
        )
    }
}
