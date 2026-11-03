package com.player1.app.ui.screens

import com.player1.app.ui.components.P1ListItem
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.selection.toggleable
import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.components.P1Switch
import com.player1.app.ui.components.SegmentOption
import com.player1.app.ui.components.SpringySegmentedRow
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.model.SEEK_STEP_OPTIONS
import com.player1.app.playback.LANGUAGE_DEVICE
import com.player1.app.playback.LANGUAGE_OFF
import com.player1.app.playback.PREFERRED_LANGUAGE_CODES
import com.player1.app.playback.languageDisplayName
import com.player1.app.ui.components.FrostedGlassDropdownMenu
import com.player1.app.ui.components.DropdownMenuItem
import com.player1.app.ui.components.OnePlayMark
import com.player1.app.ui.icons.P1Icons


@Composable
fun SectionHeader(title: String, icon: ImageVector, horizontalPadding: Dp = 16.dp) {
    SectionHeaderRow(title, horizontalPadding) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

/** Section header with the oneplayer play mark as its icon (the Playback section). */
@Composable
fun PlaybackSectionHeader(title: String, horizontalPadding: Dp = 16.dp) {
    SectionHeaderRow(title, horizontalPadding) {
        OnePlayMark(size = 20.dp, base = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SectionHeaderRow(title: String, horizontalPadding: Dp, leading: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 8.dp)
    ) {
        leading()
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            title,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** One compact row: icon, title and the chosen language; tapping opens a frosted dropdown with the languages. */
@Composable
internal fun LanguagePickerRow(
    title: String,
    icon: ImageVector,
    selected: String,
    allowOff: Boolean,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val codes = remember(allowOff) {
        buildList {
            if (allowOff) add(LANGUAGE_OFF)
            add(LANGUAGE_DEVICE)
            addAll(PREFERRED_LANGUAGE_CODES)
        }
    }
    P1ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
        trailingContent = {
            Box {
                Text(
                    languageDisplayName(selected),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FrostedGlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    codes.forEach { code ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    languageDisplayName(code),
                                    fontWeight = if (code == selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (code == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                open = false
                                if (code != selected) onSelect(code)
                            }
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { open = true }
    )
}

@Composable
fun SwitchListItem(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    icon: ImageVector,
    onCheckedChange: (Boolean) -> Unit
) {
    P1ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        leadingContent = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
        trailingContent = {
            P1Switch(checked = checked, onCheckedChange = onCheckedChange, semanticsFromParent = true)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(
            value = checked,
            role = androidx.compose.ui.semantics.Role.Switch,
            onValueChange = onCheckedChange
        )
    )
}

@Composable
fun SeekDurationTile(
    title: String,
    currentValue: Int,
    icon: ImageVector = P1Icons.SkipForwardSeconds,
    onValueChange: (Int) -> Unit
) {
    P1ListItem(
        headlineContent = { Text(title) },
        supportingContent = { SeekStepChips(currentValue, onValueChange = onValueChange) },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/** Jump-length chips (3/5/10/15/30 s) on one line, equal width; shared by the Settings seek tiles and the player skip buttons. */
@Composable
fun SeekStepChips(currentValue: Int, modifier: Modifier = Modifier.padding(top = 8.dp), onValueChange: (Int) -> Unit) {
    val options = remember { SEEK_STEP_OPTIONS.map { SegmentOption("${it}s") } }
    SpringySegmentedRow(
        options = options,
        selectedIndex = SEEK_STEP_OPTIONS.indexOf(currentValue),
        onSelect = { i, _ -> onValueChange(SEEK_STEP_OPTIONS[i]) },
        modifier = modifier.fillMaxWidth()
    )
}

