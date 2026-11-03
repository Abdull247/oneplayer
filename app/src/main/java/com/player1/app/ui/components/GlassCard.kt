package com.player1.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for library card geometry. Card corners are concentric with the thumbnail inside:
 * card radius = thumbnail radius + padding between the card edge and the thumbnail.
 */
val ListThumbnailRadius = 12.dp
val ListCardPadding = 6.dp
val ListCardRadius = ListThumbnailRadius + ListCardPadding
val GridThumbnailRadius = 12.dp
val GridCardPadding = 6.dp
val GridCardRadius = GridThumbnailRadius + GridCardPadding

/** White veil of a card in dark and AMOLED themes. */
const val DarkCardTint = 0.06f

/** Alpha of the primaryContainer fill on a selected card or selection row. */
const val SelectedFillAlpha = 0.5f

/** Tint and border for a card: the Bars-tier recipe, drawn flat (no per-item blur) over the ambient background. */
internal fun glassCardColors(tier: GlassTier, isDark: Boolean, outline: Color, selectedFill: Color?): Pair<Color, Color> {
    // Dark: a light veil so cards read as glass over the dark background; a dark tint would look like holes
    val fill = selectedFill ?: if (isDark) Color.White.copy(alpha = DarkCardTint) else Color.White.copy(alpha = glassTierTint(tier, isDark))
    return fill to outline.copy(alpha = glassBorderAlpha(tier, isDark))
}

/**
 * Card background for a library item: Bars-tier tint plus the subtle border. A selected item uses the primary
 * container instead of the tint. Deliberately no hazeEffect here: a blur per list item is too expensive.
 */
@Composable
fun Modifier.glassCard(selected: Boolean = false, shape: Shape = RoundedCornerShape(GridCardRadius)): Modifier {
    val scheme = MaterialTheme.colorScheme
    val (fill, border) = glassCardColors(
        tier = GlassTier.Bars,
        isDark = scheme.background.luminance() < 0.5f,
        outline = scheme.outline,
        selectedFill = if (selected) scheme.primaryContainer.copy(alpha = SelectedFillAlpha) else null
    )
    return this.background(fill, shape).border(1.dp, border, shape)
}
