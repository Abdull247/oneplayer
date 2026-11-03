package com.player1.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Non-interactive level bar in the dotted style of the percentage sliders: a rounded track with a dot at every
 * step. [progress] (0..1) fills it; from [boostStart] (0..1, 1 = none) on, the track and fill use the boost tint.
 * Fixed height, so a pill holding it never changes size.
 */
@Composable
fun DottedLevelBar(
    progress: Float,
    modifier: Modifier = Modifier,
    steps: Int = FRACTION_SLIDER_STEPS,
    boostStart: Float = 1f
) {
    val active = MaterialTheme.colorScheme.primary
    val boost = MaterialTheme.colorScheme.tertiary
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    val dotOnActive = MaterialTheme.colorScheme.onPrimary
    val dotOnInactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    Canvas(modifier = modifier.fillMaxWidth().height(12.dp)) {
        val trackH = 4.dp.toPx()
        val dotR = 1.5.dp.toPx()
        val inset = trackH / 2f
        val w = size.width - trackH
        val top = (size.height - trackH) / 2f
        val p = progress.coerceIn(0f, 1f)
        val bs = boostStart.coerceIn(0f, 1f)

        fun segment(from: Float, to: Float, color: Color) {
            if (to <= from) return
            drawRoundRect(
                color = color,
                topLeft = Offset(inset + w * from, top),
                size = Size(w * (to - from), trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }
        // Inactive track, with the boost zone tinted
        segment(0f, bs, inactive)
        if (bs < 1f) segment(bs, 1f, boost.copy(alpha = 0.3f))
        // Filled part
        segment(0f, minOf(p, bs), active)
        if (p > bs) segment(bs, p, boost)

        val cy = size.height / 2f
        for (i in 0..steps + 1) {
            val f = i / (steps + 1).toFloat()
            val filled = f <= p
            drawCircle(
                color = if (filled) dotOnActive else dotOnInactive,
                radius = dotR,
                center = Offset(inset + w * f, cy)
            )
        }
    }
}
