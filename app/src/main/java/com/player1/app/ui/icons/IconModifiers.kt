package com.player1.app.ui.icons

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/** Flips a directional icon (back arrow, chevron) horizontally in right-to-left layouts. */
fun Modifier.mirrorInRtl(): Modifier = composed {
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(scaleX = -1f, scaleY = 1f) else this
}
