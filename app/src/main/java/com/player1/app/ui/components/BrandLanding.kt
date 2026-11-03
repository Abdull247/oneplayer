package com.player1.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * Hand-over between the branded intro and the real nav button (phone: the raised Play button, rail: the Resume mark).
 * The button reports where it is and stays invisible while [reveal] is 0; the intro lands its mark there and then fades the
 * real button in. [reveal] is read in draw/graphicsLayer lambdas only. Provided through [LocalBrandLanding] while the intro runs.
 */
class BrandLanding(active: Boolean) {
    internal var bounds by mutableStateOf<LandingBounds?>(null)

    /** Opacity the real button ends at (0.38 while nothing resumes); the intro matches it. */
    var targetAlpha by mutableFloatStateOf(1f)

    private var revealSource by mutableStateOf<() -> Float>(if (active) ({ 0f }) else ({ 1f }))

    /** 0 while the real button must stay hidden, 1 once it is fully there. */
    fun reveal(): Float = revealSource()

    internal fun drive(source: () -> Float) {
        revealSource = source
    }

    /** The intro is over (or skipped): the real button is fully shown. */
    internal fun finish() {
        revealSource = { 1f }
        bounds = null
    }
}

/** Non-null only while the intro runs; the nav button reports its bounds and hides itself through it. */
val LocalBrandLanding = staticCompositionLocalOf<BrandLanding?> { null }

/**
 * Marks a nav mark box as the intro's landing spot: reports the optical centre of its box, the mark size ([markShare] of
 * the measured width) and the circle radius when [circle]. [alpha] is the opacity the button settles at.
 */
@Composable
internal fun Modifier.brandLandingTarget(landing: BrandLanding?, markShare: Float, circle: Boolean, alpha: Float): Modifier {
    if (landing == null) return this
    SideEffect { landing.targetAlpha = alpha }
    DisposableEffect(landing) { onDispose { landing.bounds = null } }
    return onGloballyPositioned { c ->
        val p = c.positionInWindow()
        val w = c.size.width.toFloat()
        landing.bounds = LandingBounds(
            centreX = p.x + w / 2f,
            centreY = p.y + c.size.height / 2f,
            markSize = w * markShare,
            circleRadius = if (circle) w / 2f else null
        )
    }
}
