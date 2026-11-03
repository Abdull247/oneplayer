package com.player1.app.ui.screens

import com.player1.app.ui.components.P1ListItem
import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.haptics.FilterChip
import androidx.compose.animation.AnimatedVisibility
import kotlin.math.roundToInt
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.model.SUBTITLE_BACKGROUND_COLORS
import com.player1.app.model.SUBTITLE_EDGE_COLORS
import com.player1.app.model.SUBTITLE_POSITION_MIN
import com.player1.app.model.SUBTITLE_POSITION_STEPS
import com.player1.app.model.SUBTITLE_TEXT_COLORS
import com.player1.app.model.SubtitleEdgeStyle
import com.player1.app.model.SubtitleSettings
import com.player1.app.model.subtitleArgb
import com.player1.app.model.subtitleTextBottom
import com.player1.app.ui.components.FixedValueLabel
import com.player1.app.ui.components.GlassTier
import kotlin.math.max
import com.player1.app.ui.icons.P1Icons

private val PreviewHeightTall = 170.dp
private val PreviewHeightShort = 110.dp
private val PreviewSlotGap = 6.dp

/** Keywords that open the Subtitle style rows in the Settings search. */
internal val SUBTITLE_STYLE_KEYWORDS = listOf(
    "subtitle style", "subtitles", "style", "font size", "font", "size", "text", "position", "top", "bottom", "vertical",
    "colour", "color", "opacity", "transparency", "background", "outline", "edge", "shadow", "bold", "preview", "reset"
)

/**
 * Settings > Subtitles: the collapsible "Subtitle style" block. While open it shows a live preview of the
 * subtitle (sample text over a dark gradient, placed per the Position setting) that stays pinned just below the
 * header as the rows scroll under it. [scrollOffsetPx] is the page's scroll value, [pinTopPx] the distance from
 * the scroll viewport's top where the preview pins, [viewportTopInRoot] the viewport's root y.
 */
@Composable
internal fun SubtitleStyleSection(
    settings: SubtitleSettings,
    open: Boolean,
    searching: Boolean,
    matches: (List<String>) -> Boolean,
    onToggle: () -> Unit,
    onChange: ((SubtitleSettings) -> SubtitleSettings) -> Unit,
    scrollOffsetPx: () -> Int,
    pinTopPx: Float,
    viewportTopInRoot: () -> Float
) {
    P1ListItem(
        headlineContent = { Text("Subtitle style") },
        leadingContent = { Icon(P1Icons.Subtitles, null, modifier = Modifier.size(20.dp)) },
        // While searching the block is forced open, so the toggle does nothing: no chevron, no click
        trailingContent = if (searching) null else ({
            Icon(
                if (open) P1Icons.ExpandLess else P1Icons.ExpandMore,
                if (open) "Collapse subtitle style" else "Expand subtitle style"
            )
        }),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (searching) Modifier else Modifier.clickable(onClick = onToggle)
    )

    val expanded = open || searching
    val density = LocalDensity.current
    var sectionTop by remember { mutableFloatStateOf(0f) }
    var sectionHeightPx by remember { mutableIntStateOf(0) }
    val previewHeight = if (LocalConfiguration.current.screenHeightDp < 480) PreviewHeightShort else PreviewHeightTall
    val previewPx = with(density) { previewHeight.toPx() }

    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { sectionTop = it.positionInRoot().y + scrollOffsetPx() - viewportTopInRoot() }
                .onSizeChanged { sectionHeightPx = it.height }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Room for the preview, which is drawn on top at the pinned offset
                Spacer(Modifier.height(previewHeight + PreviewSlotGap * 2))

                if (!searching || matches(listOf("font size", "font", "size", "text", "subtitles"))) {
                    P1ListItem(
                        headlineContent = { Text("Font size") },
                        supportingContent = {
                            Slider(
                                value = settings.fontSizeSp,
                                onValueChange = { v -> onChange { it.copy(fontSizeSp = v) } },
                                valueRange = 12f..48f,
                                steps = 36
                            )
                        },
                        leadingContent = { Icon(P1Icons.FormatSize, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { FixedValueLabel("${settings.fontSizeSp.roundToInt()}pt", "88pt") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

                if (!searching || matches(listOf("position", "top", "bottom", "alignment", "subtitles"))) {
                    P1ListItem(
                        headlineContent = { Text("Position") },
                        leadingContent = { Icon(P1Icons.VerticalAlignBottom, null, modifier = Modifier.size(20.dp)) },
                        supportingContent = {
                            Slider(
                                value = settings.positionFraction,
                                onValueChange = { v -> onChange { it.copy(positionFraction = v) } },
                                valueRange = SUBTITLE_POSITION_MIN..1f,
                                steps = SUBTITLE_POSITION_STEPS
                            )
                        },
                        trailingContent = { FixedValueLabel("${(settings.positionFraction * 100).roundToInt()}%", "888%") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

                if (!searching || matches(listOf("colour", "color", "text", "subtitles", "style"))) {
                    P1ListItem(
                        headlineContent = { Text("Text colour") },
                        leadingContent = { Icon(P1Icons.FormatColorText, null, modifier = Modifier.size(20.dp)) },
                        supportingContent = {
                            SwatchRow(
                                colors = SUBTITLE_TEXT_COLORS,
                                selected = settings.textColor,
                                onSelect = { c -> onChange { it.copy(textColor = c) } }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                if (!searching || matches(listOf("opacity", "transparency", "text", "subtitles", "style"))) {
                    PercentSlider(
                        title = "Text opacity",
                        value = settings.textOpacityPct,
                        onValueChange = { v -> onChange { it.copy(textOpacityPct = v) } }
                    )
                }

                if (!searching || matches(listOf("background", "colour", "color", "box", "subtitles", "style"))) {
                    P1ListItem(
                        headlineContent = { Text("Background colour") },
                        leadingContent = { Icon(P1Icons.Palette, null, modifier = Modifier.size(20.dp)) },
                        supportingContent = {
                            SwatchRow(
                                colors = SUBTITLE_BACKGROUND_COLORS,
                                selected = settings.backgroundColor.takeIf { settings.backgroundOpacityPct > 0 },
                                onSelect = { c ->
                                    // Picking a colour while the box is off turns it back on
                                    onChange {
                                        it.copy(
                                            backgroundColor = c,
                                            backgroundOpacityPct = if (it.backgroundOpacityPct == 0) 60 else it.backgroundOpacityPct
                                        )
                                    }
                                },
                                noneSelected = settings.backgroundOpacityPct == 0,
                                onNone = { onChange { it.copy(backgroundOpacityPct = 0) } }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    PercentSlider(
                        title = "Background opacity",
                        value = settings.backgroundOpacityPct,
                        onValueChange = { v -> onChange { it.copy(backgroundOpacityPct = v) } }
                    )
                }

                if (!searching || matches(listOf("outline", "edge", "shadow", "raised", "depressed", "subtitles", "style"))) {
                    P1ListItem(
                        headlineContent = { Text("Edge style") },
                        leadingContent = { Icon(P1Icons.FormatColorText, null, modifier = Modifier.size(20.dp)) },
                        supportingContent = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                SubtitleEdgeStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = settings.edgeStyle == style,
                                        onClick = { onChange { it.copy(edgeStyle = style) } },
                                        label = { Text(style.label, maxLines = 1, softWrap = false) },
                                        shape = CircleShape
                                    )
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    if (settings.edgeStyle != SubtitleEdgeStyle.NONE) {
                        P1ListItem(
                            headlineContent = { Text("Edge colour") },
                            leadingContent = { Icon(P1Icons.Palette, null, modifier = Modifier.size(20.dp)) },
                            supportingContent = {
                                SwatchRow(
                                    colors = SUBTITLE_EDGE_COLORS,
                                    selected = settings.edgeColor,
                                    onSelect = { c -> onChange { it.copy(edgeColor = c) } }
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }

                if (!searching || matches(listOf("bold", "text", "subtitles", "style"))) {
                    SwitchListItem(
                        title = "Bold text",
                        checked = settings.bold,
                        icon = P1Icons.FormatBold,
                        onCheckedChange = { v -> onChange { it.copy(bold = v) } }
                    )
                }

                if (!searching || matches(listOf("reset", "default", "subtitles", "style"))) {
                    TextButton(
                        onClick = { onChange { SubtitleSettings(positionFraction = it.positionFraction) } },
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(P1Icons.Reset, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Reset to defaults")
                    }
                }
            }

            // Pinned preview: follows the scroll once the section's top has gone under the header
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val maxShift = max(0f, sectionHeightPx - previewPx - 2 * PreviewSlotGap.toPx())
                        val shift = (scrollOffsetPx() + pinTopPx - sectionTop).coerceIn(0f, maxShift)
                        IntOffset(0, shift.toInt())
                    }
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp - PreviewSlotGap)
            ) {
                // Rounded glass-style panel (no full-width band): equal padding on all four sides, concentric
                // with the preview's 16 dp radius (22 dp). Opaque container so rows scrolling under it stay hidden.
                val scheme = MaterialTheme.colorScheme
                val panelShape = RoundedCornerShape(16.dp + PreviewSlotGap)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(scheme.surfaceContainerHigh)
                        .border(1.dp, scheme.outline.copy(alpha = GlassTier.Bars.border), panelShape)
                        .padding(PreviewSlotGap)
                ) {
                    SubtitlePreview(settings, previewHeight)
                }
            }
        }
    }
}

@Composable
private fun PercentSlider(title: String, value: Int, onValueChange: (Int) -> Unit) {
    P1ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.roundToInt()) },
                valueRange = 0f..100f,
                steps = 19
            )
        },
        leadingContent = { Icon(P1Icons.Opacity, null, modifier = Modifier.size(20.dp)) },
        trailingContent = { FixedValueLabel("$value%", "888%") },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.padding(end = 16.dp)
    )
}

/** Row of round colour swatches; [onNone] adds a leading "no box" swatch. */
@Composable
private fun SwatchRow(
    colors: List<Int>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    noneSelected: Boolean = false,
    onNone: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 8.dp)
            .horizontalScroll(rememberScrollState())
    ) {
        if (onNone != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .border(if (noneSelected) 2.dp else 1.dp, if (noneSelected) scheme.primary else scheme.outline, CircleShape)
                    .clickable(onClick = onNone)
            ) {
                Icon(P1Icons.Block, "No background", tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        colors.forEach { argb ->
            val isSelected = selected == argb
            val swatch = Color(argb)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(if (isSelected) 2.dp else 1.dp, if (isSelected) scheme.primary else scheme.outline.copy(alpha = 0.5f), CircleShape)
                    .clickable { onSelect(argb) }
            ) {
                if (isSelected) {
                    Icon(
                        P1Icons.Check, null,
                        tint = if (swatch.luminanceIsHigh()) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun Color.luminanceIsHigh(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) > 0.6f

/** Sample two-line subtitle over a dark video-like gradient, placed per the Position setting. */
@Composable
internal fun SubtitlePreview(settings: SubtitleSettings, height: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF26364F), Color(0xFF111826), Color(0xFF2A1D33))
                )
            )
            .padding(horizontal = 12.dp)
            .layout { measurable, constraints ->
                // Same anchor as the player: the picture is the whole box, the text's bottom never passes the box edge
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                layout(w, h) {
                    val bottomY = subtitleTextBottom(0f, h.toFloat(), h.toFloat(), 0f, 4.dp.toPx(), settings.positionFraction)
                    val y = (bottomY - placeable.height).roundToInt().coerceAtLeast(0)
                    placeable.placeRelative((w - placeable.width) / 2, y)
                }
            }
    ) {
        PreviewSubtitleText(settings, "The quick brown fox jumps\nover the lazy dog")
    }
}

/** The subtitle text as Media3 draws it: background box, then the edge, then the text. */
@Composable
private fun PreviewSubtitleText(settings: SubtitleSettings, text: String) {
    val density = LocalDensity.current
    val fill = Color(subtitleArgb(settings.textColor, settings.textOpacityPct))
    val box = Color(subtitleArgb(settings.backgroundColor, settings.backgroundOpacityPct))
    val edge = Color(settings.edgeColor)
    val base = TextStyle(
        fontSize = settings.fontSizeSp.sp,
        fontWeight = if (settings.bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center
    )
    val unit = with(density) { 1.5.dp.toPx() }

    Box {
        // Background box (own layer so the edge is not covered by it)
        Text(text, style = base.copy(color = Color.Transparent, background = box))
        when (settings.edgeStyle) {
            SubtitleEdgeStyle.NONE -> Unit
            SubtitleEdgeStyle.OUTLINE -> Text(
                text,
                style = base.copy(color = edge, drawStyle = Stroke(width = unit * 2.4f, join = StrokeJoin.Round))
            )
            SubtitleEdgeStyle.DROP_SHADOW -> Text(
                text,
                style = base.copy(color = fill, shadow = Shadow(edge, Offset(unit * 1.6f, unit * 1.6f), unit * 2f))
            )
            SubtitleEdgeStyle.RAISED -> {
                Text(text, style = base.copy(color = fill, shadow = Shadow(Color.White, Offset(-unit, -unit), 0f)))
                Text(text, style = base.copy(color = fill, shadow = Shadow(edge, Offset(unit, unit), 0f)))
            }
            SubtitleEdgeStyle.DEPRESSED -> {
                Text(text, style = base.copy(color = fill, shadow = Shadow(edge, Offset(-unit, -unit), 0f)))
                Text(text, style = base.copy(color = fill, shadow = Shadow(Color.White, Offset(unit, unit), 0f)))
            }
        }
        Text(text, style = base.copy(color = fill))
    }
}
