package com.player1.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.icons.P1Logo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Opacity of the accent over the surface for the circle behind the mark (the Figma #ECFFE8 in the app's theme). */
private const val CircleTintAlpha = 0.13f

/** Opacity of the circle's accent ring (Figma: 50%). */
private const val CircleRingAlpha = 0.5f

/**
 * The oneplayer play mark: two stroked layers, [base] (left and top-left edge) and [accent] (bottom, tip and
 * upper-right edge, plus the 20% fill). With [withCircle] it sits on a light accent-tinted disc with an accent ring.
 * Without the circle the mark fills a [size] square, so it can replace a 24 dp play icon one to one.
 */
@Composable
fun OnePlayMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    accent: Color = MaterialTheme.colorScheme.primary,
    base: Color = MaterialTheme.colorScheme.onSurface,
    withCircle: Boolean = false,
    /** Shift the ink so its optical centre (not the bounding box) is the centre of the [size] box; for round buttons. */
    optical: Boolean = false,
) {
    if (!withCircle) {
        if (!optical) {
            MarkLayers(modifier.size(size), accent, base)
        } else {
            val (nx, ny) = markBoxNudge()
            Box(modifier.size(size)) {
                MarkLayers(Modifier.offset(size * (nx / P1Logo.VIEWPORT), size * (ny / P1Logo.VIEWPORT)).size(size), accent, base)
            }
        }
        return
    }
    val scale = size / P1Logo.FRAME
    val surface = MaterialTheme.colorScheme.surface
    val (cnx, cny) = markCircleNudge()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(accent.copy(alpha = CircleTintAlpha).compositeOver(surface))
            .border(scale * 5f, accent.copy(alpha = CircleRingAlpha), CircleShape)
    ) {
        MarkLayers(
            Modifier
                .offset(scale * (P1Logo.VIEWPORT_X + cnx), scale * (P1Logo.VIEWPORT_Y + cny))
                .size(scale * P1Logo.VIEWPORT),
            accent,
            base,
        )
    }
}

@Composable
private fun MarkLayers(modifier: Modifier, accent: Color, base: Color) {
    Box(modifier) {
        TintedVector(P1Logo.Accent, accent, Modifier.matchParentSize())
        TintedVector(P1Logo.Base, base, Modifier.matchParentSize())
    }
}

@Composable
private fun TintedVector(vector: ImageVector, tint: Color, modifier: Modifier) {
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier,
        colorFilter = ColorFilter.tint(tint),
    )
}

/**
 * The "oneplayer" wordmark: Inter outlines for "one" and "layer", and the play mark as the p. Height is derived from [width].
 * [base] colours the letters and the stem, [accent] the bowl of the p.
 */
@Composable
fun OnePlayerWordmark(
    modifier: Modifier = Modifier,
    width: Dp = 240.dp,
    accent: Color = MaterialTheme.colorScheme.primary,
    base: Color = MaterialTheme.colorScheme.onSurface,
) {
    Box(modifier.size(width, width * (P1Logo.WORDMARK_HEIGHT / P1Logo.WORDMARK_WIDTH))) {
        TintedVector(P1Logo.WordmarkAccent, accent, Modifier.matchParentSize())
        TintedVector(P1Logo.WordmarkBase, base, Modifier.matchParentSize())
    }
}

/**
 * Offset, in 420-frame units, that moves the mark's optical centre (area centroid of the play triangle, 1/3 from its
 * flat edge) onto ([targetX], [targetY]): the classic play-button nudge.
 */
fun opticalNudge(targetX: Float, targetY: Float): Pair<Float, Float> =
    (targetX - P1Logo.CENTRE_X) to (targetY - P1Logo.CENTRE_Y)

/** Nudge that centres the optical centre of the square no-circle mark box (frame units). */
fun markBoxNudge(): Pair<Float, Float> =
    opticalNudge(P1Logo.VIEWPORT_X + P1Logo.VIEWPORT / 2f, P1Logo.VIEWPORT_Y + P1Logo.VIEWPORT / 2f)

/** Nudge that centres the optical centre of the 420-frame circle logo. */
fun markCircleNudge(): Pair<Float, Float> = opticalNudge(P1Logo.FRAME / 2f, P1Logo.FRAME / 2f)

/** Ink height of the play mark in its viewport (240 of 256) over the pause icon's (about 20 of 24): the mark is drawn at this share of the glyph size to look as big as the pause bars. */
const val PlayGlyphMarkScale = 0.9f

/**
 * Play or pause inside ONE fixed [size] box, both centred on the box centre: the pause bars are symmetric, the play mark
 * is drawn with `optical = true` so its area centroid sits on the same point. Swapping the two never moves the glyph.
 */
@Composable
fun PlayPauseGlyph(
    playing: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    base: Color = MaterialTheme.colorScheme.onSurface,
    pauseTint: Color = base,
    /** When set, the pause bars are two-toned like the logo: left bar [pauseTint], right bar this accent. */
    pauseAccent: Color? = null,
) {
    Box(modifier.size(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
        if (playing && pauseAccent != null) {
            Box(Modifier.size(size).semantics { contentDescription = "Pause" }) {
                TintedVector(P1Icons.PauseLeft, pauseTint, Modifier.matchParentSize())
                TintedVector(P1Icons.PauseRight, pauseAccent, Modifier.matchParentSize())
            }
        } else if (playing) {
            androidx.compose.material3.Icon(P1Icons.Pause, "Pause", tint = pauseTint, modifier = Modifier.size(size))
        } else {
            OnePlayMark(
                modifier = Modifier.semantics { contentDescription = "Play" },
                size = size * PlayGlyphMarkScale,
                base = base,
                optical = true,
            )
        }
    }
}
