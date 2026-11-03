package com.player1.app.ui.screens.player

import com.player1.app.ui.haptics.Slider
import com.player1.app.ui.haptics.IconButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import com.player1.app.playback.formatScrubDelta
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.player1.app.model.NAV_BUTTON_ORDER
import com.player1.app.model.VideoItem
import com.player1.app.ui.components.DropdownMenuItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.player1.app.ui.components.OnePlayMark
import com.player1.app.ui.components.PlayPauseGlyph
import com.player1.app.ui.components.FrostedGlassDropdownMenu
import com.player1.app.ui.motion.rememberMotion
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.icons.mirrorInRtl

/** Tint of the A-B repeat band over the seek bar track. */
private const val AB_BAND_ALPHA = 0.35f

/** The player chrome sits on the black video scrim in both themes, so its icons are light, not theme colours. */
private val ChromeIconColor = Color.White.copy(alpha = 0.92f)
private val ChromeIconDisabledColor = Color.White.copy(alpha = 0.4f)

/**
 * Fading controls layer: top bar (back, title, PiP, overflow menu) and bottom bar (seek bar,
 * time label, nav buttons). Stateless: PlayerScreen owns every value and handles every action.
 */
@Composable
internal fun PlayerControlsOverlay(
    visible: Boolean,
    title: String,
    player: Player?,
    seekState: SeekState,
    indicator: GestureIndicatorState,
    currentPosition: () -> Long,
    totalDuration: Long,
    defaultSpeed: Float,
    visibleNavButtons: List<String>,
    currentIndex: Int,
    navCount: Int,
    rotationLocked: Boolean,
    backgroundPlaybackEnabled: Boolean,
    isPrivate: Boolean,
    sleepTimeRemainingMs: Long,
    menuExpanded: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onEnterMiniPlayer: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onMenuDismissFinished: () -> Unit,
    onSelectDialog: (type: PlayerDialog) -> Unit,
    onMenuToggleRotationLock: () -> Unit,
    onMenuToggleBackgroundPlayback: () -> Unit,
    onToggleRotationLock: () -> Unit,
    seekBackSec: Int,
    seekForwardSec: Int,
    canSeek: Boolean,
    onSeekBy: (deltaSec: Int) -> Unit,
    onPreviousVideo: () -> Unit,
    onNextVideo: () -> Unit,
    onInteraction: () -> Unit,
    onBeginScrub: (startMs: Long) -> Boolean,
    onScrubTo: (targetMs: Long) -> Unit,
    onEndScrub: (finalMs: Long) -> Unit,
    aspectLabel: String,
    onCycleAspect: () -> Unit,
    abAMs: Long,
    abBMs: Long,
    onSeekBarLongPress: () -> Unit,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit
) {
    val isSeeking = seekState.isSeeking
    val motion = rememberMotion()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.standardEnter()),
        exit = fadeOut(motion.standardExit()),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isSeeking) 0.0f else 0.4f))
        ) {
            // Top Bar
            if (!isSeeking) {
                PlayerTopBar(
                    title = title,
                    defaultSpeed = defaultSpeed,
                    rotationLocked = rotationLocked,
                    visibleNavButtons = visibleNavButtons,
                    backgroundPlaybackEnabled = backgroundPlaybackEnabled,
                    isPrivate = isPrivate,
                    sleepTimeRemainingMs = sleepTimeRemainingMs,
                    menuExpanded = menuExpanded,
                    onBack = onBack,
                    onEnterPip = onEnterPip,
                    onEnterMiniPlayer = onEnterMiniPlayer,
                    onOpenMenu = onOpenMenu,
                    onDismissMenu = onDismissMenu,
                    onMenuDismissFinished = onMenuDismissFinished,
                    onSelectDialog = onSelectDialog,
                    onMenuToggleRotationLock = onMenuToggleRotationLock,
                    onMenuToggleBackgroundPlayback = onMenuToggleBackgroundPlayback,
                    aspectLabel = aspectLabel,
                    onCycleAspect = onCycleAspect,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // Bottom Seekbar & Navigation
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .align(Alignment.BottomCenter)
            ) {
                val displayPosition: () -> Long = { if (isSeeking) seekState.seekValue else currentPosition() }

                PlayerSeekBar(
                    player = player,
                    seekState = seekState,
                    indicator = indicator,
                    displayPosition = displayPosition,
                    currentPosition = currentPosition,
                    totalDuration = totalDuration,
                    onInteraction = onInteraction,
                    onBeginScrub = onBeginScrub,
                    onScrubTo = onScrubTo,
                    onEndScrub = onEndScrub,
                    abAMs = abAMs,
                    abBMs = abBMs,
                    onLongPress = onSeekBarLongPress
                )

                // Timestamps & Nav Buttons Row - remain in composition so bottom column never shifts/jumps
                PlayerNavRow(
                    isSeeking = isSeeking,
                    displayPosition = displayPosition,
                    totalDuration = totalDuration,
                    visibleNavButtons = visibleNavButtons,
                    currentIndex = currentIndex,
                    navCount = navCount,
                    rotationLocked = rotationLocked,
                    seekBackSec = seekBackSec,
                    seekForwardSec = seekForwardSec,
                    canSeek = canSeek,
                    onSeekBy = onSeekBy,
                    onPreviousVideo = onPreviousVideo,
                    onNextVideo = onNextVideo,
                    onToggleRotationLock = onToggleRotationLock,
                    isPlaying = isPlaying,
                    onTogglePlayPause = onTogglePlayPause
                )
            }
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    defaultSpeed: Float,
    rotationLocked: Boolean,
    visibleNavButtons: List<String>,
    backgroundPlaybackEnabled: Boolean,
    isPrivate: Boolean,
    sleepTimeRemainingMs: Long,
    menuExpanded: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onEnterMiniPlayer: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onMenuDismissFinished: () -> Unit,
    onSelectDialog: (type: PlayerDialog) -> Unit,
    onMenuToggleRotationLock: () -> Unit,
    onMenuToggleBackgroundPlayback: () -> Unit,
    aspectLabel: String,
    onCycleAspect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(P1Icons.ArrowBack, "Back", tint = ChromeIconColor, modifier = Modifier.mirrorInRtl())
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        // Picture-in-Picture / Popup button
        // Not offered for private (vault) videos: PiP would keep them on screen outside the vault
        if (!isPrivate) {
            IconButton(onClick = onEnterPip) {
                Icon(P1Icons.PictureInPicture, "Popup Mode", tint = ChromeIconColor)
            }
        }

        // Overflow Menu
        Box {
            IconButton(onClick = onOpenMenu) {
                Icon(P1Icons.MoreVert, "More Options", tint = ChromeIconColor)
            }
            FrostedGlassDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = onDismissMenu,
                onDismissFinished = onMenuDismissFinished
            ) {
                DropdownMenuItem(
                      text = { Text("Subtitle settings") },
                      leadingIcon = { Icon(P1Icons.Subtitles, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = { onSelectDialog(PlayerDialog.Subtitle) }
                )
                DropdownMenuItem(
                      text = { Text("Speed (${String.format(java.util.Locale.ROOT, "%.2fx", defaultSpeed)})") },
                      leadingIcon = { Icon(P1Icons.Speed, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = { onSelectDialog(PlayerDialog.Speed) }
                )
                DropdownMenuItem(
                      text = { Text("Audio tracks") },
                      leadingIcon = { Icon(P1Icons.Audiotrack, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = { onSelectDialog(PlayerDialog.Audio) }
                )
                DropdownMenuItem(
                      text = { Text("Aspect: $aspectLabel") },
                      leadingIcon = { Icon(P1Icons.AspectRatio, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = onCycleAspect
                )
                DropdownMenuItem(
                      text = { Text("HW/SW Decoder") },
                      leadingIcon = { Icon(P1Icons.Memory, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = { onSelectDialog(PlayerDialog.Decoder) }
                )
                if (showRotationLockInMenu(visibleNavButtons)) DropdownMenuItem(
                      text = { Text(if (rotationLocked) "Unlock rotation" else "Lock rotation") },
                      leadingIcon = {
                        Crossfade(targetState = rotationLocked, animationSpec = rememberMotion().fast()) { locked ->
                            Icon(if (locked) P1Icons.ScreenLockRotation else P1Icons.ScreenRotation, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                      },
                      onClick = onMenuToggleRotationLock
                )
                if (!isPrivate) {
                    DropdownMenuItem(
                          text = { Text(if (backgroundPlaybackEnabled) "Background Playback: On" else "Background Playback: Off") },
                          leadingIcon = {
                            Crossfade(targetState = backgroundPlaybackEnabled, animationSpec = rememberMotion().fast()) { enabled ->
                                Icon(if (enabled) P1Icons.HeadphonesFilled else P1Icons.Headphones, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                          },
                          onClick = onMenuToggleBackgroundPlayback
                    )
                    // Same reason as the PiP button: a floating copy of a private video would sit outside the vault
                    DropdownMenuItem(
                        text = { Text("Mini player") },
                        leadingIcon = { Icon(P1Icons.MiniPlayer, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                        onClick = onEnterMiniPlayer
                    )
                }
                DropdownMenuItem(
                    text = {
                        val suffix = if (sleepTimeRemainingMs > 0) " (${formatSleepTime(sleepTimeRemainingMs)})" else ""
                        Text("Sleep Timer$suffix")
                    },
                    leadingIcon = { Icon(P1Icons.Snooze, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    onClick = { onSelectDialog(PlayerDialog.SleepTimer) }
                )
            }
        }
    }
}

@Composable
private fun PlayerSeekBar(
    player: Player?,
    seekState: SeekState,
    indicator: GestureIndicatorState,
    displayPosition: () -> Long,
    currentPosition: () -> Long,
    totalDuration: Long,
    onInteraction: () -> Unit,
    onBeginScrub: (startMs: Long) -> Boolean,
    onScrubTo: (targetMs: Long) -> Unit,
    onEndScrub: (finalMs: Long) -> Unit,
    abAMs: Long,
    abBMs: Long,
    onLongPress: () -> Unit
) {
    val markerColor = MaterialTheme.colorScheme.tertiary
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val haptics = com.player1.app.ui.haptics.rememberHaptics()
    val tickGate = remember { com.player1.app.ui.haptics.MediaTimeTickGate() }
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)
    val inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    // Reused every frame: the bar redraws with each position tick
    val trackPath = remember { Path() }
    val activeTicks = remember { ArrayList<Offset>(101) }
    val inactiveTicks = remember { ArrayList<Offset>(101) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .padding(horizontal = 10.dp)
        ) {
            val trackWidth = size.width
            val centerY = size.height / 2f
            val strokeWidthPx = 4.dp.toPx()

            val fraction = if (totalDuration > 0) (displayPosition().toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f) else 0f
            val currentXPx = trackWidth * fraction

            val radius = strokeWidthPx / 2f
            val left = CornerRadius(radius, radius)
            val square = CornerRadius.Zero
            val top = centerY - radius
            val bottom = centerY + radius

            // Active track: rounded outer (left) end, straight join under the head
            if (currentXPx > 0f) {
                trackPath.rewind()
                trackPath.addRoundRect(
                    RoundRect(
                        left = 0f, top = top, right = currentXPx, bottom = bottom,
                        topLeftCornerRadius = left, bottomLeftCornerRadius = left,
                        topRightCornerRadius = square, bottomRightCornerRadius = square
                    )
                )
                drawPath(trackPath, activeColor)
            }
            // Inactive track: straight join under the head, rounded outer (right) end
            if (currentXPx < trackWidth) {
                trackPath.rewind()
                trackPath.addRoundRect(
                    RoundRect(
                        left = currentXPx, top = top, right = trackWidth, bottom = bottom,
                        topLeftCornerRadius = square, bottomLeftCornerRadius = square,
                        topRightCornerRadius = left, bottomRightCornerRadius = left
                    )
                )
                drawPath(trackPath, inactiveColor)
            }

            // Ticks inside line: two point batches (round caps = dots) instead of 101 circles
            val numDots = 100
            activeTicks.clear()
            inactiveTicks.clear()
            for (i in 0..numDots) {
                val cx = trackWidth * (i.toFloat() / numDots)
                (if (cx <= currentXPx) activeTicks else inactiveTicks).add(Offset(cx, centerY))
            }
            val tickDiameter = strokeWidthPx * 0.8f
            drawPoints(activeTicks, PointMode.Points, tickColor, tickDiameter, StrokeCap.Round)
            drawPoints(inactiveTicks, PointMode.Points, inactiveTickColor, tickDiameter, StrokeCap.Round)

            // A-B repeat: a faint band between the points and a small marker at each
            if (totalDuration > 0 && abAMs >= 0L) {
                val ax = trackWidth * (abAMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                val markerHalfWidth = 1.5.dp.toPx()
                val markerHalfHeight = 8.dp.toPx()
                if (abBMs > abAMs) {
                    val bx = trackWidth * (abBMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                    drawRect(
                        color = markerColor.copy(alpha = AB_BAND_ALPHA),
                        topLeft = Offset(ax, top),
                        size = androidx.compose.ui.geometry.Size(bx - ax, bottom - top)
                    )
                    drawRoundRect(
                        color = markerColor,
                        topLeft = Offset(bx - markerHalfWidth, centerY - markerHalfHeight),
                        size = androidx.compose.ui.geometry.Size(markerHalfWidth * 2, markerHalfHeight * 2),
                        cornerRadius = CornerRadius(markerHalfWidth, markerHalfWidth)
                    )
                }
                drawRoundRect(
                    color = markerColor,
                    topLeft = Offset(ax - markerHalfWidth, centerY - markerHalfHeight),
                    size = androidx.compose.ui.geometry.Size(markerHalfWidth * 2, markerHalfHeight * 2),
                    cornerRadius = CornerRadius(markerHalfWidth, markerHalfWidth)
                )
            }

            // Seek head, centred on the track at the played/remaining join
            drawCircle(color = activeColor, radius = 6.5.dp.toPx(), center = Offset(currentXPx, centerY))
        }

        Slider(
            value = displayPosition().toFloat().coerceIn(0f, if (totalDuration > 0) totalDuration.toFloat() else 1f),
            onValueChange = { newValue ->
                if (!seekState.isSeeking) {
                    if (totalDuration <= 0) return@Slider
                    val startMs = player?.currentPosition ?: currentPosition()
                    if (!onBeginScrub(startMs)) return@Slider
                    tickGate.begin(startMs)
                    indicator.gestureType = GestureKind.Seek
                }
                val target = newValue.toLong().coerceIn(0L, totalDuration.coerceAtLeast(0L))
                onScrubTo(target)
                if (tickGate.accept(target, totalDuration)) haptics.tick()

                val shown = seekState.seekValue
                indicator.text = formatTimeMs(shown)
                indicator.seekDeltaText = formatScrubDelta(shown - seekState.seekStartPosition)
                // No onInteraction here: auto-hide is held while scrubbing and restarts when the scrub ends
                indicator.visible = true
            },
            onValueChangeFinished = {
                tickGate.end()
                if (seekState.isSeeking) onEndScrub(seekState.seekValue)
                indicator.visible = false
                indicator.gestureType = null
                onInteraction()
            },
            valueRange = 0f..(if (totalDuration > 0) totalDuration.toFloat() else 1f),
            haptics = false,
            colors = SliderDefaults.colors(
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
                thumbColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                // Hidden A-B repeat: a still long-press (no drag, so no scrub) on the bar
                // Watched on the Initial pass because the Slider consumes the press itself; after it fires the
                // rest of the gesture is consumed so the release does not also seek
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                                if (change.changedToUp() ||
                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) return@withTimeoutOrNull false
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }
                        if (held == null) {
                            latestOnLongPress()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                }
        )
    }
}

@Composable
private fun PlayerNavRow(
    isSeeking: Boolean,
    displayPosition: () -> Long,
    totalDuration: Long,
    visibleNavButtons: List<String>,
    currentIndex: Int,
    navCount: Int,
    rotationLocked: Boolean,
    seekBackSec: Int,
    seekForwardSec: Int,
    canSeek: Boolean,
    onSeekBy: (deltaSec: Int) -> Unit,
    onPreviousVideo: () -> Unit,
    onNextVideo: () -> Unit,
    onToggleRotationLock: () -> Unit,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .graphicsLayer { alpha = if (isSeeking) 0f else 1f }
    ) {
        val duration = VideoItem(
            id = "",
            title = "",
            path = "",
            extension = "",
            durationMs = displayPosition(),
            sizeBytes = 0,
            dateAdded = java.util.Date()
        ).formattedDuration

        val total = VideoItem(
            id = "",
            title = "",
            path = "",
            extension = "",
            durationMs = totalDuration,
            sizeBytes = 0,
            dateAdded = java.util.Date()
        ).formattedDuration

        val timeText = "$duration / $total"
        // Time label (about 7.5 dp per 12 sp monospace char) plus the buttons and the play button, 48 dp each.
        // When they do not fit on one line (narrow phone, all buttons on) the label gets its own line above.
        val buttonCount = NAV_BUTTON_ORDER.count { it in visibleNavButtons } + 1
        val stacked = maxWidth < (timeText.length * 7.5f + 8f).dp + (48 * buttonCount).dp

        @Composable
        fun TimeLabel() = Text(
            timeText,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )

        @Composable
        fun Buttons() {
        // Fixed order; the stored list only says which buttons are enabled.
        NAV_BUTTON_ORDER.filter { it in visibleNavButtons }.forEach { buttonKey ->
          when (buttonKey) {
          "skip_back" -> {
            IconButton(onClick = { onSeekBy(-seekBackSec) }, enabled = !isSeeking && canSeek) {
                Icon(P1Icons.SkipBackSeconds, "Back ${seekBackSec} seconds", modifier = Modifier.size(28.dp), tint = ChromeIconColor)
            }
          }

          "skip_forward" -> {
            IconButton(onClick = { onSeekBy(seekForwardSec) }, enabled = !isSeeking && canSeek) {
                Icon(P1Icons.SkipForwardSeconds, "Forward ${seekForwardSec} seconds", modifier = Modifier.size(28.dp), tint = ChromeIconColor)
            }
          }

          "prev" -> {
            IconButton(
                onClick = onPreviousVideo,
                enabled = currentIndex > 0 && !isSeeking
            ) {
                Icon(P1Icons.SkipPrevious, null, modifier = Modifier.size(28.dp), tint = if (currentIndex > 0) ChromeIconColor else ChromeIconDisabledColor)
            }
          }

          "next" -> {
            IconButton(
                onClick = onNextVideo,
                enabled = currentIndex < navCount - 1 && !isSeeking
            ) {
                Icon(P1Icons.SkipNext, null, modifier = Modifier.size(28.dp), tint = if (currentIndex < navCount - 1) ChromeIconColor else ChromeIconDisabledColor)
            }
          }
          "rotation_lock" -> {
            IconButton(
                onClick = onToggleRotationLock,
                enabled = !isSeeking
            ) {
                Crossfade(targetState = rotationLocked, animationSpec = rememberMotion().fast()) { locked ->
                    Icon(if (locked) P1Icons.ScreenLockRotation else P1Icons.ScreenRotation, null, tint = ChromeIconColor)
                }
            }
          }
          }
        }
        // Hard-wired, not one of the optional nav buttons: always the last (end) control
        IconButton(onClick = onTogglePlayPause, enabled = !isSeeking) {
            Crossfade(targetState = isPlaying, animationSpec = rememberMotion().fast()) { playing ->
                PlayPauseGlyph(playing = playing, size = 28.dp, base = ChromeIconColor, pauseAccent = MaterialTheme.colorScheme.primary)
            }
        }
        }

        if (stacked) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TimeLabel()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) { Buttons() }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TimeLabel()
                Spacer(modifier = Modifier.weight(1f))
                Buttons()
            }
        }
    }
}
