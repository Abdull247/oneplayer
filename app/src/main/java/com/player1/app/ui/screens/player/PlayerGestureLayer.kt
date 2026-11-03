package com.player1.app.ui.screens.player

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.player1.app.playback.PerfProbe
import com.player1.app.playback.formatScrubDelta
import com.player1.app.playback.relativeSeekTarget
import com.player1.app.ui.components.DottedLevelBar
import com.player1.app.ui.components.FRACTION_SLIDER_STEPS
import com.player1.app.ui.components.FixedValueLabel
import com.player1.app.ui.components.LocalHazeState
import com.player1.app.ui.components.OnePlayMark
import com.player1.app.ui.components.PlayPauseGlyph
import com.player1.app.ui.components.GlassTier
import com.player1.app.ui.components.frostedGlass
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.player1.app.ui.icons.P1Icons

/**
 * Full-screen touch layer: tap (centre = play/pause, edges = toggle controls), double-tap quick
 * seek, horizontal swipe = scrub, vertical swipe left = brightness, right = volume.
 *
 * Compose it only while the player is initialised, gestures are enabled and the screen is not in
 * PiP: the gesture bookkeeping below resets whenever it leaves composition.
 */
@Composable
internal fun PlayerGestureLayer(
    player: Player?,
    activity: Activity?,
    seekState: SeekState,
    indicator: GestureIndicatorState,
    volume: VolumeControl,
    coroutineScope: CoroutineScope,
    seekBackSec: Int,
    seekForwardSec: Int,
    swipeSeekSensitivity: Int,
    totalDuration: Long,
    currentPosition: () -> Long,
    onToggleControls: () -> Unit,
    onFlashIcon: (isPlay: Boolean) -> Unit,
    onQuickSeek: (targetMs: Long) -> Unit,
    onBeginScrub: (startMs: Long) -> Boolean,
    onScrubTo: (targetMs: Long) -> Unit,
    onEndScrub: (finalMs: Long) -> Unit,
    onHoldSpeedStart: () -> Boolean,
    onHoldSpeedEnd: () -> Unit,
    zoom: VideoZoomState
) {
    val context = LocalContext.current
    val latestZoom by rememberUpdatedState(zoom)

    // The pointerInput blocks below live across recompositions: read the latest inputs through these.
    val latestPlayer by rememberUpdatedState(player)
    val latestHaptics by rememberUpdatedState(com.player1.app.ui.haptics.rememberHaptics())
    val latestSeekBackSec by rememberUpdatedState(seekBackSec)
    val latestSeekForwardSec by rememberUpdatedState(seekForwardSec)
    val latestSensitivity by rememberUpdatedState(swipeSeekSensitivity)
    val latestTotalDuration by rememberUpdatedState(totalDuration)
    val latestCurrentPosition by rememberUpdatedState(currentPosition)
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestOnFlashIcon by rememberUpdatedState(onFlashIcon)
    val latestOnQuickSeek by rememberUpdatedState(onQuickSeek)
    val latestOnBeginScrub by rememberUpdatedState(onBeginScrub)
    val latestOnScrubTo by rememberUpdatedState(onScrubTo)
    val latestOnEndScrub by rememberUpdatedState(onEndScrub)
    val latestOnHoldSpeedStart by rememberUpdatedState(onHoldSpeedStart)
    val latestOnHoldSpeedEnd by rememberUpdatedState(onHoldSpeedEnd)

    // Long-press 2x: holding is true while the speed is raised; heldThisGesture also suppresses the tap/drag that
    // would otherwise follow the release
    var holding by remember { mutableStateOf(false) }
    var heldThisGesture by remember { mutableStateOf(false) }
    // Leaving composition mid-hold (PiP, rotation) must give the speed back
    DisposableEffect(Unit) {
        onDispose { if (holding) latestOnHoldSpeedEnd() }
    }

    var startDx by remember { mutableStateOf(0f) }
    var startDy by remember { mutableStateOf(0f) }
    var totalDx by remember { mutableStateOf(0f) }
    var totalDy by remember { mutableStateOf(0f) }

    var initialVolume by remember { mutableStateOf(0f) }
    var initialBrightness by remember { mutableStateOf(0f) }
    val shownBrightnessPct = remember { intArrayOf(-1) }

    val latestVolume by rememberUpdatedState(volume)
    val tickDetent = remember { { latestHaptics.tick() } }
    // Leaving composition mid-pinch (PiP, rotation) settles the zoom
    DisposableEffect(Unit) {
        onDispose { if (latestZoom.pinching) latestZoom.pinchEnd(coroutineScope) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        heldThisGesture = false
                        kotlinx.coroutines.coroutineScope {
                            val holdJob = launch {
                                delay(viewConfiguration.longPressTimeoutMillis)
                                if (!latestZoom.pinching && latestOnHoldSpeedStart()) {
                                    holding = true
                                    latestHaptics.longPress()
                                    heldThisGesture = true
                                }
                            }
                            tryAwaitRelease()
                            holdJob.cancel()
                            if (holding) {
                                holding = false
                                latestOnHoldSpeedEnd()
                            }
                        }
                    },
                    onTap = { offset ->
                        val width = size.width
                        val height = size.height
                        val isInCenter = offset.x in (width * 0.25f)..(width * 0.75f) &&
                                         offset.y in (height * 0.25f)..(height * 0.75f)

                        if (heldThisGesture) {
                            // The release of a 2x hold is not a tap
                        } else if (isInCenter) {
                            latestHaptics.tap()
                            latestPlayer?.let {
                                if (it.isPlaying) {
                                    it.pause()
                                    latestOnFlashIcon(false)
                                } else {
                                    it.play()
                                    latestOnFlashIcon(true)
                                }
                            }
                        } else {
                            latestOnToggleControls()
                        }
                    },
                    onDoubleTap = { offset ->
                        heldThisGesture = false
                        val width = size.width
                        latestHaptics.tap()
                        val seekSec = if (offset.x < width / 2) -latestSeekBackSec else latestSeekForwardSec
                        val basePos = latestPlayer?.currentPosition ?: latestCurrentPosition()
                        val target = relativeSeekTarget(
                            basePos, seekSec * 1000L, latestTotalDuration,
                            latestPlayer?.isCurrentMediaItemSeekable == true
                        )
                        if (target != null) {
                            latestPlayer?.seekTo(target)
                            latestOnQuickSeek(target)

                            // Show Quick Seek Center Indicator
                            indicator.icon = if (seekSec > 0) P1Icons.SkipForwardSeconds else P1Icons.SkipBackSeconds
                            indicator.text = "${if (seekSec > 0) "+" else ""}${seekSec}s"
                            indicator.progress = 0f
                            indicator.showBar = false
                            indicator.visible = true
                            coroutineScope.launch {
                                delay(700)
                                indicator.visible = false
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        startDx = offset.x
                        startDy = offset.y
                        totalDx = 0f
                        totalDy = 0f
                        // A drag that starts out of a 2x hold only releases the hold
                        indicator.gestureType = if (heldThisGesture) GestureKind.Ignored else null
                        seekState.seekStartPosition = latestPlayer?.currentPosition ?: latestCurrentPosition()

                        // Fetch current system brightness/volume
                        initialVolume = latestVolume.level()
                        shownBrightnessPct[0] = -1
                        initialBrightness = activity?.window?.attributes?.screenBrightness ?: 0.5f
                        if (initialBrightness < 0f) initialBrightness = 0.5f
                    },
                    onDrag = { change, dragAmount ->
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y

                        val screenWidth = size.width.toFloat()
                        val screenHeight = size.height.toFloat()

                        if (indicator.gestureType == null) {
                            if (Math.abs(totalDx) > Math.abs(totalDy) && Math.abs(totalDx) > 30) {
                                val startMs = latestPlayer?.currentPosition ?: latestCurrentPosition()
                                // Ignored when there is nothing to scrub, so the check is not repeated per move
                                indicator.gestureType =
                                    if (latestTotalDuration > 0 && latestOnBeginScrub(startMs)) GestureKind.Seek else GestureKind.Ignored
                            } else if (Math.abs(totalDy) > Math.abs(totalDx) && Math.abs(totalDy) > 30) {
                                indicator.gestureType = if (startDx < screenWidth / 2f) GestureKind.Brightness else GestureKind.Volume
                            }
                        }

                        PerfProbe.timed { when (indicator.gestureType) {
                            GestureKind.Brightness -> {
                                val delta = -totalDy / screenHeight
                                val pct = ((initialBrightness + delta * 1.5f).coerceIn(0f, 1f) * 100f).roundToInt()
                                // Whole percent only: the window and the pill are touched when it changes, not per move
                                if (pct != shownBrightnessPct[0]) {
                                    shownBrightnessPct[0] = pct
                                    val layoutParams = activity?.window?.attributes
                                    layoutParams?.screenBrightness = pct / 100f
                                    activity?.window?.attributes = layoutParams

                                    indicator.icon = P1Icons.Brightness6
                                    indicator.text = "$pct%"
                                    indicator.progress = pct / 100f
                                    indicator.boostStart = 1f
                                    indicator.showBar = true
                                }
                                indicator.visible = true
                            }
                            GestureKind.Volume -> {
                                val delta = -totalDy / screenHeight
                                val applied = latestVolume.setLevel(initialVolume + delta * 1.5f)
                                latestVolume.show(indicator, applied)
                            }
                            GestureKind.Seek -> {
                                val total = latestTotalDuration.coerceAtLeast(0L)
                                val densityDpi = context.resources.displayMetrics.densityDpi
                                val dragInches = totalDx / densityDpi.toFloat()
                                val deltaSec = (dragInches * latestSensitivity).toDouble()
                                val target = (seekState.seekStartPosition + (deltaSec * 1000.0).toLong()).coerceIn(0L, total)

                                // The player itself seeks; the clamped target is read back for the pill
                                latestOnScrubTo(target)
                                val shown = seekState.seekValue

                                indicator.text = formatTimeMs(shown)
                                indicator.seekDeltaText = formatScrubDelta(shown - seekState.seekStartPosition)
                                indicator.visible = true
                            }
                            else -> Unit
                        } }
                    },
                    onDragEnd = {
                        PerfProbe.report("gesture ${indicator.gestureType}", latestPlayer as? androidx.media3.exoplayer.ExoPlayer)
                        if (indicator.gestureType == GestureKind.Seek) {
                            latestOnEndScrub(seekState.seekValue)
                        }
                        indicator.visible = false
                        indicator.gestureType = null
                    },
                    onDragCancel = {
                        // A second finger (pinch) cancels the swipe: a scrub in progress goes back to where it began
                        if (indicator.gestureType == GestureKind.Seek) {
                            latestOnEndScrub(if (latestZoom.pinching) seekState.seekStartPosition else seekState.seekValue)
                        }
                        indicator.visible = false
                        indicator.gestureType = null
                    }
                )
            }
            // Innermost, so it sees the pointers first: with two fingers down it consumes them and the tap and swipe
            // detectors above cancel themselves
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var consumeRest = false
                    var pinchFingers = 0
                    var pinchIdSum = 0L
                    do {
                        val event = awaitPointerEvent()
                        var fingers = 0
                        var idSum = 0L
                        var sx = 0f
                        var sy = 0f
                        for (c in event.changes) {
                            if (c.pressed) {
                                fingers++
                                idSum += c.id.value
                                sx += c.position.x
                                sy += c.position.y
                            }
                        }
                        if (fingers >= 2) {
                            val fx = sx / fingers
                            val fy = sy / fingers
                            var spanSum = 0f
                            for (c in event.changes) {
                                if (c.pressed) spanSum += kotlin.math.hypot(c.position.x - fx, c.position.y - fy)
                            }
                            val span = spanSum / fingers * 2f
                            val z = latestZoom
                            if (!z.pinching) {
                                if (z.pinchStart(fx, fy, span)) {
                                    consumeRest = true
                                    pinchFingers = fingers
                                    pinchIdSum = idSum
                                }
                            } else if (fingers != pinchFingers || idSum != pinchIdSum) {
                                pinchFingers = fingers
                                pinchIdSum = idSum
                                z.pinchRebase(fx, fy, span)
                            } else {
                                z.pinchMove(fx, fy, span, tickDetent)
                            }
                        } else if (latestZoom.pinching) {
                            latestZoom.pinchEnd(coroutineScope)
                        }
                        if (consumeRest) event.changes.fastForEach { it.consume() }
                    } while (event.changes.fastAny { it.pressed })
                    if (latestZoom.pinching) latestZoom.pinchEnd(coroutineScope)
                }
            }
    )
}

/** Tap-only layer so the controls stay reachable when gestures are turned off. */
@Composable
internal fun PlayerTapOnlyLayer(onToggleControls: () -> Unit) {
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { latestOnToggleControls() }
                )
            }
    )
}

/** Pill for volume / brightness feedback, in the centre. The seek pill is [SeekPill]. */
@Composable
internal fun GestureIndicator(indicator: GestureIndicatorState) {
    val hazeState = LocalHazeState.current
    Box(modifier = Modifier.fillMaxSize().graphicsLayer(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .width(220.dp)
                .frostedGlass(
                    hazeState = hazeState,
                    tier = GlassTier.Surface,
                    shape = RoundedCornerShape(22.dp)
                )
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Icon(
                imageVector = indicator.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = indicator.text,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
            // Always drawn (the quick-seek pill has no level, so it only reserves the room): the pill never changes size
            Spacer(modifier = Modifier.height(10.dp))
            if (indicator.showBar) {
                DottedLevelBar(
                    progress = indicator.progress,
                    // 5% notches over the whole scale, like the percentage sliders
                    steps = if (indicator.boostStart < 1f) 29 else FRACTION_SLIDER_STEPS,
                    boostStart = indicator.boostStart
                )
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

/**
 * Centre-screen time + delta pill ("06:47 +00:29"), shared by the seek-bar scrub and the horizontal swipe.
 * Non-interactive. The text state is read only inside this composable, so scrubbing recomposes just the
 * pill; the last text stays through the fade-out.
 */
@Composable
internal fun SeekPill(indicator: GestureIndicatorState, modifier: Modifier = Modifier) {
    val hazeState = LocalHazeState.current
    val motion = rememberMotion()
    AnimatedVisibility(
        visible = indicator.visible && indicator.gestureType == GestureKind.Seek,
        enter = fadeIn(motion.fastEnter()) + scaleIn(motion.fastEnter(), initialScale = Motion.PopupEnterScale),
        exit = fadeOut(motion.fastExit()) + scaleOut(motion.fastExit(), targetScale = Motion.PopupExitScale),
        modifier = modifier
    ) {
        // Sized for the widest value of this scrub: once an hour-long value shows, the pill keeps the wide size
        var wide by remember { mutableStateOf(false) }
        if (indicator.text.length > 5 || indicator.seekDeltaText.length > 6) wide = true
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .frostedGlass(hazeState, GlassTier.Surface, shape = RoundedCornerShape(22.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            FixedValueLabel(
                text = indicator.text,
                widest = if (wide) "8:88:88" else "88:88",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(10.dp))
            FixedValueLabel(
                text = indicator.seekDeltaText,
                widest = if (wide) "+8:88:88" else "+88:88",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Small Surface-tier pill near the top for short hints: "2x" while held, the aspect mode, A-B repeat
 * steps. [text] null hides it; the last text stays through the fade-out.
 */
@Composable
internal fun HintPill(text: String?, modifier: Modifier = Modifier) {
    val hazeState = LocalHazeState.current
    val motion = rememberMotion()
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(motion.fastEnter()),
        exit = fadeOut(motion.fastExit()),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .padding(top = 64.dp)
                .frostedGlass(hazeState, GlassTier.Surface, shape = RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = shown,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Small pill with the zoom ("1.4x") while pinching and a moment after; a fixed width, so the digits never move it. */
@Composable
internal fun ZoomPill(zoom: VideoZoomState, modifier: Modifier = Modifier) {
    val hazeState = LocalHazeState.current
    val motion = rememberMotion()
    AnimatedVisibility(
        visible = zoom.pillVisible,
        enter = fadeIn(motion.fastEnter()),
        exit = fadeOut(motion.fastExit()),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .padding(top = 64.dp)
                .frostedGlass(hazeState, GlassTier.Surface, shape = RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            FixedValueLabel(
                text = zoom.pillText,
                widest = "8.8x",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Play / pause icon that fades out after a centre tap. Pass `Modifier.align(Alignment.Center)`. */
@Composable
internal fun PlaybackFlashIcon(
    visible: Boolean,
    isPlay: Boolean,
    modifier: Modifier = Modifier
) {
    val hazeState = LocalHazeState.current
    val flashAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = rememberMotion().standard(),
        label = "flashAlpha"
    )

    if (flashAlpha > 0f) {
        Box(
            modifier = modifier.graphicsLayer { this.alpha = flashAlpha },
            contentAlignment = Alignment.Center
        ) {
            // Background layer
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .frostedGlass(hazeState, GlassTier.Surface, shape = CircleShape)
            )

            // Icon layer on top
            // isPlay shows the play mark, otherwise the pause bars, both centred in the same box
            PlayPauseGlyph(playing = !isPlay, size = 50.dp, pauseAccent = MaterialTheme.colorScheme.primary)
        }
    }
}
