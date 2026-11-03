package com.player1.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable as plainClickable
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.player1.app.ui.adaptive.DialogMaxWidth
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource as libHazeSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars

val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

object FrostedGlassTracker {
    // Counts all live glass elements (popups, header, rail), not just popups
    var activeGlassCount by mutableStateOf(0)
}

/** The frosted-glass recipe shared by every tier (DESIGN_STANDARDS). */
object FrostedGlassSpec {
    const val NoiseFactor = 0.1f
    /** Extra tint when no blur is available (no HazeState). */
    const val FallbackExtraTint = 0.15f
    /** Extra Surface tint over video on API < 31, where the blur can be weaker. */
    const val LegacyOverVideoExtraTint = 0.10f
}

/** Haze blurs the backdrop at this fraction of its resolution: half the GPU work, invisible at 24 dp+ blur radii. */
const val BlurInputScale = 0.5f

/** Glass tiers: call sites pick a tier, never a raw opacity. */
enum class GlassTier(val tint: Float, val border: Float, val blur: Dp) {
    /** Nav pill and rail, top bars, headers, selection bar, search bar. */
    Bars(tint = 0.38f, border = 0.12f, blur = 24.dp),
    /** Dialogs, menus, popups, centre play/pause flash, volume/brightness/seek pills, side panels. Heavier blur than Bars. */
    Surface(tint = 0.62f, border = 0.18f, blur = 40.dp)
}

/** Light theme: the Bars tier is a much stronger white veil with a crisper edge, so bars and cards stay bright over a grey blur. */
const val LightBarsTint = 0.68f
const val LightBarsBorder = 0.30f

/** Border alpha of [tier] in the given mode (light Bars is stronger than dark). */
fun glassBorderAlpha(tier: GlassTier, isDark: Boolean): Float =
    if (!isDark && tier == GlassTier.Bars) LightBarsBorder else tier.border

/** Tint alpha of [tier] in the given mode (light Bars is 0.68, dark unchanged). */
fun glassTierTint(tier: GlassTier, isDark: Boolean): Float =
    if (!isDark && tier == GlassTier.Bars) LightBarsTint else tier.tint

/** The colour a Bars-tier glass shows over [backdrop]: the tint veil, then the theme hint, composited. Pure, for contrast checks. */
fun effectiveGlassColor(backdrop: Color, primary: Color, isDark: Boolean, tier: GlassTier = GlassTier.Bars): Color {
    val tint = (if (isDark) Color.Black else Color.White).copy(alpha = glassTierTint(tier, isDark))
    val hint = if (tier == GlassTier.Bars) themeHintColor(primary, isDark) else Color.Transparent
    return hint.compositeOver(tint.compositeOver(backdrop.copy(alpha = 1f)))
}

/** True while glass is drawn over the video; adds extra Surface tint on API < 31. Provided by the player screen. */
val LocalGlassOverVideo = staticCompositionLocalOf { false }

/** Tint alpha for [tier]; Surface gets +0.10 over video on API < 31. Light Bars uses the stronger [LightBarsTint]. */
fun glassTintAlpha(tier: GlassTier, overVideo: Boolean, sdkInt: Int, isDark: Boolean = true): Float =
    if (tier == GlassTier.Surface && overVideo && sdkInt < 31) tier.tint + FrostedGlassSpec.LegacyOverVideoExtraTint
    else glassTierTint(tier, isDark)

/**
 * Custom haze source modifier that forces draw invalidation
 * when the count of active popups changes, forcing Compose to redraw and clear 
 * any leftover blur backdrops.
 */
fun Modifier.hazeSource(hazeState: HazeState?): Modifier = this.then(
    if (hazeState != null) {
        Modifier
            .drawWithContent {
                // Read activeGlassCount in draw phase to force redraw on popup toggle
                val dummy = FrostedGlassTracker.activeGlassCount
                drawContent()
            }
            .libHazeSource(hazeState)
    } else {
        Modifier
    }
)

/**
 * Reusable frosted glass modifier for background elements using dev.chrisbanes.haze.
 */
@Composable
fun Modifier.frostedGlass(
    hazeState: HazeState?,
    tier: GlassTier,
    shape: Shape = RoundedCornerShape(24.dp),
    borderWidth: Dp = 1.dp,
    transitionAlpha: Float = 1f
): Modifier {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val baseTint = if (isDark) Color.Black else Color.White
    val backdrop = MaterialTheme.colorScheme.background
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = glassBorderAlpha(tier, isDark))
    val opacity = glassTintAlpha(tier, LocalGlassOverVideo.current, android.os.Build.VERSION.SDK_INT, isDark)
    // Very slight theme-colour hint on the Bars tier (nav, headers, selection bar); Surface tier stays neutral
    val hint = if (tier == GlassTier.Bars) themeHintColor(MaterialTheme.colorScheme.primary, isDark) else Color.Transparent


    if (hazeState != null) {
        androidx.compose.runtime.DisposableEffect(hazeState) {
            FrostedGlassTracker.activeGlassCount++
            onDispose {
                FrostedGlassTracker.activeGlassCount--
            }
        }
    }

    return this.then(
        if (hazeState != null) {
            Modifier
                .clip(shape)
                .hazeEffect(state = hazeState) {
                    // Opaque backdrop inside the blurred layer, otherwise sharp content shows through
                    backgroundColor = backdrop.copy(alpha = transitionAlpha)
                    tints = listOf(HazeTint(baseTint.copy(alpha = opacity * transitionAlpha)), HazeTint(hint.copy(alpha = hint.alpha * transitionAlpha)))
                    blurRadius = tier.blur * transitionAlpha
                    noiseFactor = FrostedGlassSpec.NoiseFactor * transitionAlpha
                    inputScale = HazeInputScale.Fixed(BlurInputScale)
                }
                .then(
                    if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor.copy(alpha = borderColor.alpha * transitionAlpha), shape)
                    else Modifier
                )
        } else {
            // Fallback to transparent tint if HazeState is not present
            Modifier
                .clip(shape)
                .background(baseTint.copy(alpha = (opacity + FrostedGlassSpec.FallbackExtraTint).coerceAtMost(1f) * transitionAlpha))
                .background(hint.copy(alpha = hint.alpha * transitionAlpha))
                .then(
                    if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor.copy(alpha = borderColor.alpha * transitionAlpha), shape)
                    else Modifier
                )
        }
    )
}

/**
 * Reusable container that applies a premium frosted glass background.
 */
@Composable
fun FrostedGlassContainer(
    tier: GlassTier,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val hazeState = LocalHazeState.current
    Box(
        modifier = modifier.frostedGlass(
            hazeState = hazeState,
            tier = tier,
            shape = shape,
            borderWidth = borderWidth
        ),
        content = content
    )
}

/**
 * Custom popup position provider to position context menus.
 */
private class DropdownMenuPositionProvider(
    private val contentOffset: DpOffset,
    private val density: Density
) : PopupPositionProvider {
    /** Set by the last placement: the menu opened upward, so it should grow from its bottom edge. */
    var flippedUp = false

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val xOffset = with(density) { contentOffset.x.roundToPx() }
        val yOffset = with(density) { contentOffset.y.roundToPx() }

        var x = anchorBounds.left + xOffset
        var y = anchorBounds.bottom + yOffset
        flippedUp = false

        if (x + popupContentSize.width > windowSize.width) {
            x = anchorBounds.right - popupContentSize.width - xOffset
        }
        if (x < 0) {
            x = 0
        }

        if (y + popupContentSize.height > windowSize.height) {
            val up = anchorBounds.top - popupContentSize.height - yOffset
            if (up >= 0) {
                y = up
                flippedUp = true
            } else {
                // Fits neither above nor below: keep it next to the anchor but inside the window
                y = y.coerceAtMost(windowSize.height - popupContentSize.height)
            }
        }
        if (y < 0) {
            y = 0
        }

        return IntOffset(x, y)
    }
}

/**
 * Custom double-layer-free FrostedGlassAlertDialog.
 */
@Composable
fun FrostedGlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    properties: DialogProperties = DialogProperties()
) {
    FrostedGlassPopup(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = shape,
        properties = properties,
        contentPadding = 24.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (icon != null) {
                Box(modifier = Modifier.padding(bottom = 16.dp)) {
                    icon()
                }
            }
            if (title != null) {
                Box(modifier = Modifier.padding(bottom = 16.dp)) {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.headlineSmall
                    ) {
                        title()
                    }
                }
            }
            if (text != null) {
                Box(modifier = Modifier.padding(bottom = 24.dp)) {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium
                    ) {
                        text()
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (dismissButton != null) {
                    dismissButton()
                    Spacer(modifier = Modifier.width(8.dp))
                }
                confirmButton()
            }
        }
    }
}

/**
 * Surface-tier glass popup window shared by the dialogs: centred, scale/fade in and out (see below).
 * [maxHeightMargin] caps the content to the window height minus that margin (for scrollable popups);
 * [maxWidth] is the outer width limit including the 16 dp side margins.
 */
@Composable
fun FrostedGlassPopup(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    properties: DialogProperties = DialogProperties(),
    contentPadding: androidx.compose.ui.unit.Dp = 24.dp,
    maxWidth: androidx.compose.ui.unit.Dp = DialogMaxWidth + 32.dp,
    maxHeightMargin: androidx.compose.ui.unit.Dp? = null,
    anchor: Alignment? = null,
    maxHeight: androidx.compose.ui.unit.Dp? = null,
    content: @Composable () -> Unit
) {
    // Enter: scale 0.92 -> 1 + fade (Standard). Exit (back / outside tap): 0.96 + fade (160 ms), then the caller is told.
    // Buttons dismiss by the caller removing this composable (the window just disappears; platform animations are off).
    val motion = rememberMotion()
    val transitionState = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
    val currentOnDismiss by androidx.compose.runtime.rememberUpdatedState(onDismissRequest)
    androidx.compose.runtime.LaunchedEffect(transitionState.currentState, transitionState.targetState) {
        if (!transitionState.currentState && !transitionState.targetState) currentOnDismiss()
    }
    val transition = androidx.compose.animation.core.rememberTransition(transitionState, label = "dialog")
    val progress by transition.animateFloat(
        transitionSpec = { if (targetState) motion.standardEnter() else motion.popupExit() },
        label = "dialogProgress"
    ) { if (it) 1f else 0f }

    // Anchored mode (side panel): the window spans the screen so the panel can sit at an edge; the platform
    // outside-touch dismissal no longer applies, so a tap on the empty area dismisses instead.
    val anchored = anchor != null
    // The panel grows from the corner/edge it is docked to
    val anchorOrigin = when (anchor) {
        Alignment.TopEnd -> TransformOrigin(1f, 0f)
        Alignment.BottomEnd -> TransformOrigin(1f, 1f)
        Alignment.TopStart -> TransformOrigin(0f, 0f)
        Alignment.BottomStart -> TransformOrigin(0f, 1f)
        Alignment.CenterStart -> TransformOrigin(0f, 0.5f)
        else -> TransformOrigin(1f, 0.5f)
    }
    Dialog(
        onDismissRequest = { transitionState.targetState = false },
        properties = if (anchored) DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            usePlatformDefaultWidth = false
        ) else properties
    ) {
        // Clear dim flags to prevent the background screen from darkening
        val dialogWindowProvider = androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider
        dialogWindowProvider?.window?.let { window ->
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            // The Compose enter/exit is the only animation; the platform window one would double it
            window.setWindowAnimations(0)
        }

        val panelContent: @Composable (Modifier) -> Unit = { panelBase ->
        Box(
            modifier = panelBase
                .graphicsLayer {
                    alpha = progress
                    val scaleFrom = if (transitionState.targetState) Motion.PopupEnterScale else Motion.PopupExitScale
                    val scale = scaleFrom + (1f - scaleFrom) * progress
                    scaleX = scale
                    scaleY = scale
                    // Side panels grow from the edge they are attached to
                    if (anchored) transformOrigin = anchorOrigin
                }
                // Fade comes from the graphicsLayer alpha above, so the glass itself stays at full transitionAlpha
                .frostedGlass(
                    hazeState = LocalHazeState.current,
                    tier = GlassTier.Surface,
                    shape = shape
                )
                .then(
                    if (maxHeightMargin == null) Modifier else Modifier.layout { measurable, c ->
                        val maxH = if (c.hasBoundedHeight) (c.maxHeight - maxHeightMargin.roundToPx()).coerceAtLeast(0) else Constraints.Infinity
                        val p = measurable.measure(c.copy(maxHeight = maxH))
                        layout(p.width, p.height) { p.place(0, 0) }
                    }
                )
                .padding(contentPadding)
        ) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurface
            ) {
                content()
            }
        }
        }

        if (anchor == null) {
            panelContent(
                modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        } else {
            val dismissInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = anchor,
                modifier = Modifier
                    .fillMaxSize()
                    .plainClickable(
                        interactionSource = dismissInteraction,
                        indication = null,
                        enabled = properties.dismissOnClickOutside,
                        onClickLabel = "Dismiss"
                    ) { transitionState.targetState = false }
                    .padding(16.dp)
            ) {
                panelContent(
                    modifier
                        .widthIn(max = maxWidth)
                        .then(if (maxHeight != null) Modifier.heightIn(max = maxHeight) else Modifier)
                        // Absorbs taps on the panel itself so they do not reach the dismiss area
                        .pointerInput(Unit) { detectTapGestures { } }
                )
            }
        }
    }
}

@Composable
fun FrostedGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val transitionState = androidx.compose.runtime.remember { androidx.compose.animation.core.MutableTransitionState(false) }
    transitionState.targetState = expanded

    var hasOpened by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (expanded) {
        hasOpened = true
    }

    androidx.compose.runtime.LaunchedEffect(transitionState.currentState, transitionState.targetState) {
        if (hasOpened && !transitionState.currentState && !transitionState.targetState) {
            onDismissFinished?.invoke()
            hasOpened = false
        }
    }

    if (transitionState.currentState || transitionState.targetState) {
        val transition = androidx.compose.animation.core.rememberTransition(transitionState, label = "dropdown")
        val motion = rememberMotion()
        val alpha by transition.animateFloat(
            transitionSpec = {
                if (targetState) motion.standardEnter() else motion.popupExit()
            },
            label = "alpha"
        ) { isVisible ->
            if (isVisible) 1f else 0f
        }

        val density = androidx.compose.ui.platform.LocalDensity.current
        val popupPositionProvider = androidx.compose.runtime.remember(offset, density) {
            DropdownMenuPositionProvider(offset, density)
        }
        androidx.compose.ui.window.Popup(
            onDismissRequest = onDismissRequest,
            popupPositionProvider = popupPositionProvider,
            properties = properties
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Column(
                    modifier = modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 112.dp)
                        .graphicsLayer {
                            this.alpha = alpha
                            // Scale follows the fade: 0.92 -> 1 on enter, 1 -> 0.96 on exit
                            val scaleFrom = if (transitionState.targetState) Motion.PopupEnterScale else Motion.PopupExitScale
                            val scale = scaleFrom + (1f - scaleFrom) * alpha
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0.5f, if (popupPositionProvider.flippedUp) 1f else 0f)
                        }
                        // The fade is the graphicsLayer alpha above; the glass parameters stay constant (no per-frame RenderEffect)
                        .frostedGlass(
                            hazeState = LocalHazeState.current,
                            tier = GlassTier.Surface,
                            shape = RoundedCornerShape(16.dp)
                        )
                        // Capped to the popup window (incoming constraints) minus 32 dp so the last row stays reachable in landscape
                        .layout { measurable, c ->
                            val maxH = if (c.hasBoundedHeight) (c.maxHeight - 32.dp.roundToPx()).coerceAtLeast(0) else Constraints.Infinity
                            val p = measurable.measure(c.copy(maxHeight = maxH))
                            layout(p.width, p.height) { p.place(0, 0) }
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    content = content
                )
            }
        }
    }
}

/**
 * Compact menu row (48 dp min touch target, 36 dp in short windows; 12 dp icon gap) with a rounded highlight.
 */
@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() }
) {
    val textColor = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant.let { if (enabled) it else it.copy(alpha = 0.38f) }
    // Short (landscape) windows: tighter rows so a long menu fits without scrolling
    val short = rememberWindowClass().isShort
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .heightIn(min = if (short) 36.dp else 48.dp)
            .padding(horizontal = 12.dp, vertical = if (short) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconColor) {
                Box(modifier = Modifier.padding(end = 12.dp)) { leadingIcon() }
            }
        }
        CompositionLocalProvider(
            LocalContentColor provides textColor,
            LocalTextStyle provides MaterialTheme.typography.bodyLarge
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) { text() }
        }
        if (trailingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconColor) {
                Box(modifier = Modifier.padding(start = 12.dp)) { trailingIcon() }
            }
        }
    }
}

/**
 * Bottom gap under the floating nav pill. 24dp normally; lifted above the system navigation bar when
 * that bar is taller than the gesture handle (3-button navigation), so the pill never overlaps it.
 */
@Composable
fun floatingBarBottomGap(): Dp {
    val navInset = WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val rest = if (rememberWindowClass().isShort) 12.dp else 24.dp
    return if (navInset > 24.dp) navInset + 8.dp else rest
}

/** Height of the floating pill and selection bar; smaller in short windows (landscape phones). */
@Composable
fun floatingBarHeight(): Dp = if (rememberWindowClass().isShort) 56.dp else 64.dp

/** Diameter of the raised centre play button on the floating pill. */
@Composable
fun floatingBarRaisedButtonSize(): Dp = if (rememberWindowClass().isShort) 50.dp else 58.dp

/** How far the raised centre play button rises past the bar edge ([PlayButtonRaiseFraction] of its diameter). */
@Composable
fun floatingBarRaise(): Dp = floatingBarRaisedButtonSize() * PlayButtonRaiseFraction

/**
 * Space the floating nav takes at the bottom of a screen: pill, its gap to the screen edge and the raised play button.
 * The one constant screens (list/scroll bottom padding, vault keypad) and the mini player overlay clear.
 */
@Composable
fun floatingBarReserve(): Dp = floatingBarHeight() + floatingBarBottomGap() + floatingBarRaise()

/** Space above the floating pill and selection bar. */
@Composable
fun floatingBarTopGap(): Dp = if (rememberWindowClass().isShort) 8.dp else 24.dp
