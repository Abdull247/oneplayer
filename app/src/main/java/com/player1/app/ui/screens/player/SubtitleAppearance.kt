package com.player1.app.ui.screens.player

import android.graphics.Color
import android.graphics.Typeface
import androidx.media3.ui.CaptionStyleCompat
import com.player1.app.model.SubtitleSettings
import com.player1.app.model.SubtitleEdgeStyle
import com.player1.app.model.subtitleArgb

/** Media3 `CaptionStyleCompat.EDGE_TYPE_*` for [style]. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun captionEdgeType(style: SubtitleEdgeStyle): Int = when (style) {
    SubtitleEdgeStyle.NONE -> CaptionStyleCompat.EDGE_TYPE_NONE
    SubtitleEdgeStyle.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
    SubtitleEdgeStyle.DROP_SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
    SubtitleEdgeStyle.RAISED -> CaptionStyleCompat.EDGE_TYPE_RAISED
    SubtitleEdgeStyle.DEPRESSED -> CaptionStyleCompat.EDGE_TYPE_DEPRESSED
}

/** The Media3 caption style for the user's subtitle appearance settings. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun SubtitleSettings.toCaptionStyle(): CaptionStyleCompat = CaptionStyleCompat(
    subtitleArgb(textColor, textOpacityPct),
    subtitleArgb(backgroundColor, backgroundOpacityPct),
    Color.TRANSPARENT,
    captionEdgeType(edgeStyle),
    edgeColor,
    if (bold) Typeface.DEFAULT_BOLD else null
)
