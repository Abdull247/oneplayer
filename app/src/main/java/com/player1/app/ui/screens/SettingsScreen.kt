package com.player1.app.ui.screens

import com.player1.app.ui.components.P1ListItem
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.components.P1Switch
import com.player1.app.ui.components.SegmentOption
import com.player1.app.ui.components.SpringySegmentedRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.model.HdrLook
import com.player1.app.model.ResumeMode
import com.player1.app.model.SPEED_PRESETS
import com.player1.app.model.snapSpeedPreset
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.saveable.rememberSaveable
import com.player1.app.ui.components.OpenUrlDialog
import com.player1.app.ui.components.ExcludedFoldersSheet
import com.player1.app.ui.adaptive.centeredMaxWidth
import com.player1.app.ui.components.FrostedHeaderScreen
import com.player1.app.ui.components.floatingBarReserve
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.viewmodel.ReselectAction
import com.player1.app.viewmodel.decideReselect
import com.player1.app.ui.components.TabReselectEffect
import com.player1.app.viewmodel.matchesAnyKeyword
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.icons.mirrorInRtl

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigateToThemePicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val subtitleSettings by viewModel.subtitleSettings.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()

    val showHidden by viewModel.showHidden.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    fun match(vararg keywords: String): Boolean = matchesAnyKeyword(searchQuery, *keywords)

    val scrollState = rememberScrollState()
    TabReselectEffect(viewModel, "settings") {
        if (decideReselect("settings", atTop = scrollState.value == 0, folderOpen = false) == ReselectAction.ScrollToTop) scrollState.animateScrollTo(0)
    }
    var viewportTop by remember { mutableFloatStateOf(0f) }
    FrostedHeaderScreen(title = "Settings", modifier = modifier, scrollOffsetPx = { scrollState.value.toFloat() }) { topPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { viewportTop = it.positionInRoot().y }
                .verticalScroll(scrollState)
                .centeredMaxWidth()
                .padding(top = topPadding)
                .padding(bottom = floatingBarReserve()) // clear floating pill nav
        ) {
            // ── CUSTOMIZE (Appearance, Library view and sort, Player buttons) ──
            CustomizeSections(viewModel, searchQuery, onNavigateToThemePicker)

            // ── PLAYBACK ──
            val subtitleMatch = match(*SUBTITLE_STYLE_KEYWORDS.toTypedArray())
            val playbackMatch = match("seek forward", "seek backward", "default speed", "resume playback", "playback", "speed", "resume", "duration", "audio language", "subtitle language", "language") || subtitleMatch
            if (playbackMatch) {
                if (searchQuery.isBlank()) {
                    PlaybackSectionHeader(title = "Playback")
                }

                // Seek Forward duration selector chips
                if (match("seek forward", "seek", "forward", "duration", "playback")) {
                    SeekDurationTile(
                        title = "Seek forward",
                        currentValue = playerSettings.seekForwardSec,
                        onValueChange = { valSec -> viewModel.updatePlayerSettings { it.copy(seekForwardSec = valSec) } }
                    )
                }

                // Seek Backward duration selector chips
                if (match("seek backward", "seek", "backward", "duration", "playback")) {
                    SeekDurationTile(
                        title = "Seek backward",
                        currentValue = playerSettings.seekBackSec,
                        icon = P1Icons.SkipBackSeconds,
                        onValueChange = { valSec -> viewModel.updatePlayerSettings { it.copy(seekBackSec = valSec) } }
                    )
                }

                // Resume playback: Resume / Start over / Always ask
                if (match("resume playback", "resume", "playback", "position", "start over", "ask", "always ask")) {
                    val resumeOptions = remember { ResumeMode.entries.map { SegmentOption(it.displayName) } }
                    P1ListItem(
                        headlineContent = { Text("Resume playback") },
                        supportingContent = {
                            SpringySegmentedRow(
                                options = resumeOptions,
                                selectedIndex = playerSettings.resumeMode.ordinal,
                                onSelect = { i, _ -> viewModel.updatePlayerSettings { it.copy(resumeMode = ResumeMode.entries[i]) } },
                                modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
                            )
                        },
                        leadingContent = { Icon(P1Icons.Resume, null, modifier = Modifier.size(20.dp)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                // Default playback speed dropdown
                if (match("default speed", "speed", "playback", "rate", "fast", "slow")) {
                    val speedIndex = SPEED_PRESETS.indexOf(snapSpeedPreset(playerSettings.defaultSpeed))
                    P1ListItem(
                        headlineContent = { Text("Default speed") },
                        supportingContent = {
                            Slider(
                                value = speedIndex.toFloat(),
                                onValueChange = { v ->
                                    val speed = SPEED_PRESETS[v.roundToInt().coerceIn(0, SPEED_PRESETS.lastIndex)]
                                    if (speed != playerSettings.defaultSpeed) {
                                        viewModel.updatePlayerSettings { it.copy(defaultSpeed = speed) }
                                    }
                                },
                                valueRange = 0f..SPEED_PRESETS.lastIndex.toFloat(),
                                steps = SPEED_PRESETS.size - 2
                            )
                        },
                        leadingContent = { Icon(P1Icons.Speed, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = {
                            com.player1.app.ui.components.FixedValueLabel(
                                String.format(java.util.Locale.ROOT, "%.2fx", SPEED_PRESETS[speedIndex]).replace(Regex("(\\.\\d)0x$"), "$1x"),
                                "8.88x"
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

                // Preferred languages: picked automatically when a video opens
                if (match("audio language", "preferred audio", "language", "audio", "playback")) {
                    LanguagePickerRow(
                        title = "Audio language",
                        icon = P1Icons.Audiotrack,
                        selected = playerSettings.preferredAudioLanguage,
                        allowOff = false,
                        onSelect = { code -> viewModel.updatePlayerSettings { it.copy(preferredAudioLanguage = code) } }
                    )
                }
                if (match("subtitle language", "preferred subtitle", "language", "subtitles", "captions", "playback")) {
                    LanguagePickerRow(
                        title = "Subtitle language",
                        icon = P1Icons.Subtitles,
                        selected = playerSettings.preferredSubtitleLanguage,
                        allowOff = true,
                        onSelect = { code -> viewModel.updatePlayerSettings { it.copy(preferredSubtitleLanguage = code) } }
                    )
                }

                // Back to list option
                if (match("back to list", "play", "list", "playlist", "next", "after", "end", "playback")) {
                    P1ListItem(
                        headlineContent = { Text("Back to list") },
                        supportingContent = { Text("Return to list after current video", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(P1Icons.BackToList, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = {
                            P1Switch(
                                checked = appSettings.backToList,
                                onCheckedChange = { isChecked ->
                                    viewModel.updateAppSettings { it.copy(backToList = isChecked) }
                                }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                // Subtitle style: expandable row at the end of Playback
                if (subtitleMatch) {
                var styleOpen by rememberSaveable { mutableStateOf(false) }
                SubtitleStyleSection(
                    settings = subtitleSettings,
                    open = styleOpen,
                    searching = searchQuery.isNotBlank(),
                    matches = { keywords -> matchesAnyKeyword(searchQuery, *keywords.toTypedArray()) },
                    onToggle = { styleOpen = !styleOpen },
                    onChange = { updater -> viewModel.updateSubtitleSettings(updater) },
                    scrollOffsetPx = { scrollState.value },
                    pinTopPx = with(LocalDensity.current) { topPadding.toPx() },
                    viewportTopInRoot = { viewportTop }
                )
                }
            }

            if (playbackMatch && searchQuery.isBlank()) {
                com.player1.app.ui.components.SectionDivider(horizontalInset = 16.dp)
            }

            // ── CONTROLS & GESTURES ──
            val controlsMatch = match("volume boost", "boost", "volume", "gesture controls","swipe seek sensitivity", "background playback", "background", "gestures", "swipe", "controls", "haptic feedback", "haptic", "vibration", "vibrate")
            if (controlsMatch) {
                if (searchQuery.isBlank()) {
                    SectionHeader(title = "Controls & Gestures", icon = P1Icons.TouchApp)
                }

                // Gestures toggle
                if (match("gesture controls", "gestures", "swipe", "volume", "brightness", "controls")) {
                    SwitchListItem(
                        title = "Gesture controls",
                        checked = playerSettings.gesturesEnabled,
                        icon = P1Icons.Swipe,
                        onCheckedChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(gesturesEnabled = value) }
                        }
                    )
                }

                // Volume boost toggle (swipe or keys past 100% up to 150%)
                if (match("volume boost", "boost", "volume", "loudness", "louder", "controls")) {
                    SwitchListItem(
                        title = "Volume boost",
                        checked = playerSettings.volumeBoost,
                        icon = P1Icons.VolumeUp,
                        onCheckedChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(volumeBoost = value) }
                        }
                    )
                }

                // Background playback toggle (the player menu switches the same setting)
                if (match("background playback", "background", "audio", "notification", "controls")) {
                    SwitchListItem(
                        title = "Background playback",
                        checked = playerSettings.backgroundPlayback,
                        icon = if (playerSettings.backgroundPlayback) P1Icons.HeadphonesFilled else P1Icons.Headphones,
                        onCheckedChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(backgroundPlayback = value) }
                        }
                    )
                }

                // Haptic feedback toggle (all taps, toggles and slider steps)
                if (match("haptic feedback", "haptic", "vibration", "vibrate", "touch", "controls")) {
                    SwitchListItem(
                        title = "Haptic feedback",
                        checked = appSettings.hapticFeedback,
                        icon = P1Icons.Vibration,
                        onCheckedChange = { value ->
                            viewModel.updateAppSettings { it.copy(hapticFeedback = value) }
                        }
                    )
                }

                // Swipe Seek Sensitivity Slider
                if (playerSettings.gesturesEnabled && match("swipe seek sensitivity", "sensitivity", "swipe", "seek", "gestures")) {
                    P1ListItem(
                        headlineContent = { Text("Swipe seek sensitivity") },
                        supportingContent = {
                            Column {
                                Slider(
                                    value = playerSettings.swipeSeekSensitivity.toFloat().coerceIn(20f, 500f),
                                    onValueChange = {
                                        viewModel.updatePlayerSettings { s -> s.copy(swipeSeekSensitivity = it.toInt()) }
                                    },
                                    valueRange = 20f..500f,
                                    steps = 48
                                )
                            }
                        },
                        leadingContent = { Icon(P1Icons.Swipe, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { com.player1.app.ui.components.FixedValueLabel("${playerSettings.swipeSeekSensitivity}s per inch", "888s per inch") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

            }

            if (controlsMatch && searchQuery.isBlank()) {
                com.player1.app.ui.components.SectionDivider(horizontalInset = 16.dp)
            }

            // ── LIBRARY ──
            val libraryMatch = match("show hidden files", "hidden", "files", "dot", "library", "visibility", "vault", "storage", "excluded folders", "exclude", "folders", "refresh library", "refresh", "rescan", "thumbnail", "cache", "open url", "url", "link", "network stream", "stream")
            if (libraryMatch) {
                if (searchQuery.isBlank()) {
                    SectionHeader(title = "Library", icon = P1Icons.Library)
                }
                if (searchQuery.isBlank() || match("open url", "url", "link", "network stream", "stream", "network")) {
                    var showOpenUrl by rememberSaveable { mutableStateOf(false) }
                    P1ListItem(
                        headlineContent = { Text("Open URL") },
                        leadingContent = { Icon(P1Icons.Link, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { Icon(P1Icons.KeyboardArrowRight, null, modifier = Modifier.size(20.dp).mirrorInRtl()) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showOpenUrl = true }
                    )
                    if (showOpenUrl) {
                        val recentLinks by viewModel.recentLinks.collectAsStateWithLifecycle()
                        OpenUrlDialog(
                            recents = recentLinks,
                            onOpen = { url ->
                                showOpenUrl = false
                                viewModel.rememberLink(url)
                                viewModel.openStream(url)
                            },
                            onClearRecents = { viewModel.clearRecentLinks() },
                            onDismiss = { showOpenUrl = false }
                        )
                    }
                }
                SwitchListItem(
                    title = "Show hidden files",
                    checked = showHidden,
                    icon = P1Icons.Visibility,
                    onCheckedChange = { viewModel.setShowHidden(it) }
                )
                if (searchQuery.isBlank() || match("excluded folders", "exclude", "folders", "hide")) {
                    var showExcludedSheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                    P1ListItem(
                        headlineContent = { Text("Excluded folders") },
                        leadingContent = { Icon(P1Icons.FolderOff, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { Icon(P1Icons.KeyboardArrowRight, null, modifier = Modifier.size(20.dp).mirrorInRtl()) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showExcludedSheet = true }
                    )
                    if (showExcludedSheet) {
                        ExcludedFoldersSheet(viewModel = viewModel, onDismiss = { showExcludedSheet = false })
                    }
                }
                if (searchQuery.isBlank() || match("refresh library", "refresh", "rescan", "scan", "thumbnail", "cache")) {
                    var refreshing by remember { mutableStateOf(false) }
                    P1ListItem(
                        headlineContent = { Text("Refresh library") },
                        leadingContent = { Icon(P1Icons.RefreshLibrary, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = {
                            if (refreshing) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(enabled = !refreshing) {
                            refreshing = true
                            viewModel.refreshLibraryReportingCount { refreshing = false }
                        }
                    )
                    P1ListItem(
                        headlineContent = { Text("Clear thumbnail cache") },
                        leadingContent = { Icon(P1Icons.DeleteSweep, null, modifier = Modifier.size(20.dp)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { viewModel.clearThumbnailCache() }
                    )
                }
            }

            if (libraryMatch && searchQuery.isBlank()) {
                com.player1.app.ui.components.SectionDivider(horizontalInset = 16.dp)
            }

            // ── ADVANCED ──
            val advancedMatch = match("hdr look", "hdr", "tone-mapped", "hardware decoding", "buffer size", "advanced", "hardware", "decoding", "mediacodec", "hw", "buffer", "size", "licences", "licenses", "open source", "about")
            if (advancedMatch) {
                if (searchQuery.isBlank()) {
                    SectionHeader(title = "Advanced", icon = P1Icons.DeveloperMode)
                }

                // Hardware decoding toggle
                if (match("hardware decoding", "hardware", "decoding", "mediacodec", "advanced", "hw")) {
                    SwitchListItem(
                        title = "Hardware decoding",
                        checked = playerSettings.hardwareDecoding,
                        icon = P1Icons.Memory,
                        onCheckedChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(hardwareDecoding = value) }
                        }
                    )
                }

                // HDR look: applies from the next HDR video (the player is rebuilt in place)
                if (match("hdr look", "hdr", "tone", "tone-mapped", "original", "brightness", "advanced")) {
                    val hdrOptions = remember { HdrLook.entries.map { SegmentOption(it.label) } }
                    P1ListItem(
                        headlineContent = { Text("HDR look") },
                        supportingContent = {
                            SpringySegmentedRow(
                                options = hdrOptions,
                                selectedIndex = playerSettings.hdrLook.ordinal,
                                onSelect = { i, _ ->
                                    viewModel.updatePlayerSettings { it.copy(hdrLook = HdrLook.entries[i]) }
                                },
                                modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
                            )
                        },
                        leadingContent = { Icon(P1Icons.Brightness6, null, modifier = Modifier.size(20.dp)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                // Buffer size slider
                if (match("buffer size", "buffer", "size", "seconds", "advanced")) {
                    P1ListItem(
                        headlineContent = { Text("Buffer size") },
                        supportingContent = {
                            Slider(
                                value = playerSettings.bufferSizeSec.toFloat(),
                                onValueChange = {
                                    viewModel.updatePlayerSettings { settings -> settings.copy(bufferSizeSec = it.toInt()) }
                                },
                                valueRange = 1f..60f,
                                steps = 59
                            )
                        },
                        leadingContent = { Icon(P1Icons.Storage, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { com.player1.app.ui.components.FixedValueLabel("${playerSettings.bufferSizeSec}s", "88s") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

                if (match("licences", "licenses", "open source", "open-source", "about", "advanced")) {
                    var showLicences by remember { mutableStateOf(false) }
                    P1ListItem(
                        headlineContent = { Text("Open-source licences") },
                        leadingContent = { Icon(P1Icons.Info, null, modifier = Modifier.size(20.dp)) },
                        trailingContent = { Icon(P1Icons.KeyboardArrowRight, null, modifier = Modifier.size(20.dp).mirrorInRtl()) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLicences = true }
                    )
                    if (showLicences) LicencesDialog(onDismiss = { showLicences = false })
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Version info at bottom
            if (searchQuery.isBlank()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "oneplayer v${com.player1.app.BuildConfig.VERSION_NAME}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

