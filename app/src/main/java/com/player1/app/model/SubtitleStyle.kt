package com.player1.app.model

const val SUBTITLE_WHITE: Int = 0xFFFFFFFF.toInt()
const val SUBTITLE_BLACK: Int = 0xFF000000.toInt()

/** Swatches offered for subtitle text (opaque ARGB). */
val SUBTITLE_TEXT_COLORS: List<Int> = listOf(
    SUBTITLE_WHITE, 0xFFCCCCCC.toInt(), 0xFFFFEB3B.toInt(), 0xFF69F0AE.toInt(),
    0xFF18FFFF.toInt(), 0xFFFF4081.toInt(), 0xFFFF5252.toInt()
)

/** Swatches offered for the subtitle background box. */
val SUBTITLE_BACKGROUND_COLORS: List<Int> = listOf(
    SUBTITLE_BLACK, 0xFF333333.toInt(), SUBTITLE_WHITE, 0xFF0D47A1.toInt()
)

/** Swatches offered for the outline / shadow colour. */
val SUBTITLE_EDGE_COLORS: List<Int> = listOf(
    SUBTITLE_BLACK, 0xFF333333.toInt(), SUBTITLE_WHITE, 0xFFFFEB3B.toInt(), 0xFFFF5252.toInt()
)

/** [rgb] (alpha ignored) with [opacityPct] (0-100, clamped) as its alpha: the ARGB int handed to Media3 and Compose. */
fun subtitleArgb(rgb: Int, opacityPct: Int): Int {
    val alpha = (opacityPct.coerceIn(0, 100) * 255 + 50) / 100
    return (alpha shl 24) or (rgb and 0x00FFFFFF)
}

/** Same colour forced opaque; how colours are stored. */
fun opaqueSubtitleColor(rgb: Int): Int = rgb or SUBTITLE_BLACK

/** SubtitleView bottom-padding fraction at position 0 (the old default look, 0.08, plus a little safe margin). */
const val SUBTITLE_BOTTOM_FRACTION_MIN = 0.10f
/** SubtitleView bottom-padding fraction at position 1: the line's bottom sits 12% below the top edge. */
const val SUBTITLE_BOTTOM_FRACTION_MAX = 0.88f
/** Position that reproduces the old default look (BOTTOM, 20 dp). */
const val DEFAULT_SUBTITLE_POSITION = 0.05f

private const val LEGACY_REFERENCE_HEIGHT_DP = 360f
private const val LEGACY_TOP_POSITION = 0.9f

/** Lowest slider position: below 0 the line moves under the bottom safe margin and finally over the bottom edge. */
const val SUBTITLE_POSITION_MIN = -0.5f
/** Slider steps over -0.5..1 that keep the old 5% grid (and so the default 0.05). */
const val SUBTITLE_POSITION_STEPS = 29
/** Bottom fraction at [SUBTITLE_POSITION_MIN]: negative, the line's bottom sits this far below the view's bottom edge. */
const val SUBTITLE_BOTTOM_FRACTION_LOWEST = -0.03f

/**
 * Position (-0.5 lowest, 0 bottom with a small safe margin .. 1 top) -> the signed bottom fraction. Negative values
 * mean "below the bottom edge". The player does not use the negative part: see [subtitleTextBottom]. NaN counts as 0.
 */
fun subtitleBottomPaddingFraction(position: Float): Float {
    val p = if (position.isNaN()) 0f else position.coerceIn(SUBTITLE_POSITION_MIN, 1f)
    return if (p < 0f) {
        SUBTITLE_BOTTOM_FRACTION_MIN + (p / SUBTITLE_POSITION_MIN) * (SUBTITLE_BOTTOM_FRACTION_LOWEST - SUBTITLE_BOTTOM_FRACTION_MIN)
    } else {
        SUBTITLE_BOTTOM_FRACTION_MIN + p * (SUBTITLE_BOTTOM_FRACTION_MAX - SUBTITLE_BOTTOM_FRACTION_MIN)
    }
}

/**
 * Y (same coordinate space as the inputs, downwards) of the bottom edge of the subtitle text block.
 *
 * [videoTop]/[videoBottom] is the picture as drawn (it may exceed the screen in Crop, or be zoomed); only the part inside
 * `0..screenHeight` counts as the reference, so in Crop and when zoomed the reference bottom is the screen bottom.
 * From position 0 up the result is the old look: the picture's bottom minus the position fraction of its height.
 * Negative positions move on from there towards the lowest line the screen allows (the letterbox below the picture, or
 * the screen edge when the picture fills it). The result never passes `screenHeight - bottomInset - margin`, so lines
 * (which grow upwards from this y), descenders and the edge or shadow stay on the screen.
 */
fun subtitleTextBottom(
    videoTop: Float,
    videoBottom: Float,
    screenHeight: Float,
    bottomInset: Float,
    margin: Float,
    position: Float
): Float {
    val limit = screenHeight - bottomInset.coerceAtLeast(0f) - margin.coerceAtLeast(0f)
    var top = videoTop.coerceAtLeast(0f)
    var bottom = videoBottom.coerceAtMost(screenHeight)
    if (top.isNaN() || bottom.isNaN() || bottom - top <= 0f) {
        top = 0f
        bottom = screenHeight
    }
    val height = bottom - top
    val p = if (position.isNaN()) 0f else position.coerceIn(SUBTITLE_POSITION_MIN, 1f)
    val base = minOf(bottom - subtitleBottomPaddingFraction(p.coerceAtLeast(0f)) * height, limit)
    if (p >= 0f) return base
    val t = p / SUBTITLE_POSITION_MIN
    return base + t * (limit - base).coerceAtLeast(0f)
}

/** How a SubtitleView whose frame is [frameTop]..[frameBottom] must be set so the text's bottom lands at `textBottom`. */
data class SubtitleViewPlacement(val bottomPaddingFraction: Float, val translationY: Float)

/** Padding cannot be negative: the part of [textBottom] below the frame's bottom becomes a downward shift of the view. */
fun subtitleViewPlacement(frameTop: Float, frameBottom: Float, textBottom: Float): SubtitleViewPlacement {
    val height = frameBottom - frameTop
    if (height <= 0f) return SubtitleViewPlacement(0f, 0f)
    val fromBottom = frameBottom - textBottom
    return if (fromBottom >= 0f) SubtitleViewPlacement(fromBottom / height, 0f) else SubtitleViewPlacement(0f, -fromBottom)
}

/** Left and right padding keeping a frame wider than the screen (Crop) inside the screen and clear of cutouts. */
fun subtitleSidePadding(
    frameLeft: Float,
    frameRight: Float,
    screenWidth: Float,
    insetLeft: Float,
    insetRight: Float
): Pair<Int, Int> = Pair(
    (insetLeft - frameLeft).coerceAtLeast(0f).toInt(),
    (frameRight - (screenWidth - insetRight)).coerceAtLeast(0f).toInt()
)

/**
 * Old (enum, paddingDp) -> position. TOP maps near the top. BOTTOM keeps the old look: the old line sat
 * 8% of the view plus paddingDp above the bottom; padding is judged against a 360 dp tall video.
 */
fun migrateSubtitlePosition(position: SubtitlePosition, paddingDp: Int): Float = when (position) {
    SubtitlePosition.TOP -> LEGACY_TOP_POSITION
    SubtitlePosition.BOTTOM -> {
        val oldBottom = 0.08f + paddingDp / LEGACY_REFERENCE_HEIGHT_DP
        ((oldBottom - SUBTITLE_BOTTOM_FRACTION_MIN) / (SUBTITLE_BOTTOM_FRACTION_MAX - SUBTITLE_BOTTOM_FRACTION_MIN)).coerceIn(0f, 1f)
    }
}

/** Stored position: the new fraction if present, else migrated from the legacy enum name (default BOTTOM, 20 dp). */
fun resolveStoredSubtitlePosition(storedFraction: Float?, legacyName: String?): Float {
    if (storedFraction != null && !storedFraction.isNaN()) return storedFraction.coerceIn(SUBTITLE_POSITION_MIN, 1f)
    val legacy = SubtitlePosition.entries.firstOrNull { it.name == legacyName } ?: SubtitlePosition.BOTTOM
    return migrateSubtitlePosition(legacy, 20)
}

/** Settings with every field forced into the range the UI offers (stored or imported values may be anything). */
fun SubtitleSettings.sanitized(): SubtitleSettings = copy(
    fontSizeSp = if (fontSizeSp.isNaN()) 24f else fontSizeSp.coerceIn(12f, 48f),
    positionFraction = if (positionFraction.isNaN()) DEFAULT_SUBTITLE_POSITION else positionFraction.coerceIn(SUBTITLE_POSITION_MIN, 1f),
    textColor = opaqueSubtitleColor(textColor),
    textOpacityPct = textOpacityPct.coerceIn(0, 100),
    backgroundColor = opaqueSubtitleColor(backgroundColor),
    backgroundOpacityPct = backgroundOpacityPct.coerceIn(0, 100),
    edgeColor = opaqueSubtitleColor(edgeColor)
)
