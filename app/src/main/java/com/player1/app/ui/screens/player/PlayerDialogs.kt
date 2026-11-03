package com.player1.app.ui.screens.player

import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.OutlinedButton
import com.player1.app.ui.haptics.Button
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import com.player1.app.model.VideoItem
import com.player1.app.playback.ExternalAudio
import com.player1.app.playback.isExternalAudioFormatId
import com.player1.app.ui.components.FrostedGlassAlertDialog
import com.player1.app.ui.components.P1CheckboxRow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.player1.app.ui.screens.SwitchListItem
import com.player1.app.ui.icons.P1Icons

/**
 * Resume offer. [resolveResumePosition] is read on every composition and again on click, like the
 * stored/offered position it comes from.
 */
@Composable
internal fun ResumeDialog(
    resolveResumePosition: () -> Long?,
    onResume: (positionMs: Long) -> Unit,
    onStartOver: () -> Unit,
    /** Called before the answer, only when "Don't ask again" is ticked: true = Resume, false = Start over. */
    onRememberChoice: (resume: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var dontAskAgain by rememberSaveable { mutableStateOf(false) }
    val formattedTime = VideoItem(
        id = "",
        title = "",
        path = "",
        extension = "",
        durationMs = resolveResumePosition() ?: 0L,
        sizeBytes = 0,
        dateAdded = java.util.Date()
    ).formattedDuration

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Resume playback?") },
        text = {
            Column {
                Text("Resume from $formattedTime?")
                Spacer(modifier = Modifier.height(12.dp))
                P1CheckboxRow(checked = dontAskAgain, onCheckedChange = { dontAskAgain = it }, label = "Don't ask again")
            }
        },
        confirmButton = {
            Button(onClick = {
                if (dontAskAgain) onRememberChoice(true)
                val lastPos = resolveResumePosition()
                if (lastPos != null) onResume(lastPos)
                onDismiss()
            }) {
                Text("Resume")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (dontAskAgain) onRememberChoice(false)
                onStartOver()
                onDismiss()
            }) {
                Text("Start over")
            }
        }
    )
}

@Composable
internal fun SpeedDialog(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = com.player1.app.model.SPEED_PRESETS
    val interactionSource = remember { MutableInteractionSource() }
    val isDragging by interactionSource.collectIsDraggedAsState()

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback Speed", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    "${String.format(java.util.Locale.ROOT, "%.2fx", speed)}",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Custom continuous slider with snapping on tap, free dragging on swipe,
                // and snapping markers inside the line track.
                val activeColor = MaterialTheme.colorScheme.primary
                val inactiveColor = MaterialTheme.colorScheme.surfaceVariant

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Custom segmented track with line breaks
                    val tickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)
                    val inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .padding(horizontal = 10.dp)
                    ) {
                        val trackWidth = size.width
                        val centerY = size.height / 2f
                        val strokeWidthPx = 4.dp.toPx()
                        val gapWidthPx = 8.dp.toPx() // Width of the line breaks/gaps

                        val currentValue = speed
                        val currentFraction = (currentValue - 0.25f) / (4.0f - 0.25f)
                        val currentXPx = trackWidth * currentFraction

                        if (isDragging) {
                            // Smooth continuous track when swiping
                            drawLine(
                                color = activeColor,
                                start = Offset(0f, centerY),
                                end = Offset(currentXPx, centerY),
                                strokeWidth = strokeWidthPx,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = inactiveColor,
                                start = Offset(currentXPx, centerY),
                                end = Offset(trackWidth, centerY),
                                strokeWidth = strokeWidthPx,
                                cap = StrokeCap.Round
                            )
                        } else {
                            // Segmented track with breaks at each preset
                            val points = presets.map { (it - 0.25f) / (4.0f - 0.25f) * trackWidth }

                            for (i in 0 until points.size - 1) {
                                val startX = points[i] + (if (i > 0) gapWidthPx / 2f else 0f)
                                val endX = points[i + 1] - (if (i + 1 < points.size - 1) gapWidthPx / 2f else 0f)

                                if (startX < endX) {
                                    val segmentColor = if (endX <= currentXPx + gapWidthPx / 2f) activeColor else inactiveColor
                                    drawLine(
                                        color = segmentColor,
                                        start = Offset(startX, centerY),
                                        end = Offset(endX, centerY),
                                        strokeWidth = strokeWidthPx,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }

                        // Ticks inside line
                        val numDots = 40
                        for (i in 0..numDots) {
                            val cx = trackWidth * (i.toFloat() / numDots)
                            // Check if cx is inside a gap in non-dragging mode
                            var inGap = false
                            if (!isDragging) {
                                val points = presets.map { (it - 0.25f) / (4.0f - 0.25f) * trackWidth }
                                for (p in points) {
                                    if (Math.abs(cx - p) < gapWidthPx / 2f) {
                                        inGap = true
                                        break
                                    }
                                }
                            }
                            if (!inGap) {
                                val cColor = if (cx <= currentXPx) tickColor else inactiveTickColor
                                drawCircle(color = cColor, radius = strokeWidthPx * 0.4f, center = Offset(cx, centerY))
                            }
                        }
                    }

                    Slider(
                        value = speed,
                        onValueChange = { rawValue ->
                            if (isDragging) {
                                onSpeedChange(rawValue)
                            } else {
                                val nearest = presets.minByOrNull { Math.abs(it - rawValue) } ?: rawValue
                                onSpeedChange(nearest)
                            }
                        },
                        valueRange = 0.25f..4.0f,
                        interactionSource = interactionSource,
                        colors = SliderDefaults.colors(
                            activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent,
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { onSpeedChange(1.0f) },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Reset to 1.0x")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
internal fun SleepTimerDialog(
    remainingMs: Long,
    onAddTime: (ms: Long) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep Timer", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (remainingMs > 0) {
                    Text(
                        "Remaining time: ${formatSleepTime(remainingMs)}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        "Timer inactive",
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { onAddTime(15 * 60 * 1000L) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("+15m", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { onAddTime(30 * 60 * 1000L) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("+30m", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { onAddTime(60 * 60 * 1000L) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("+1h", maxLines = 1, softWrap = false)
                    }
                }

                if (remainingMs > 0) {
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(
                        onClick = onCancelTimer,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Cancel Timer")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
internal fun DecoderDialog(
    hardwareDecoding: Boolean,
    onHardwareDecodingChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    // Full-width window capped at 440 dp: the platform-default dialog width is too narrow for the switch row
    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 440.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Hardware Decoding") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                SwitchListItem(
                    title = "Hardware decoder",
                    subtitle = "Faster and uses less battery",
                    checked = hardwareDecoding,
                    icon = P1Icons.Memory,
                    onCheckedChange = onHardwareDecodingChange
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

/** Audio track row title: the label, else the language's display name, else "Track N" ([number] is 1-based). "und" is no language. */
internal fun audioTrackTitle(label: String?, language: String?, number: Int): String {
    label?.takeIf { it.isNotBlank() }?.let { return it }
    val lang = language?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) && !it.equals("zxx", ignoreCase = true) }
    if (lang != null) {
        val name = java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.getDefault())
        return if (name.isNotBlank() && !name.equals(lang, ignoreCase = true)) name else lang
    }
    return "Track $number"
}

/** One row of the audio dialog: [embeddedIndex] is the position among the video's own tracks (null for the attached file). */
private class AudioEntry(
    val title: String,
    val selected: Boolean,
    val embeddedIndex: Int?,
    val group: androidx.media3.common.Tracks.Group,
    val trackIndex: Int
)

/** The track list is read once when the dialog opens (no key), like the original. */
@Composable
internal fun AudioTrackDialog(
    player: Player?,
    externalAudio: ExternalAudio?,
    canAddFile: Boolean,
    onTrackChosen: (index: Int) -> Unit,
    onExternalChosen: () -> Unit,
    onAddFile: () -> Unit,
    onRemoveFile: () -> Unit,
    onDismiss: () -> Unit
) {
    // Fetch audio tracks natively using ExoPlayer.
    val audioTracks = remember {
        val list = mutableListOf<AudioEntry>()
        player?.let { exo ->
            var embedded = 0
            exo.currentTracks.groups.forEach { group ->
                if (group.type == C.TRACK_TYPE_AUDIO) {
                    for (i in 0 until group.length) {
                        val trackFormat = group.getTrackFormat(i)
                        if (externalAudio != null && isExternalAudioFormatId(trackFormat.id)) {
                            list.add(AudioEntry(externalAudio.name, group.isTrackSelected(i), null, group, i))
                        } else {
                            val title = audioTrackTitle(trackFormat.label, trackFormat.language, embedded + 1)
                            list.add(AudioEntry(title, group.isTrackSelected(i), embedded, group, i))
                            embedded++
                        }
                    }
                }
            }
        }
        list
    }

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Audio Tracks") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (audioTracks.isEmpty()) {
                    Text("No audio tracks found.", modifier = Modifier.padding(16.dp))
                } else {
                    audioTracks.forEach { entry ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp)).clickable {
                                    player?.let { exo ->
                                        // Switch to this audio track override
                                        exo.trackSelectionParameters = exo.trackSelectionParameters
                                            .buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                            .addOverride(TrackSelectionOverride(entry.group.mediaTrackGroup, entry.trackIndex))
                                            .build()
                                    }
                                    if (entry.embeddedIndex != null) onTrackChosen(entry.embeddedIndex) else onExternalChosen()
                                    onDismiss()
                                }
                                .padding(16.dp)
                        ) {
                            Icon(P1Icons.Audiotrack, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(entry.title, modifier = Modifier.weight(1f), maxLines = 2)
                            if (entry.selected) {
                                Icon(P1Icons.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                if (canAddFile || externalAudio != null) {
                    // Same stroked buttons as "Local file" in the subtitle panel; the file's name is its row above
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canAddFile) {
                            OutlinedButton(
                                onClick = { onAddFile() },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(P1Icons.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (externalAudio == null) "Add audio file" else "Replace file", fontSize = 13.sp, maxLines = 1)
                            }
                        }
                        if (externalAudio != null) {
                            OutlinedButton(
                                onClick = {
                                    onRemoveFile()
                                    onDismiss()
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(P1Icons.Close, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Remove file", fontSize = 13.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
