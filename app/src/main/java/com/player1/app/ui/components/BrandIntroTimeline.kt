package com.player1.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import com.player1.app.ui.icons.P1Logo
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Where the intro's mark lands, in window px: the optical centre of the real nav mark, the side of its viewport square
 * (the box [OnePlayMark] is given), and the radius of the circle behind it (null when the real item has no circle: the rail).
 */
internal class LandingBounds(val centreX: Float, val centreY: Float, val markSize: Float, val circleRadius: Float?)

/** The landing mark at one instant: centre and unit scale (px), circle radius (px) and opacities. */
internal class LandingFrame(
    val centreX: Float,
    val centreY: Float,
    val unit: Float,
    val radius: Float,
    val circleAlpha: Float,
    val glyphAlpha: Float
)

/**
 * Pure timing and geometry of the branded intro (see [BrandIntro]). One linear clock `t` (ms) drives everything:
 * the background settles to the app theme (only when it differs from the splash background), the circle mark scales in
 * at the centre, "one" and "layer" slide out of the mark while the mark's pole grows downwards into the stem of the p,
 * the lockup holds, then the letters and stem retract into the mark, which shrinks along an arc onto the real nav button
 * (the background fades out meanwhile) and hands over to it. The logo is in its final theme colours from its first visible frame. All lengths
 * are wordmark-frame units ([P1Logo.WORD_X0] ...), converted to dp by a uniform unit scale.
 */
internal object BrandIntroTimeline {
    /** The background moves from the splash colour to the app theme's (skipped when they are equal); no logo yet. */
    const val BgMs = 150
    /** The circle mark scales and fades in at the centre. */
    const val MarkInStartMs = BgMs
    const val MarkInMs = 220
    /** The mark and circle stand at the splash size until the letters start. */
    const val HoldMs = MarkInStartMs + MarkInMs
    /** "one" and "layer" travel out of the mark. */
    const val LettersStartMs = HoldMs
    const val LettersMs = 880
    /** The pole of the mark extends into the stem of the p. */
    const val StemStartMs = LettersStartMs + 260
    const val StemMs = 640
    /** Full lockup is shown for this long before it lands in the navbar. */
    const val LockupHoldMs = 330
    const val LandStartMs = StemStartMs + StemMs + LockupHoldMs
    /** "one" and "layer" slide back into the mark, the stem retracts to the pole. */
    const val RetractLettersMs = 320
    const val RetractStemMs = 300
    /** The intro background fades out, showing the app and the navbar beneath. */
    const val BgFadeStartMs = LandStartMs + 160
    const val BgFadeMs = 400
    /** The mark shrinks and travels to the real nav button. */
    const val TravelStartMs = LandStartMs + 120
    const val TravelMs = 540
    /** The real button fades in under the mark (and the intro's circle out); the intro is gone at the end. */
    const val RevealStartMs = TravelStartMs + TravelMs
    const val RevealMs = 150
    const val TotalMs = RevealStartMs + RevealMs
    /** Fade used instead of the landing when there is no nav button to land on. */
    const val FadeMs = 250

    /** Clock value the intro starts at: past the background phase when the background needs no change. */
    fun startMs(backgroundDiffers: Boolean): Int = if (backgroundDiffers) 0 else BgMs

    /** 0..1 background blend from the splash colour to the theme colour. */
    fun background(tMs: Float): Float = progress(tMs, 0, BgMs)

    /** Opacity of the logo layer: it appears only once the background has settled. */
    fun markAlpha(tMs: Float): Float = (progress(tMs, MarkInStartMs, MarkInMs) * 2f).coerceIn(0f, 1f)

    /** Scale of the logo while it comes in (0.8 to 1, a small overshoot), 1 afterwards. */
    fun markScale(tMs: Float): Float = MarkStartScale + (1f - MarkStartScale) * easeOutBack(progress(tMs, MarkInStartMs, MarkInMs))
    const val MarkStartScale = 0.8f

    /** Diameter of the circle at the start (dp), the size the system splash icon used to have. */
    const val SplashCircleDp = 192f
    /** How far the letters start behind the mark (units): "one" to the right, "layer" to the left of their final place. */
    const val OneTravel = 300f
    const val LayerTravel = 360f
    /** Share of its final size a letter block starts at. */
    const val LetterStartScale = 0.9f
    /** Largest lockup unit scale (dp per unit); a narrow window shrinks it to keep the lockup inside. */
    const val MaxUnit = 0.40f
    const val ScreenFill = 0.92f

    fun progress(tMs: Float, startMs: Int, durationMs: Int): Float =
        ((tMs - startMs) / durationMs).coerceIn(0f, 1f)

    /** Ease-out with a small overshoot (about 2%), the spring feel of the letters. */
    fun easeOutBack(x: Float, c1: Float = 1.1f): Float {
        val c3 = c1 + 1f
        val u = x - 1f
        return 1f + c3 * u.pow(3) + c1 * u.pow(2)
    }

    /** 0..1 (1.02 at the peak) travel of the letters; back to 0 while they retract into the mark. */
    fun letters(tMs: Float): Float =
        if (tMs < LandStartMs) easeOutBack(progress(tMs, LettersStartMs, LettersMs))
        else 1f - FastOutLinearInEasing.transform(progress(tMs, LandStartMs, RetractLettersMs))

    /** 0..1 growth of the stem; back to 0 while it retracts. */
    fun stem(tMs: Float): Float =
        if (tMs < LandStartMs) FastOutSlowInEasing.transform(progress(tMs, StemStartMs, StemMs))
        else 1f - FastOutSlowInEasing.transform(progress(tMs, LandStartMs, RetractStemMs))

    /** 0..1 camera: scale and offset go from the start circle to the lockup. Never overshoots. */
    fun camera(tMs: Float): Float = FastOutSlowInEasing.transform(progress(tMs, LettersStartMs, StemStartMs + StemMs - LettersStartMs))

    /** Opacity of the intro background: 1 until the landing, then it reveals the app. */
    fun backgroundAlpha(tMs: Float): Float = 1f - progress(tMs, BgFadeStartMs, BgFadeMs)

    /** Emphasised-decelerate settle of the flight to the nav button. */
    private val TravelEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** 0..1 flight (position along the arc and size) of the mark to the nav button. */
    fun travel(tMs: Float): Float = TravelEasing.transform(progress(tMs, TravelStartMs, TravelMs))

    /** 0..1 hand-over: the real button's opacity share, 1 when the intro is gone. */
    fun reveal(tMs: Float): Float = progress(tMs, RevealStartMs, RevealMs)

    /**
     * Opacity of the intro's mark during the hand-over at [reveal] when the real button ends at [target] (1, or 0.38 while
     * nothing resumes): composited over the real mark (at [target] x [reveal]) the sum goes from 1 to [target].
     */
    fun glyphAlpha(reveal: Float, target: Float): Float =
        if (target >= 0.999f) 1f else (1f - reveal * (1f - target) / (1f - target * reveal)).coerceIn(0f, 1f)

    /** How far the arc of the flight bulges sideways, as a share of the distance. */
    const val ArcBulge = 0.2f

    /** Point at [p] on the quadratic arc from (x0, y0) to (x1, y1). */
    fun arc(x0: Float, y0: Float, x1: Float, y1: Float, p: Float): Pair<Float, Float> {
        val dx = x1 - x0
        val dy = y1 - y0
        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-3f)
        val cx = (x0 + x1) / 2f + dy / d * ArcBulge * d
        val cy = (y0 + y1) / 2f - dx / d * ArcBulge * d
        val q = 1f - p
        return Pair(q * q * x0 + 2f * q * p * cx + p * p * x1, q * q * y0 + 2f * q * p * cy + p * p * y1)
    }

    /**
     * The landing mark at [tMs]: flies from the lockup's mark ([fromX], [fromY], [fromUnit] px per unit, [fromRadius] px) to
     * [to]. Where the real item has a circle the intro's circle fades out during the hand-over, otherwise on the way.
     */
    fun landingFrame(tMs: Float, fromX: Float, fromY: Float, fromUnit: Float, fromRadius: Float, to: LandingBounds, toAlpha: Float): LandingFrame {
        val w = travel(tMs)
        val (cx, cy) = arc(fromX, fromY, to.centreX, to.centreY, w)
        val toUnit = to.markSize / P1Logo.VIEWPORT
        val r = reveal(tMs)
        val circleAlpha = if (to.circleRadius != null) 1f - r else 1f - ((w - 0.4f) / 0.6f).coerceIn(0f, 1f)
        return LandingFrame(
            centreX = cx,
            centreY = cy,
            unit = lerp(fromUnit, toUnit, w),
            radius = lerp(fromRadius, to.circleRadius ?: (P1Logo.BRAND_CIRCLE_RADIUS * toUnit), w),
            circleAlpha = circleAlpha,
            glyphAlpha = glyphAlpha(r, toAlpha)
        )
    }

    /** Letter opacity for a travel [p] (it is full a little before the letters arrive). */
    fun letterAlpha(p: Float): Float = (p * 1.8f).coerceIn(0f, 1f)

    /** Letter size for a travel [p]. */
    fun letterScale(p: Float): Float = LetterStartScale + (1f - LetterStartScale) * p.coerceIn(0f, 1.2f)

    /** End of the stem line (wordmark frame y) at growth [p]: starts at the pole's end, finishes at the lockup's stem. */
    fun stemEndY(p: Float): Float = P1Logo.STEM_START_Y + (P1Logo.STEM_END_Y - P1Logo.STEM_START_Y) * p.coerceIn(0f, 1f)

    /** dp per unit while the start circle is shown: the mark at [P1Logo.CIRCLE_MARK_SCALE] inside a 192 dp circle. */
    fun startUnit(): Float = P1Logo.CIRCLE_MARK_SCALE * SplashCircleDp / P1Logo.FRAME

    /** dp per unit of the finished lockup on a window [screenWidthDp] wide. */
    fun lockupUnit(screenWidthDp: Float, screenHeightDp: Float = Float.MAX_VALUE): Float =
        minOf(MaxUnit, ScreenFill * screenWidthDp / P1Logo.WORDMARK_WIDTH, ScreenFill * screenHeightDp / (2f * LockupHalfHeight))

    /** Centre of the wordmark viewport and the taller half of the lockup's ink (circle, letters with descenders, stem), wordmark-frame units. */
    private const val ViewportCentreY = P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT / 2f
    const val LockupHalfHeight = ViewportCentreY - (P1Logo.MARK_CENTRE_Y - P1Logo.BRAND_CIRCLE_RADIUS)

    /**
     * Bounds (left, top, right, bottom, px) of everything the finished lockup draws (circle, letters with descenders, stem with
     * its round cap) in a window of [width] x [height] px at [unit] px per unit, centred as [originX]/[originY] do at camera 1.
     */
    fun lockupInkBounds(unit: Float, width: Float, height: Float): FloatArray {
        val ox = originX(1f, unit, width / 2f)
        val oy = originY(1f, unit, height / 2f)
        val left = minOf(P1Logo.WORD_X0, P1Logo.MARK_CENTRE_X - P1Logo.BRAND_CIRCLE_RADIUS)
        val right = maxOf(P1Logo.WORD_X0 + P1Logo.WORDMARK_WIDTH, P1Logo.MARK_CENTRE_X + P1Logo.BRAND_CIRCLE_RADIUS)
        val top = minOf(P1Logo.WORD_Y0, P1Logo.MARK_CENTRE_Y - P1Logo.BRAND_CIRCLE_RADIUS)
        val bottom = maxOf(P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT, P1Logo.MARK_CENTRE_Y + P1Logo.BRAND_CIRCLE_RADIUS)
        return floatArrayOf(ox + left * unit, oy + top * unit, ox + right * unit, oy + bottom * unit)
    }

    /** True while the letters are out: they are drawn without the mark-edge clip (it is back once they retract). */
    fun lettersOut(tMs: Float): Boolean = tMs >= LettersStartMs + LettersMs && tMs < LandStartMs

    fun lerp(a: Float, b: Float, f: Float): Float = a + (b - a) * f

    /** Radius (dp) of the circle: half the start circle at the start, the branding frame's circle at the lockup's unit at the end. */
    fun circleRadiusDp(camera: Float, lockupUnit: Float): Float =
        lerp(SplashCircleDp / 2f, P1Logo.BRAND_CIRCLE_RADIUS * lockupUnit, camera)

    /**
     * Top-left offset (dp) of the wordmark frame origin so that, at [camera] 0, the mark's optical centre is at the window
     * centre ([centreX], [centreY]) and, at 1, the centre of the lockup's viewport is. [unit] is the current dp per unit.
     */
    fun originX(camera: Float, unit: Float, centreX: Float): Float {
        val start = centreX - unit * P1Logo.MARK_CENTRE_X
        val end = centreX - unit * (P1Logo.WORD_X0 + P1Logo.WORDMARK_WIDTH / 2f)
        return lerp(start, end, camera)
    }

    fun originY(camera: Float, unit: Float, centreY: Float): Float {
        val start = centreY - unit * P1Logo.MARK_CENTRE_Y
        val end = centreY - unit * (P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT / 2f)
        return lerp(start, end, camera)
    }
}
