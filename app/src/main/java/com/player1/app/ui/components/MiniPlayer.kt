package com.player1.app.ui.components

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.player1.app.R
import com.player1.app.playback.MiniInsets
import com.player1.app.playback.MiniPlayerSpec
import com.player1.app.playback.MiniPos
import com.player1.app.playback.MiniSize
import com.player1.app.playback.PlaybackEvent
import com.player1.app.playback.PlaybackHolder
import com.player1.app.playback.PlayerController
import com.player1.app.playback.clampMiniPos
import com.player1.app.playback.miniBaseWidth
import com.player1.app.playback.miniBounds
import com.player1.app.playback.miniCornerPos
import com.player1.app.playback.miniPlayerSize
import com.player1.app.playback.pipAspectRatio
import com.player1.app.playback.snapMiniCorner
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.haptics.IconButton
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import com.player1.app.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** Glass frame around the video; the video corners (12 dp) plus this give the 16 dp frame corners (concentric). */
private val MiniFramePadding = 4.dp
private val MiniVideoRadius = 12.dp
private val MiniChromeIconColor = Color.White.copy(alpha = 0.92f)
private const val CONTROLS_AUTO_HIDE_MS = 3000L

/** What the mini player redraws on; the position is left out on purpose (it changes twice a second). */
private data class MiniUi(val isPlaying: Boolean, val aspect: Float, val error: String?, val videoId: String?)

/**
 * The in-app mini player: a small floating video over the library, vault and settings screens, for the
 * video the (app-scoped) [PlayerController] is playing. All state lives in [PlaybackHolder.mini] and the controller;
 * this only draws it. Hidden while the full player or system Picture-in-Picture is showing.
 */
@Composable
fun MiniPlayerHost(
    holder: PlaybackHolder,
    viewModel: MainViewModel,
    currentRoute: String,
    chromeStart: Dp,
    chromeBottom: Dp,
    onExpand: (videoId: String) -> Unit
) {
    val active by holder.mini.active.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val isInPip by rememberIsInPip(activity)
    val motion = rememberMotion()
    // No exit transition: the view must let go of the player at once when the full player takes over
    AnimatedVisibility(
        visible = active && !currentRoute.startsWith("player/") && !isInPip,
        enter = fadeIn(motion.standardEnter()),
        exit = ExitTransition.None
    ) {
        MiniPlayerContent(holder, viewModel, chromeStart, chromeBottom, onExpand)
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun MiniPlayerContent(
    holder: PlaybackHolder,
    viewModel: MainViewModel,
    chromeStart: Dp,
    chromeBottom: Dp,
    onExpand: (videoId: String) -> Unit
) {
    // Active means the controller exists; if it was released meanwhile there is nothing to show
    val controller = remember { holder.peek() } ?: return
    val player by controller.player.collectAsStateWithLifecycle()
    val ui by remember(controller) {
        controller.state.map {
            MiniUi(it.isPlaying, pipAspectRatio(it.videoSize.width, it.videoSize.height, it.videoSize.pixelWidthHeightRatio), it.errorMessage, it.currentVideo?.id)
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(MiniUi(false, MiniPlayerSpec.DefaultAspect, null, null))
    val corner by holder.mini.corner.collectAsStateWithLifecycle()
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val backgroundPlayback = playerSettings.backgroundPlayback

    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val windowClass = rememberWindowClass()
    val density = LocalDensity.current

    // The PlayerView must let go of the player before the controller releases it
    val viewRef = remember { arrayOfNulls<PlayerView>(1) }
    DisposableEffect(Unit) { onDispose { viewRef[0]?.player = null } }

    val close = {
        viewRef[0]?.player = null
        holder.release()
    }
    val closeState = rememberUpdatedState(close)
    val expand = {
        ui.videoId?.let {
            holder.mini.leave()
            onExpand(it)
        }
        Unit
    }

    // Nothing left to play (and nothing to advance to): remove the window. Auto-advance continues here by itself.
    LaunchedEffect(controller) {
        controller.events.collect { event ->
            when (event) {
                is PlaybackEvent.Ended -> closeState.value()
                // The preferred-language auto pick was made while no player screen was there to save it
                is PlaybackEvent.SubtitleIdsMigrated -> viewModel.saveVideoSubtitleConfig(
                    event.videoId,
                    viewModel.getVideoSubtitleConfig(event.videoId).copy(selectedTrackIds = event.selectedTrackIds)
                )
                PlaybackEvent.SleepExpired -> Unit
            }
        }
    }

    // Same rules as the player: without background playback the video pauses when the app leaves the screen
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller, backgroundPlayback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !backgroundPlayback) controller.player.value?.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The background service follows the setting while the mini player is up, as it does on the player screen
    LaunchedEffect(backgroundPlayback, player != null) {
        if (player == null) return@LaunchedEffect
        if (!backgroundPlayback) controller.stopBackgroundService()
        else if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) controller.startBackgroundService()
    }

    var controlsVisible by remember { mutableStateOf(false) }
    var interactions by remember { mutableIntStateOf(0) }
    LaunchedEffect(controlsVisible, ui.isPlaying, interactions) {
        if (controlsVisible && ui.isPlaying) {
            delay(CONTROLS_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat()
        val containerH = constraints.maxHeight.toFloat()
        val padPx = with(density) { MiniFramePadding.toPx() }
        val marginPx = with(density) { MiniPlayerSpec.MarginDp.dp.toPx() }

        // Clear the system bars, the collapsing header on top, and the nav pill (bottom) or rail (start)
        val systemInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val headerPx = with(density) { (if (windowClass.isShort) 48.dp else 54.dp).toPx() }
        val insets = MiniInsets(
            left = max(systemInsets.getLeft(density, LayoutDirection.Ltr).toFloat(), with(density) { chromeStart.toPx() }),
            top = systemInsets.getTop(density) + headerPx,
            right = systemInsets.getRight(density, LayoutDirection.Ltr).toFloat(),
            bottom = max(systemInsets.getBottom(density).toFloat(), with(density) { chromeBottom.toPx() })
        )

        val video = miniPlayerSize(
            aspect = ui.aspect,
            baseWidth = miniBaseWidth(maxWidth.value) * density.density,
            maxWidth = containerW - insets.left - insets.right - 2 * marginPx - 2 * padPx,
            maxHeight = containerH - insets.top - insets.bottom - 2 * marginPx - 2 * padPx
        )
        val outer = MiniSize(video.width + 2 * padPx, video.height + 2 * padPx)
        val bounds = miniBounds(containerW, containerH, outer, insets, marginPx)
        val boundsState = rememberUpdatedState(bounds)
        val cornerState = rememberUpdatedState(corner)

        val target = miniCornerPos(corner, bounds).let { Offset(it.x, it.y) }
        // Starts at the corner it was left in (no slide-in after a rotation or when the window is shown again)
        val position = remember { Animatable(target, Offset.VectorConverter) }
        var dragging by remember { mutableStateOf(false) }
        var settles by remember { mutableIntStateOf(0) }
        val releaseVelocity = remember { arrayOf(Offset.Zero) }
        // Spring to the corner: after a release (with the fling velocity), and whenever the corner or the bounds change
        LaunchedEffect(target, settles, dragging) {
            if (dragging) return@LaunchedEffect
            val v = releaseVelocity[0]
            releaseVelocity[0] = Offset.Zero
            position.animateTo(target, Motion.spatial(), initialVelocity = v)
        }
        val lift by animateFloatAsState(if (dragging) 1.04f else 1f, Motion.toggle(), label = "miniLift")

        val frameShape = RoundedCornerShape(MiniVideoRadius + MiniFramePadding)
        Box(
            modifier = Modifier
                .offset { IntOffset(position.value.x.roundToInt(), position.value.y.roundToInt()) }
                .graphicsLayer { scaleX = lift; scaleY = lift }
                .size(with(density) { outer.width.toDp() }, with(density) { outer.height.toDp() })
                .glassCard(shape = frameShape)
                .semantics { contentDescription = "Mini player" }
                // The mini player takes its own touches: taps and drags never reach the screen underneath
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        haptics.tap()
                        controlsVisible = !controlsVisible
                        interactions++
                    })
                }
                .pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    var dragPos = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            dragging = true
                            dragPos = position.value
                            tracker.resetTracking()
                            haptics.tick()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            tracker.addPointerInputChange(change)
                            val next = clampMiniPos(MiniPos(dragPos.x + amount.x, dragPos.y + amount.y), boundsState.value)
                            dragPos = Offset(next.x, next.y)
                            scope.launch { position.snapTo(dragPos) }
                        },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            val snapped = snapMiniCorner(MiniPos(dragPos.x, dragPos.y), v.x, v.y, boundsState.value)
                            if (snapped != cornerState.value) haptics.tap() else haptics.tick()
                            releaseVelocity[0] = Offset(v.x, v.y)
                            holder.mini.setCorner(snapped)
                            dragging = false
                            settles++
                        },
                        onDragCancel = {
                            dragging = false
                            settles++
                        }
                    )
                }
                .padding(MiniFramePadding)
                .clip(RoundedCornerShape(MiniVideoRadius))
                .background(Color.Black)
        ) {
            player?.let { exo ->
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.custom_player_view, FrameLayout(ctx), false) as PlayerView).also { view ->
                            viewRef[0] = view
                            // Subtitles do not fit a 200 dp window
                            view.subtitleView?.visibility = View.GONE
                            view.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        }
                    },
                    update = { view ->
                        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        if (view.player !== exo) {
                            view.player = exo
                            // A paused video shows nothing on a fresh surface until a frame is rendered: re-render the current one
                            if (!exo.playWhenReady && exo.playbackState == Player.STATE_READY) exo.seekTo(exo.currentPosition)
                        }
                    },
                    modifier = Modifier.fillMaxSize().graphicsLayer()
                )
            }

            MiniControls(
                visible = controlsVisible || ui.error != null,
                isPlaying = ui.isPlaying,
                error = ui.error,
                onTogglePlay = {
                    interactions++
                    controller.player.value?.let { if (ui.isPlaying) it.pause() else it.play() }
                },
                onClose = { close() },
                onExpand = { expand() },
                modifier = Modifier.fillMaxSize()
            )

            MiniProgressLine(controller, Modifier.align(Alignment.BottomStart))
        }
    }
}

/** Play/pause in the middle, close top-left, expand top-right, over a light scrim. */
@Composable
private fun MiniControls(
    visible: Boolean,
    isPlaying: Boolean,
    error: String?,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = rememberMotion()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fastEnter()),
        exit = fadeOut(motion.fastExit()),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).size(40.dp)) {
                Icon(P1Icons.Close, "Close mini player", tint = MiniChromeIconColor, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onExpand, modifier = Modifier.align(Alignment.TopEnd).size(40.dp)) {
                Icon(P1Icons.ExpandPlayer, "Open full player", tint = MiniChromeIconColor, modifier = Modifier.size(20.dp))
            }
            if (error != null) {
                Text(
                    text = error,
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp)
                )
            } else {
                IconButton(onClick = onTogglePlay, modifier = Modifier.align(Alignment.Center).size(44.dp)) {
                    PlayPauseGlyph(playing = isPlaying, size = 28.dp, base = MiniChromeIconColor)
                }
            }
        }
    }
}

/** A 3 dp progress line along the bottom edge; the only part that recomposes with the position. */
@Composable
private fun MiniProgressLine(controller: PlayerController, modifier: Modifier = Modifier) {
    val state by controller.state.collectAsStateWithLifecycle()
    val fraction = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val track = Color.White.copy(alpha = 0.25f)
    val fill = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxWidth().height(3.dp)) {
        drawRect(track)
        drawRect(fill, size = Size(size.width * fraction, size.height))
    }
}
