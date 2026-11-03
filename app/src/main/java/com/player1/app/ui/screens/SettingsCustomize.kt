package com.player1.app.ui.screens

import com.player1.app.ui.components.P1ListItem
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable as plainClickable
import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.components.P1Switch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.player1.app.model.ThemePreset
import com.player1.app.ui.components.SectionDivider
import com.player1.app.ui.components.SegmentOption
import com.player1.app.ui.components.SpringySegmentedRow
import com.player1.app.viewmodel.*
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.icons.mirrorInRtl

/** Extra width (dp) the selected sort chip needs for the direction arrow (16 dp icon plus its gap). */
internal const val SORT_ARROW_EXTRA_DP = 24f

/**
 * Widths for the sort chips: all equal when nothing is selected, otherwise the selected chip is [extraPx] wider than
 * the rest and the others shrink to compensate, so the row always spans [totalPx].
 */
internal fun sortChipWidths(totalPx: Float, count: Int, selected: Int, extraPx: Float): List<Float> {
    if (count <= 0) return emptyList()
    if (selected !in 0 until count) return List(count) { totalPx / count }
    val base = (totalPx - extraPx) / count
    return List(count) { if (it == selected) base + extraPx else base }
}

/**
 * The customisation block at the top of Settings: Appearance (link to the theme picker), Library view, Library sort and
 * the Player buttons switches. Emits its rows into the caller's column. While [searchQuery] is not blank only the rows
 * that match are shown, without headers and dividers (same rule as the other Settings sections).
 */
@Composable
fun CustomizeSections(
    viewModel: MainViewModel,
    searchQuery: String,
    onNavigateToThemePicker: () -> Unit
) {
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val libraryTab by viewModel.libraryTab.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val sortDirection by viewModel.sortDirection.collectAsStateWithLifecycle()
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()

    val searching = searchQuery.isNotBlank()
    fun match(vararg keywords: String): Boolean = matchesAnyKeyword(searchQuery, *keywords)

    // ── APPEARANCE ──
    if (match("appearance", "theme", "color theme", "colour", "color", "palette", "customize", "customise", "customization")) {
        if (!searching) SectionHeader("Appearance", P1Icons.Palette)

        val activeColor = remember(appSettings.themePreset, appSettings.customSeedColor) {
            if (appSettings.themePreset == ThemePreset.FOLLOW_SYSTEM) {
                null
            } else if (appSettings.themePreset == ThemePreset.CUSTOM) {
                appSettings.customSeedColor?.let { Color(it) }
            } else {
                appSettings.themePreset.seedColor?.let { Color(it) }
            }
        } ?: MaterialTheme.colorScheme.primary

        P1ListItem(
            headlineContent = { Text("Color theme") },
            supportingContent = { Text(appSettings.themePreset.displayName, maxLines = 1) },
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(activeColor)
                )
            },
            trailingContent = { Icon(P1Icons.ChevronRight, null, modifier = Modifier.size(20.dp).mirrorInRtl()) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { onNavigateToThemePicker() }
        )
        if (!searching) SectionDivider(horizontalInset = 16.dp)
    }

    // ── LIBRARY VIEW ──
    if (match("library view", "view", "grid", "list", "layout", "tabs", "all videos", "folders", "all folders", "library")) {
        if (!searching) {
            SectionHeader("Library view", P1Icons.Swatches)
            Spacer(modifier = Modifier.height(4.dp))
        }
        // Tab selector: All videos, Folders, All folders
        if (!searching || match("tabs", "all videos", "folders", "all folders", "library view", "library")) {
            val tabOptions = remember { listOf(SegmentOption("All videos", P1Icons.Library), SegmentOption("Folders", P1Icons.Folder), SegmentOption("All folders", P1Icons.AllFolders)) }
            SpringySegmentedRow(
                options = tabOptions,
                selectedIndex = libraryTab.ordinal,
                onSelect = { i, _ -> viewModel.setLibraryTab(LibraryTab.entries[i]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            )
        }
        // View mode selector: Grid vs List
        if (!searching || match("view", "grid", "list", "layout", "library view", "library")) {
            val viewOptions = remember { listOf(SegmentOption("Grid", P1Icons.GridView), SegmentOption("List", P1Icons.ViewListRows)) }
            SpringySegmentedRow(
                options = viewOptions,
                selectedIndex = if (viewMode == LibraryViewMode.GRID) 0 else 1,
                onSelect = { i, _ -> viewModel.setViewMode(if (i == 0) LibraryViewMode.GRID else LibraryViewMode.LIST) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            )
        }
    }

    // ── LIBRARY SORT ──
    if (match("library sort", "sort", "order", "date", "name", "size", "type", "ascending", "descending")) {
        if (!searching) {
            Spacer(modifier = Modifier.height(12.dp))
            SectionHeader("Library sort", P1Icons.SortRows)
            Spacer(modifier = Modifier.height(4.dp))
        }
        val sortModes = remember { listOf(LibrarySortMode.DATE, LibrarySortMode.NAME, LibrarySortMode.SIZE, LibrarySortMode.TYPE) }
        // The arrow always points down and rotates 180 degrees for ascending, so a flip springs instead of swapping
        val sortOptions = remember {
            listOf("Date" to P1Icons.SortDate, "Name" to P1Icons.SortName, "Size" to P1Icons.Storage, "Type" to P1Icons.SortType)
                .map { (label, icon) -> SegmentOption(label, icon, selectedTrailing = P1Icons.ArrowDownward) }
        }
        SpringySegmentedRow(
            options = sortOptions,
            selectedIndex = sortModes.indexOf(sortMode),
            onSelect = { i, _ ->
                viewModel.setSortMode(sortModes[i])
                viewModel.setSortDirection(SortDirection.DESCENDING) // default
            },
            onReselect = {
                val newDir = if (sortDirection == SortDirection.DESCENDING) SortDirection.ASCENDING else SortDirection.DESCENDING
                viewModel.setSortDirection(newDir)
            },
            trailingFlipped = sortDirection == SortDirection.ASCENDING,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
        )
    }
    if (!searching) SectionDivider(horizontalInset = 16.dp)

    // ── PLAYER BUTTONS ──
    val playerButtonsMatch = match("player buttons", "buttons", "player", "previous", "next", "skip back", "skip forward", "rotation lock", "rotation", "lock")
    if (playerButtonsMatch) {
        if (!searching) SectionHeader("Player buttons", P1Icons.TouchApp)

        // Same order as the player bar (NAV_BUTTON_ORDER)
        val navButtons = listOf(
            Triple("prev", "Previous", P1Icons.SkipPrevious),
            Triple("skip_back", "Skip back", P1Icons.SkipBackSeconds),
            Triple("skip_forward", "Skip forward", P1Icons.SkipForwardSeconds),
            Triple("next", "Next", P1Icons.SkipNext),
            Triple("rotation_lock", "Rotation lock", P1Icons.ScreenLockRotation)
        )
        val generic = match("player buttons", "buttons", "player")
        navButtons.forEach { (key, label, icon) ->
            if (!generic && !match(label.lowercase())) return@forEach
            val enabled = playerSettings.visibleNavButtons.contains(key)
            val setEnabled = { value: Boolean ->
                viewModel.updatePlayerSettings { s ->
                    val rest = s.visibleNavButtons.filter { it != key }
                    s.copy(visibleNavButtons = if (value) rest + key else rest)
                }
            }
            P1ListItem(
                headlineContent = { Text(label) },
                leadingContent = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
                trailingContent = { P1Switch(checked = enabled, onCheckedChange = setEnabled) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.plainClickable { setEnabled(!enabled) }
            )
        }
        if (!searching) SectionDivider(horizontalInset = 16.dp)
    }
}
