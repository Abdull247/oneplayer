package com.player1.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit

/** Slider steps for a 0..1 fraction shown in 5% notches, the same dotted look as the percentage sliders. */
const val FRACTION_SLIDER_STEPS = 19

/**
 * A value label whose width never changes: tabular digits (every digit is as wide as the next) and a hidden [widest]
 * sample that reserves the room, with the real [text] end-aligned on top. Every slider row with a value label uses it
 * so the bar does not move while the value changes.
 */
@Composable
fun FixedValueLabel(
    text: String,
    widest: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    style: TextStyle = LocalTextStyle.current
) {
    val tabular = style.copy(fontFeatureSettings = "tnum")
    Box(modifier = modifier, contentAlignment = Alignment.CenterEnd) {
        Text(
            widest, style = tabular, color = color, fontSize = fontSize, fontWeight = fontWeight,
            maxLines = 1, softWrap = false,
            modifier = Modifier.alpha(0f).clearAndSetSemantics { }
        )
        Text(
            text, style = tabular, color = color, fontSize = fontSize, fontWeight = fontWeight,
            maxLines = 1, softWrap = false, textAlign = TextAlign.End
        )
    }
}
