package com.player1.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import com.player1.app.R
import com.player1.app.ui.icons.P1Logo

/** When the branded intro runs: once per process, on a plain launch, with animations on. */
object BrandIntroGate {
    private var decided = false

    /** Pure rule, see [take]. */
    fun shouldShow(restoredState: Boolean, viewIntent: Boolean, animationsOn: Boolean, alreadyDecided: Boolean): Boolean =
        !alreadyDecided && !restoredState && !viewIntent && animationsOn

    /** Longest the system splash is held for the theme settings (they are normally read synchronously, so it is not reached). */
    const val SplashHoldMaxMs = 400L

    /** Keep the system splash while the theme is unknown, but never longer than [SplashHoldMaxMs]. */
    fun holdSplash(themeReady: Boolean, elapsedMs: Long): Boolean = !themeReady && elapsedMs < SplashHoldMaxMs

    /** Main thread only. The first call in a process decides; every later call (a recreated activity) gets false. */
    fun take(restoredState: Boolean, viewIntent: Boolean, animationsOn: Boolean): Boolean {
        val show = shouldShow(restoredState, viewIntent, animationsOn, decided)
        decided = true
        return show
    }
}

/** Length of the whole intro in ms (at animator scale 1). */
const val BrandIntroTotalMs = BrandIntroTimeline.TotalMs

/** Opacity of the accent over the surface for the lockup's circle (as [OnePlayMark] with a circle). */
private const val CircleTintAlpha = 0.13f

/**
 * Full-screen branded intro. It opens on the system splash's background (the splash itself shows no logo), settles to the
 * app theme's background only if that differs, then the circle mark scales in at the centre, already in the theme colours
 * (accent = primary, base = onSurface, circle = primary tint). "one" and "layer" then slide out of the mark while the mark's
 * pole extends downwards into the stem of the p: "oneplayer". The lockup holds, then the letters and stem retract into the mark,
 * which shrinks along an arc onto the real nav button reported through [landing] (the background fades out to the app beneath)
 * and hands over to it. Without a landing spot it fades out instead. A tap or Back ends it at once, with the real button shown.
 * [onFinished] is called when it is gone and the content below is fully visible. Everything is drawn from one clock read in
 * the draw phase, so it never recomposes per frame. No colour is interpolated except the background.
 */
@Composable
fun BrandIntro(landing: BrandLanding?, onFinished: () -> Unit) {
    val finished = rememberUpdatedState(onFinished)
    val colors = MaterialTheme.colorScheme
    val splashBackground = colorResource(R.color.splash_background)
    val startMs = remember { BrandIntroTimeline.startMs(splashBackground != colors.background) }
    val clock = remember { Animatable(startMs.toFloat()) }
    val fade = remember { Animatable(1f) }
    var skipped by remember { mutableStateOf(false) }
    var fallback by remember { mutableStateOf(false) }
    var windowOffset by remember { mutableStateOf(Offset.Zero) }

    // The real button follows this clock, so the hand-over is on the very frame the intro draws its last
    DisposableEffect(landing) {
        landing?.drive { if (skipped || fallback) 1f else BrandIntroTimeline.reveal(clock.value) }
        onDispose { landing?.finish() }
    }
    LaunchedEffect(Unit) {
        val land = BrandIntroTimeline.LandStartMs
        clock.animateTo(land.toFloat(), tween(land - startMs, easing = LinearEasing))
        if (landing?.bounds == null) {
            // Nothing to land on (no navbar shown): fade out
            fallback = true
            fade.animateTo(0f, tween(BrandIntroTimeline.FadeMs))
        } else {
            clock.animateTo(BrandIntroTimeline.TotalMs.toFloat(), tween(BrandIntroTimeline.TotalMs - land, easing = LinearEasing))
        }
        landing?.finish()
        finished.value()
    }
    LaunchedEffect(skipped) {
        if (skipped) {
            landing?.finish()
            finished.value()
        }
    }
    BackHandler { skipped = true }
    val paint = remember { Paint() }

    val one = rememberVectorPainter(P1Logo.WordmarkOne)
    val layer = rememberVectorPainter(P1Logo.WordmarkLayer)
    val markBase = rememberVectorPainter(P1Logo.Base)
    val markAccent = rememberVectorPainter(P1Logo.Accent)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val lockupUnit = BrandIntroTimeline.lockupUnit(screenWidthDp, LocalConfiguration.current.screenHeightDp.toFloat())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .onGloballyPositioned { windowOffset = it.positionInWindow() }
            .pointerInput(Unit) { detectTapGestures(onTap = { skipped = true }) }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.value
            drawRect(lerp(splashBackground, colors.background, BrandIntroTimeline.background(t)), alpha = BrandIntroTimeline.backgroundAlpha(t))
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = BrandIntroTimeline.markAlpha(clock.value) }) {
            val t = clock.value
            val cam = BrandIntroTimeline.camera(t)
            val unitDp = BrandIntroTimeline.lerp(BrandIntroTimeline.startUnit(), lockupUnit, cam)
            var u = unitDp * density
            var ox = BrandIntroTimeline.originX(cam, u, size.width / 2f)
            var oy = BrandIntroTimeline.originY(cam, u, size.height / 2f)
            var radius = BrandIntroTimeline.circleRadiusDp(cam, lockupUnit) * density
            var circleAlpha = 1f
            var glyphAlpha = 1f
            val base = colors.onSurface
            val accent = colors.primary

            // Landing: the mark flies from its place in the lockup to the real nav button (window px to canvas px)
            val to = landing?.bounds
            if (t > BrandIntroTimeline.TravelStartMs && to != null && !fallback) {
                val target = LandingBounds(to.centreX - windowOffset.x, to.centreY - windowOffset.y, to.markSize, to.circleRadius)
                val f = BrandIntroTimeline.landingFrame(
                    t, ox + P1Logo.MARK_CENTRE_X * u, oy + P1Logo.MARK_CENTRE_Y * u, u, radius, target, landing.targetAlpha
                )
                u = f.unit
                ox = f.centreX - P1Logo.MARK_CENTRE_X * u
                oy = f.centreY - P1Logo.MARK_CENTRE_Y * u
                radius = f.radius
                circleAlpha = f.circleAlpha
                glyphAlpha = f.glyphAlpha
            }

            scale(BrandIntroTimeline.markScale(t), pivot = Offset(size.width / 2f, size.height / 2f)) {
                // Circle behind the mark: the start circle, growing into the branding frame's circle
                val centre = Offset(ox + P1Logo.MARK_CENTRE_X * u, oy + P1Logo.MARK_CENTRE_Y * u)
                val ring = 5f * radius / 210f
                drawCircle(colors.primary.copy(alpha = CircleTintAlpha).compositeOver(colors.surface), radius, centre, alpha = circleAlpha)
                drawCircle(accent.copy(alpha = 0.5f), radius - ring / 2f, centre, alpha = circleAlpha, style = Stroke(ring))

                // Letters slide out of the mark: clipped to the outside of the mark, so they appear from its edges
                val p = BrandIntroTimeline.letters(t)
                val letterAlpha = BrandIntroTimeline.letterAlpha(p)
                if (letterAlpha > 0f) {
                    val s = BrandIntroTimeline.letterScale(p)
                    val midY = P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT / 2f
                    val leftEdge = ox + P1Logo.MARK_LEFT * u
                    val rightEdge = ox + P1Logo.MARK_RIGHT * u
                    if (BrandIntroTimeline.lettersOut(t)) {
                        // Out: no clip at all, so nothing (descenders included) can be cut
                        drawLetters(one, ox, oy, u, s, edgeX = P1Logo.MARK_LEFT, midY = midY, shift = 0f, alpha = letterAlpha, tint = base)
                        drawLetters(layer, ox, oy, u, s, edgeX = P1Logo.MARK_RIGHT, midY = midY, shift = 0f, alpha = letterAlpha, tint = base)
                    } else {
                        clipRect(right = leftEdge) {
                            drawLetters(one, ox, oy, u, s, edgeX = P1Logo.MARK_LEFT, midY = midY, shift = BrandIntroTimeline.OneTravel * (1f - p), alpha = letterAlpha, tint = base)
                        }
                        clipRect(left = rightEdge) {
                            drawLetters(layer, ox, oy, u, s, edgeX = P1Logo.MARK_RIGHT, midY = midY, shift = -BrandIntroTimeline.LayerTravel * (1f - p), alpha = letterAlpha, tint = base)
                        }
                    }
                }

                // The mark (play frame shifted into the wordmark frame) and the growing stem of the p
                val markSize = Size(P1Logo.VIEWPORT * u, P1Logo.VIEWPORT * u)
                val markX = ox + (P1Logo.VIEWPORT_X + P1Logo.WORD_DX) * u
                val markY = oy + (P1Logo.VIEWPORT_Y + P1Logo.WORD_DY) * u
                // Hand-over to a dimmed button: both layers are faded as one group
                val grouped = glyphAlpha < 1f
                if (grouped) {
                    paint.alpha = glyphAlpha
                    drawContext.canvas.saveLayer(Rect(Offset(markX, markY), markSize), paint)
                }
                translate(markX, markY) {
                    with(markAccent) { draw(markSize, colorFilter = ColorFilter.tint(accent)) }
                    with(markBase) { draw(markSize, colorFilter = ColorFilter.tint(base)) }
                }
                if (grouped) drawContext.canvas.restore()
                // Once retracted the plain mark is all that is left (no cap dot that the real button does not have)
                if (t < BrandIntroTimeline.LandStartMs + BrandIntroTimeline.RetractStemMs) {
                    val stemEnd = BrandIntroTimeline.stemEndY(BrandIntroTimeline.stem(t))
                    drawLine(
                        color = base,
                        start = Offset(ox + P1Logo.STEM_X * u, oy + P1Logo.STEM_START_Y * u),
                        end = Offset(ox + P1Logo.STEM_X * u, oy + stemEnd * u),
                        strokeWidth = P1Logo.STROKE * u,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

/** One word block, shifted by [shift] units and scaled by [s] about ([edgeX], [midY]) in wordmark-frame units. */
private fun DrawScope.drawLetters(
    painter: Painter,
    ox: Float,
    oy: Float,
    u: Float,
    s: Float,
    edgeX: Float,
    midY: Float,
    shift: Float,
    alpha: Float,
    tint: Color
) {
    val left = edgeX + (P1Logo.WORD_X0 + shift - edgeX) * s
    val top = midY + (P1Logo.WORD_Y0 - midY) * s
    translate(ox + left * u, oy + top * u) {
        with(painter) {
            draw(Size(P1Logo.WORDMARK_WIDTH * s * u, P1Logo.WORDMARK_HEIGHT * s * u), alpha = alpha, colorFilter = ColorFilter.tint(tint))
        }
    }
}
