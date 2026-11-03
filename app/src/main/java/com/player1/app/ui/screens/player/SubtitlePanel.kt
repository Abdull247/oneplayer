package com.player1.app.ui.screens.player

import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.haptics.IconButton
import com.player1.app.ui.haptics.OutlinedButton
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlin.math.roundToInt
import com.player1.app.model.SubtitleSettings
import com.player1.app.model.VideoSubtitleConfig
import com.player1.app.playback.listTextTracks
import com.player1.app.ui.components.FrostedGlassPopup
import com.player1.app.ui.components.SelectedFillAlpha
import java.io.File
import com.player1.app.ui.icons.P1Icons

private class TextTrackInfo(val id: String, val label: String)

/**
 * Subtitle popup in the speed selector's glass and motion, docked to the right edge: track list, a local file
 * button and a Timing & position area.
 * Compose it only while the "subtitle" dialog is active: the track list and the file picker
 * launcher are remembered per open.
 */
@Composable
internal fun SubtitlePanel(
    player: Player?,
    isInitialized: Boolean,
    config: VideoSubtitleConfig,
    subtitleSettings: SubtitleSettings,
    onDismiss: () -> Unit,
    onPickLocalFile: (Uri) -> Unit,
    onToggleTrack: (trackId: String, wasChecked: Boolean) -> Unit,
    onPositionChange: (Float) -> Unit,
    onSyncShift: (deltaMs: Int) -> Unit
) {
    // Side-loaded files are listed from the config below, so only embedded groups come from the player
    val embeddedTextTracks = remember(player, isInitialized) {
        val currentTracks = player?.currentTracks ?: return@remember emptyList<TextTrackInfo>()
        listTextTracks(currentTracks)
            .filter { !it.isCustom }
            .map { TextTrackInfo(id = it.configId, label = it.label) }
    }

    val allAvailableSubtitles = remember(embeddedTextTracks, config.addedPaths) {
        embeddedTextTracks + config.addedPaths.map { path ->
            TextTrackInfo(id = "custom:$path", label = File(path).name)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onPickLocalFile(uri)
    }

    // Side panel so the subtitle line stays visible while Position / Sync are adjusted
    val configuration = LocalConfiguration.current
    val spec = subtitlePanelSpec(
        configuration.screenWidthDp.toFloat(),
        configuration.screenHeightDp.toFloat(),
        positionFraction = subtitleSettings.positionFraction
    )

    FrostedGlassPopup(
        onDismissRequest = onDismiss,
        contentPadding = 16.dp,
        maxWidth = spec.widthDp.dp,
        anchor = when (spec.anchor) {
            PanelAnchor.TOP_END -> Alignment.TopEnd
            PanelAnchor.CENTER_END -> Alignment.CenterEnd
            PanelAnchor.BOTTOM_END -> Alignment.BottomEnd
        },
        maxHeight = spec.maxHeightDp?.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Subtitles",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(P1Icons.Close, "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Tracks",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                if (allAvailableSubtitles.isEmpty()) {
                    Text(
                        "No subtitle tracks available",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                } else {
                    allAvailableSubtitles.forEach { track ->
                        SubtitleTrackRow(
                            label = track.label,
                            checked = config.selectedTrackIds.contains(track.id),
                            onToggle = { was -> onToggleTrack(track.id, was) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { filePickerLauncher.launch("*/*") },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(40.dp)
                    ) {
                        Icon(P1Icons.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Local file", fontSize = 13.sp, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Text(
                    "Timing & position",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp)
                )
                TimingControls(
                    config = config,
                    subtitleSettings = subtitleSettings,
                    onPositionChange = onPositionChange,
                    onSyncShift = onSyncShift
                )
            }
        }
    }
}

/** Selection row in the app's selection style: rounded primaryContainer highlight and a check circle. */
@Composable
private fun SubtitleTrackRow(label: String, checked: Boolean, onToggle: (wasChecked: Boolean) -> Unit) {
    val haptics = com.player1.app.ui.haptics.rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) scheme.primaryContainer.copy(alpha = SelectedFillAlpha) else androidx.compose.ui.graphics.Color.Transparent)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { haptics.toggle(!checked); onToggle(checked) })
            .heightIn(min = 44.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            if (checked) P1Icons.CheckCircle else P1Icons.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (checked) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = scheme.onSurface,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Position and Sync: what changes while watching. Look (size, colours) lives in Settings. */
@Composable
private fun TimingControls(
    config: VideoSubtitleConfig,
    subtitleSettings: SubtitleSettings,
    onPositionChange: (Float) -> Unit,
    onSyncShift: (deltaMs: Int) -> Unit
) {
    val labelWidth = 56.dp
    val valueWidth = 48.dp
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        // Position: bottom of the video (0%) to the top (100%)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Position", fontSize = 13.sp, modifier = Modifier.width(labelWidth))
            Slider(
                value = subtitleSettings.positionFraction,
                onValueChange = onPositionChange,
                valueRange = com.player1.app.model.SUBTITLE_POSITION_MIN..1f,
                steps = com.player1.app.model.SUBTITLE_POSITION_STEPS,
                modifier = Modifier.weight(1f)
            )
            com.player1.app.ui.components.FixedValueLabel(
                "${(subtitleSettings.positionFraction * 100).roundToInt()}%",
                widest = "888%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(valueWidth)
            )
        }
        // Sync
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Sync", fontSize = 13.sp, modifier = Modifier.width(labelWidth))
            Text(
                formatSyncOffset(config.syncOffsetMs),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            SyncButton("-0.5s") { onSyncShift(-500) }
            Spacer(modifier = Modifier.width(6.dp))
            SyncButton("+0.5s") { onSyncShift(500) }
        }
    }
}

@Composable
private fun SyncButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.height(36.dp)
    ) {
        Text(label, fontSize = 12.sp, maxLines = 1)
    }
}
