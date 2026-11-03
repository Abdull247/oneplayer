package com.player1.app.ui.screens

import com.player1.app.ui.components.P1ListItem
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.haptics.Button
import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.haptics.rememberHaptics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import android.os.Build
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.model.ThemeModeOption
import com.player1.app.model.ThemePreset
import com.player1.app.viewmodel.MainViewModel

import com.player1.app.ui.adaptive.centeredMaxWidth
import com.player1.app.ui.components.FrostedGlassAlertDialog
import com.player1.app.ui.components.FrostedHeaderScreen
import com.player1.app.ui.components.floatingBarReserve
import com.player1.app.ui.components.LocalHazeState
import com.player1.app.ui.components.hazeSource
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.components.SegmentOption
import com.player1.app.ui.components.SpringySegmentedRow
import com.player1.app.ui.theme.LocalThemeReveal
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.toggleable
import com.player1.app.ui.components.P1Switch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/** True when toggling AMOLED black changes the visible theme: the effective theme is dark. */
internal fun amoledToggleReveals(themeMode: ThemeModeOption, systemDark: Boolean): Boolean = when (themeMode) {
    ThemeModeOption.DARK -> true
    ThemeModeOption.LIGHT -> false
    ThemeModeOption.SYSTEM -> systemDark
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePickerScreen(
    viewModel: MainViewModel,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hazeState = LocalHazeState.current
    val haptics = rememberHaptics()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val customColor = appSettings.customSeedColor?.let { Color(it) }

    var showColorPicker by remember { mutableStateOf(false) }
    val reveal = LocalThemeReveal.current
    var customCenter by remember { mutableStateOf(Offset.Zero) }

    val scrollState = rememberScrollState()
    FrostedHeaderScreen(
        title = "Appearance",
        modifier = modifier.hazeSource(hazeState),
        scrollOffsetPx = { scrollState.value.toFloat() },
        onBack = onBack
    ) { topPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .centeredMaxWidth()
                .padding(top = topPadding)
                .padding(16.dp)
                .padding(bottom = floatingBarReserve()) // clear floating pill nav
        ) {
            // Theme Mode Segmented Button
            Text(
                "Theme mode",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            val modes = remember { listOf(ThemeModeOption.DARK, ThemeModeOption.SYSTEM, ThemeModeOption.LIGHT) }
            val modeOptions = remember {
                listOf(
                    SegmentOption("Dark", P1Icons.DarkMode),
                    SegmentOption("System", P1Icons.BrightnessAuto),
                    SegmentOption("Light", P1Icons.LightMode)
                )
            }
            SpringySegmentedRow(
                options = modeOptions,
                selectedIndex = modes.indexOf(appSettings.themeMode),
                onSelect = { i, center ->
                    if (modes[i] != appSettings.themeMode) {
                        reveal.reveal(center) { viewModel.updateAppSettings { it.copy(themeMode = modes[i]) } }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            // AMOLED Black Switch
            // The reveal only plays when the toggle changes what is on screen (dark theme); light applies instantly
            var amoledCenter by remember { mutableStateOf(Offset.Zero) }
            val systemDark = isSystemInDarkTheme()
            val setAmoled = { value: Boolean ->
                val apply: () -> Unit = { viewModel.updateAppSettings { it.copy(amoledBlack = value) } }
                if (amoledToggleReveals(appSettings.themeMode, systemDark)) reveal.reveal(amoledCenter, apply) else apply()
            }
            P1ListItem(
                headlineContent = { Text("AMOLED black") },
                leadingContent = { Icon(P1Icons.Amoled, null, modifier = Modifier.size(20.dp)) },
                trailingContent = {
                    P1Switch(
                        checked = appSettings.amoledBlack,
                        onCheckedChange = setAmoled,
                        modifier = Modifier.onGloballyPositioned { amoledCenter = it.boundsInRoot().center },
                        semanticsFromParent = true
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.toggleable(
                    value = appSettings.amoledBlack,
                    role = androidx.compose.ui.semantics.Role.Switch,
                    onValueChange = setAmoled
                )
            )

            com.player1.app.ui.components.SectionDivider()

            // Color Palette Header
            Text(
                "Color palette",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Swatch Grid (Custom is handled below, so we exclude it here)
            val presets = ThemePreset.values().filter { it != ThemePreset.CUSTOM }
            
            // Custom simplified Grid using Columns & Rows to handle Scrollability nicely in verticalScroll
            val chunkedPresets = presets.chunked(4)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                chunkedPresets.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        row.forEach { preset ->
                            val isSelected = appSettings.themePreset == preset
                            SwatchCard(
                                preset = preset,
                                isSelected = isSelected,
                                onClick = { center ->
                                    if (!isSelected) reveal.reveal(center) { viewModel.updateAppSettings { it.copy(themePreset = preset) } }
                                }
                            )
                        }
                        // Pad the last row if it's not full
                        if (row.size < 4) {
                            repeat(4 - row.size) {
                                Spacer(modifier = Modifier.size(56.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Custom Color Picker Tile
            val isCustomSelected = appSettings.themePreset == ThemePreset.CUSTOM
            P1ListItem(
                headlineContent = { Text("Custom color") },
                supportingContent = {
                    Text(
                        customColor?.let {
                            val argb = it.toArgb()
                            String.format(java.util.Locale.ROOT, "#%06X", 0xFFFFFF and argb)
                        } ?: "Tap to pick a color"
                    )
                },
                leadingContent = {
                    SelectableSwatch(
                        color = customColor ?: MaterialTheme.colorScheme.surfaceVariant,
                        selected = isCustomSelected,
                        swatchSize = 32.dp,
                        modifier = Modifier.onGloballyPositioned { customCenter = it.boundsInRoot().center }
                    ) {
                        if (!isCustomSelected || customColor == null) {
                            Icon(
                                P1Icons.Add,
                                null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { showColorPicker = true }
            )
            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    if (showColorPicker) {
        val initialColor = customColor ?: Color(0xFF6750A4)
        ColorPickerDialog(
            initialColor = initialColor,
            onDismiss = { showColorPicker = false },
            onColorSelected = { color ->
                showColorPicker = false
                val unchanged = appSettings.themePreset == ThemePreset.CUSTOM && appSettings.customSeedColor == color.toArgb().toLong()
                if (!unchanged) reveal.reveal(customCenter) {
                    viewModel.updateAppSettings {
                        it.copy(
                            themePreset = ThemePreset.CUSTOM,
                            customSeedColor = color.toArgb().toLong()
                        )
                    }
                }
            }
        )
    }
}

/** Deeper shade of a swatch colour (lower value, a little more saturation) for the selection ring; stays visible on light, dark and AMOLED. */
internal fun deepenColor(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = (hsv[1] * 1.15f).coerceAtMost(1f)
    hsv[2] = (hsv[2] * 0.65f).coerceAtLeast(0.35f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Colour circle of [swatchSize] inside a ring slot; when [selected] a ring in a deeper shade springs in with a gap to the circle. */
@Composable
fun SelectableSwatch(
    color: Color,
    selected: Boolean,
    swatchSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val progress by androidx.compose.animation.core.animateFloatAsState(
        if (selected) 1f else 0f,
        com.player1.app.ui.motion.Motion.spatial(),
        label = "swatchRing"
    )
    val ringColor = remember(color) { deepenColor(color) }
    val gap = 3.dp
    val ringWidth = 2.5.dp
    val outline = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    Box(
        modifier = modifier
            .size(swatchSize + (gap + ringWidth) * 2)
            .drawBehind {
                val p = progress.coerceIn(0f, 1.2f)
                if (p > 0f) {
                    val w = ringWidth.toPx()
                    val r = (size.minDimension - w) / 2f * (0.85f + 0.15f * p)
                    drawCircle(ringColor.copy(alpha = p.coerceAtMost(1f)), radius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(swatchSize)
                .clip(CircleShape)
                .background(color)
                .border(1.5.dp, outline, CircleShape),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

@Composable
fun SwatchCard(
    preset: ThemePreset,
    isSelected: Boolean,
    onClick: (centerInRoot: Offset) -> Unit
) {
    var center by remember { mutableStateOf(Offset.Zero) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val displayColor = when (preset) {
        // The system (dynamic) primary on API 31+, the default theme colour below
        ThemePreset.FOLLOW_SYSTEM ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
            } else {
                Color(ThemePreset.LAVENDER.seedColor!!)
            }
        else -> preset.seedColor?.let { Color(it) } ?: Color.Transparent
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(72.dp)
            .onGloballyPositioned { center = it.boundsInRoot().center }
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).clickable { onClick(center) }
    ) {
        SelectableSwatch(color = displayColor, selected = isSelected, swatchSize = 46.dp)

        Spacer(modifier = Modifier.height(8.dp))

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            preset.displayName,
            fontSize = 10.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ColorPickerDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onColorSelected: (Color) -> Unit
) {
    // Custom Hue, Saturation, Lightness calculations
    var hue by remember { mutableStateOf(0f) }
    var saturation by remember { mutableStateOf(1f) }
    var lightness by remember { mutableStateOf(0.5f) }
    // lightness is HSV value; seeded from the current colour below

    LaunchedEffect(initialColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor.toArgb(), hsv)
        hue = hsv[0]
        saturation = hsv[1]
        lightness = hsv[2]
    }

    val finalColor = remember(hue, saturation, lightness) {
        val hsv = floatArrayOf(hue, saturation, lightness)
        Color(android.graphics.Color.HSVToColor(hsv))
    }

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick a color") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                // Color Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(finalColor)
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Hue Slider
                Text("Hue", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = hue,
                    onValueChange = { hue = it },
                    valueRange = 0f..360f,
                    colors = SliderDefaults.colors(
                        activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    Color.Red, Color.Yellow, Color.Green,
                                    Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                                )
                            ),
                            shape = RoundedCornerShape(4.dp)
                        )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Saturation Slider
                Text("Saturation", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = saturation,
                    onValueChange = { saturation = it },
                    valueRange = 0f..1f
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Lightness / Value Slider
                Text("Lightness", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = lightness,
                    onValueChange = { lightness = it },
                    valueRange = 0f..1f
                )

                Spacer(modifier = Modifier.height(8.dp))
                val hexStr = String.format(java.util.Locale.ROOT, "#%06X", 0xFFFFFF and finalColor.toArgb())
                Text(
                    hexStr,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Button(onClick = { onColorSelected(finalColor) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
