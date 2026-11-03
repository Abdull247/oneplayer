package com.player1.app.ui.screens.player

import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Button
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.player1.app.MainActivity
import com.player1.app.playback.buildPipParams
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.player1.app.MainApplication
import com.player1.app.model.HdrLook
import com.player1.app.model.resumeModeAfterAnswer
import com.player1.app.playback.hdrLiftMatrix
import com.player1.app.playback.StartTrace
import com.player1.app.playback.NetworkIds
import com.player1.app.playback.EXTERNAL_AUDIO_MIME_TYPES
import com.player1.app.playback.readableAudioName
import com.player1.app.playback.PlaybackEvent
import com.player1.app.playback.shouldDeferEndNavigation
import com.player1.app.playback.shouldRunDeferredEndNavigation
import com.player1.app.ui.components.SecureWindowEffect
import com.player1.app.ui.components.rememberIsInPip
import com.player1.app.vault.VaultIds
import androidx.media3.exoplayer.ExoPlayer
import com.player1.app.ui.components.LocalHazeState
import com.player1.app.ui.components.hazeSource
import com.player1.app.ui.components.GlassTier
import com.player1.app.ui.components.frostedGlass
import androidx.compose.material3.MaterialTheme
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.viewmodel.hasFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Player screen: a client of the app-scoped PlayerController. It owns the UI state; the layers
 * (gestures, controls, subtitle panel, dialogs, seek preview) live in sibling files and only get
 * values and lambdas.
 */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun PlayerScreen(
    videoId: String,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hazeState = LocalHazeState.current
    LaunchedEffect(Unit) { StartTrace.mark { "PlayerScreen first composition" } }
    val app = context.applicationContext as MainApplication
    val activity = context as? Activity
    val isInPip by rememberIsInPip(activity)

    val holder = app.playbackHolder
    val controller = remember { holder.acquire() }
    // The full player takes over from the mini player (expand, or any video opened from the library)
    LaunchedEffect(Unit) { holder.mini.leave() }
    // The 500 ms position tick is a separate state read only by the seek bar and time labels, so it does not recompose this screen
    val playbackState by controller.stateWithoutPosition.collectAsStateWithLifecycle()
    val positionState = controller.positionMs.collectAsStateWithLifecycle()
    val player by controller.player.collectAsStateWithLifecycle()
    // Queued videos keep the Next button enabled on the last video of the list
    val queuedVideos by controller.queued.collectAsStateWithLifecycle()

    val allVideos by viewModel.allVideos.collectAsStateWithLifecycle()
    val vaultVideos by viewModel.vaultVideos.collectAsStateWithLifecycle()
    val vaultSession by viewModel.vaultAuthenticated.collectAsStateWithLifecycle()

    // The video the screen was asked to show; follows the controller after next/previous/auto-advance.
    // Saveable so a recreated activity re-attaches to the video that was playing, not the route's.
    var followId by rememberSaveable { mutableStateOf(videoId) }
    // A vault video is never resolved without an unlocked vault session
    val vaultBlocked = VaultIds.isVaultId(followId) && !vaultSession
    val transientVideo by viewModel.transientVideo.collectAsStateWithLifecycle()
    val requestedVideo = remember(allVideos, vaultVideos, followId, vaultBlocked, transientVideo) {
        if (vaultBlocked) null
        else allVideos.firstOrNull { it.id == followId } ?: vaultVideos.firstOrNull { it.id == followId }
            ?: transientVideo?.takeIf { it.id == followId }
    }
    val video = if (vaultBlocked) null else playbackState.currentVideo ?: requestedVideo
    val currentVideoId = video?.id ?: followId
    // Private (vault) videos: FLAG_SECURE, no PiP, no background playback, generic notification
    val isPrivate = VaultIds.isVaultId(currentVideoId)
    SecureWindowEffect(enabled = isPrivate)

    val libraryTab by viewModel.libraryTab.collectAsStateWithLifecycle()
    val filteredVideos by viewModel.filteredVideos.collectAsStateWithLifecycle()

    val videosToNavigate = remember(filteredVideos, vaultVideos, libraryTab, video?.id, video?.isLocked) {
        if (video == null || video.isNetwork) {
            emptyList()
        } else if (video.isLocked) {
            vaultVideos
        } else if (libraryTab.hasFolders) {
            val parent = java.io.File(video.path).parent ?: ""
            filteredVideos.filter { (java.io.File(it.path).parent ?: "") == parent }
        } else {
            filteredVideos
        }
    }

    val currentIndex = remember(videosToNavigate, currentVideoId) {
        videosToNavigate.indexOfFirst { it.id == currentVideoId }
    }

    val latestOnBack by rememberUpdatedState(onBack)

    // No unlocked vault session (it ended, or the app was restored straight onto this route): stop and leave
    LaunchedEffect(vaultBlocked) {
        if (vaultBlocked) {
            controller.player.value?.pause()
            latestOnBack()
        }
    }

    // A link item does not survive process death: restored onto its route with nothing to play, leave
    LaunchedEffect(followId) {
        if (NetworkIds.isNetworkId(followId) && viewModel.transientVideo.value == null &&
            controller.state.value.currentVideo == null
        ) latestOnBack()
    }

    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val subtitleSettings by viewModel.subtitleSettings.collectAsStateWithLifecycle()

    val isInitialized = playbackState.isReady
    var startSpinnerDue by remember(currentVideoId) { mutableStateOf(false) }
    LaunchedEffect(currentVideoId) {
        delay(300)
        startSpinnerDue = true
    }
    val currentPosition: () -> Long = { positionState.value }
    val totalDuration = playbackState.durationMs

    // Controls Overlays States
    var controlsVisible by remember { mutableStateOf(false) }
    // Persisted setting. Locked orients by the video's shape, unless the user locked at the current
    // orientation for this video (holdCurrentOrientation), which a newly opened video drops.
    val rotationLocked = playerSettings.rotationLocked
    var holdCurrentOrientation by rememberSaveable(currentVideoId) { mutableStateOf(false) }
    fun toggleRotationLock() {
        val lock = !rotationLocked
        holdCurrentOrientation = lock
        viewModel.updatePlayerSettings { it.copy(rotationLocked = lock) }
    }
    var activeDialogType by remember { mutableStateOf<PlayerDialog?>(null) }
    var pendingDialogType by remember { mutableStateOf<PlayerDialog?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var videoSubConfig by remember(currentVideoId) { mutableStateOf(viewModel.getVideoSubtitleConfig(currentVideoId)) }
    var resumeOfferPos by remember(currentVideoId) { mutableStateOf(0L) }

    // Flashing overlay icon states
    var flashVisible by remember { mutableStateOf(false) }
    var flashIsPlay by remember { mutableStateOf(true) }
    var flashJob by remember { mutableStateOf<Job?>(null) }

    // Background playback is a persisted setting; a vault video never plays in the background
    val backgroundPlaybackEnabled = playerSettings.backgroundPlayback && !isPrivate
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* the result is not needed: playback works without the notification being visible */ }

    val coroutineScope = rememberCoroutineScope()

    // Audio file for the current video: kept readable across restarts, then handed to the controller
    val audioFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val targetVideoId = currentVideoId
        coroutineScope.launch {
            val name = withContext(Dispatchers.IO) { readableAudioName(context, uri) }
            if (name == null) {
                Toast.makeText(context, "That audio file cannot be opened", Toast.LENGTH_SHORT).show()
            } else if (targetVideoId == currentVideoId) {
                controller.attachExternalAudio(uri, name)
                activeDialogType = null
            }
        }
    }

    // Gesture indicator pill and scrub state, shared by the gesture layer and the seek bar
    val indicator = remember { GestureIndicatorState() }
    val seekState = remember { SeekState() }

    // Volume: swipe and hardware keys share one control; the pill is the only feedback (no system panel)
    val volumeBoostEnabled = playerSettings.volumeBoost
    val volumeBoostEnabledState = rememberUpdatedState(volumeBoostEnabled)
    val volumeControl = remember(controller) {
        VolumeControl(
            audio = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager,
            boostEnabled = { volumeBoostEnabledState.value },
            boostPercent = { controller.volumeBoostPercent },
            setBoost = { controller.setVolumeBoost(it) },
            onOwnWrite = { controller.noteOwnVolumeWrite() }
        )
    }
    // Turning the setting off drops any boost at once
    LaunchedEffect(volumeBoostEnabled, player != null) {
        if (!volumeBoostEnabled) controller.setVolumeBoost(100)
    }
    var volumeHideJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(activity, volumeControl, isInPip) {
        val main = activity as? MainActivity
        if (main != null && !isInPip) {
            main.volumeKeyHandler = { up ->
                val level = volumeControl.step(up)
                volumeControl.show(indicator, level)
                volumeHideJob?.cancel()
                volumeHideJob = coroutineScope.launch {
                    delay(700)
                    indicator.visible = false
                }
                true
            }
        }
        onDispose { if (main?.volumeKeyHandler != null) main.volumeKeyHandler = null }
    }

    // Aspect mode lives for this player session (survives rotation, not stored)
    var aspectIndex by rememberSaveable { mutableStateOf(0) }
    val aspectMode = AspectMode.entries[aspectIndex.coerceIn(0, AspectMode.entries.size - 1)]

    // Short hint pill: "2x" while held, aspect mode and A-B repeat steps
    var hintText by remember { mutableStateOf<String?>(null) }
    var hintJob by remember { mutableStateOf<Job?>(null) }
    fun showHint(text: String, autoHideMs: Long = 1200L) {
        hintJob?.cancel()
        hintText = text
        if (autoHideMs > 0L) {
            hintJob = coroutineScope.launch {
                delay(autoHideMs)
                hintText = null
            }
        }
    }

    // The PlayerView must let go of the player before the controller can release it
    val playerViewRef = remember { arrayOfNulls<androidx.media3.ui.PlayerView>(1) }

    // "Original" HDR look: a hardware-layer brightness lift on the TextureView, only while an HDR video plays
    val hdrLift = playerSettings.hdrLook == HdrLook.ORIGINAL && playbackState.isHdr
    val hdrLiftPaint = remember {
        android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(hdrLiftMatrix())) }
    }
    val hdrLiftApplied = remember { booleanArrayOf(false) }
    val subtitlePlacer = remember { SubtitlePlacer() }
    // Pinch zoom of the picture: plain state written straight into the surface view (no recomposition per move)
    val zoom = remember { VideoZoomState() }
    // A new video, another aspect mode or the PiP window starts at fit
    LaunchedEffect(currentVideoId, aspectMode, isInPip) { zoom.reset() }

    // Make sure the controller has a player built for the current decoder/buffer settings. A change
    // rebuilds the player in place, keeping position and play state.
    LaunchedEffect(playerSettings.hardwareDecoding, playerSettings.bufferSizeSec, playerSettings.hdrLook) {
        controller.ensurePlayer(playerSettings, requestedVideo?.isNetwork)
    }

    // The playback service runs exactly while the toggle is on and the player screen is up. It may only
    // be started while the app is visible; once running it survives the app going to the background.
    LaunchedEffect(backgroundPlaybackEnabled, player != null) {
        if (player == null) return@LaunchedEffect
        if (!backgroundPlaybackEnabled) {
            controller.stopBackgroundService()
        } else if ((activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true) {
            controller.startBackgroundService()
        }
    }

    // Open the requested video once it is known (the library may still be loading). If the
    // controller already plays it (activity recreated), just attach to it.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(requestedVideo != null) {
        val v = requestedVideo ?: return@LaunchedEffect
        if (opened) return@LaunchedEffect
        opened = true
        if (controller.state.value.currentVideo?.id != v.id) {
            controller.open(v, viewModel.getVideoSubtitleConfig(v.id), playerSettings.resumeMode)
        }
    }

    // Follow the controller after next/previous/auto-advance
    LaunchedEffect(playbackState.currentVideo?.id) {
        playbackState.currentVideo?.id?.let { followId = it }
    }

    // A resume offer for the previous video does not carry over to the next one
    LaunchedEffect(currentVideoId) {
        if (activeDialogType == PlayerDialog.Resume) activeDialogType = null
        seekState.seekValue = 0L
        seekState.seekStartPosition = 0L
        // open() ended any scrub in the controller; do not leave the UI in one
        seekState.isSeeking = false
        indicator.visible = false
        indicator.gestureType = null
    }

    LaunchedEffect(videosToNavigate, video?.id) {
        if (video != null) controller.setQueue(videosToNavigate, video.id)
    }

    val currentVideoIdState = rememberUpdatedState(currentVideoId)
    val videoSubConfigState = rememberUpdatedState(videoSubConfig)

    // The resume question is controller state: show it whenever an offer is open
    val resumeOffer by controller.resumeOffer.collectAsStateWithLifecycle()
    LaunchedEffect(resumeOffer) {
        resumeOffer?.let { resumeOfferPos = it; activeDialogType = PlayerDialog.Resume }
    }

    // The end of the video arrived inside the PiP window: leave the player once the window is expanded or closed
    var endPending by remember { mutableStateOf(false) }
    val isInPipState = rememberUpdatedState(isInPip)
    LaunchedEffect(endPending, isInPip) {
        if (shouldRunDeferredEndNavigation(endPending, isInPip)) {
            endPending = false
            latestOnBack()
        }
    }

    // Events from the controller
    LaunchedEffect(controller) {
        controller.events.collect { event ->
            when (event) {
                is PlaybackEvent.Ended ->
                    if (shouldDeferEndNavigation(isInPipState.value || activity?.isInPictureInPictureMode == true)) endPending = true
                    else latestOnBack()
                PlaybackEvent.SleepExpired ->
                    Toast.makeText(context, "Sleep timer expired. Playback paused.", Toast.LENGTH_SHORT).show()
                is PlaybackEvent.SubtitleIdsMigrated -> if (event.videoId == currentVideoIdState.value) {
                    val migrated = videoSubConfigState.value.copy(selectedTrackIds = event.selectedTrackIds)
                    videoSubConfig = migrated
                    viewModel.saveVideoSubtitleConfig(event.videoId, migrated)
                }
            }
        }
    }

    fun flashIcon(isPlay: Boolean) {
        flashJob?.cancel()
        flashIsPlay = isPlay
        flashVisible = true
        flashJob = coroutineScope.launch {
            delay(600)
            flashVisible = false
        }
    }

    // Scrubbing goes through the player itself (Media3 scrubbing mode): the video surface follows the finger
    fun beginScrub(startMs: Long): Boolean {
        if (!controller.beginScrub()) return false
        if (activeDialogType == PlayerDialog.Resume) activeDialogType = null
        seekState.seekStartPosition = startMs
        seekState.seekValue = startMs
        seekState.isSeeking = true
        return true
    }

    fun scrubTo(targetMs: Long) {
        seekState.seekValue = controller.scrubTo(targetMs)
    }

    fun finishScrub(finalMs: Long) {
        if (!seekState.isSeeking) return
        controller.endScrub(finalMs)
        seekState.seekValue = controller.state.value.positionMs
        seekState.isSeeking = false
    }

    // Bumped on every interaction to restart the countdown (see the auto-hide effect below)
    var controlsTick by remember { mutableStateOf(0) }

    fun resetControlsTimer() {
        controlsTick++
    }

    fun toggleControls() {
        controlsVisible = !controlsVisible
        if (controlsVisible) resetControlsTimer()
    }

    // Toggle full screen / immersive UI
    fun toggleSystemUi(show: Boolean) {
        val window = activity?.window ?: return
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (show) {
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
            windowInsetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // Playback Speed Adjustment
    fun applySpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
        viewModel.updatePlayerSettings { it.copy(defaultSpeed = speed) }
    }

    // Setup Keep Screen On and Immersive UI
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        toggleSystemUi(false)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            toggleSystemUi(true)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

            // Reset brightness override back to default
            val layoutParams = activity?.window?.attributes
            layoutParams?.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            activity?.window?.attributes = layoutParams
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, backgroundPlaybackEnabled) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            // ON_PAUSE fires before the PiP callback, so the activity's own flag is the fallback there.
            // ON_STOP while in PiP means the user closed the PiP window: nothing is left to watch.
            // Going to the mini player pops this destination (its lifecycle pauses and stops), but the video carries on there.
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                controller.setScreenInForeground(true)
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                val inPip = isInPip || activity?.isInPictureInPictureMode == true
                if (!backgroundPlaybackEnabled && !inPip && !holder.mini.active.value) player?.pause()
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                controller.setScreenInForeground(false)
                if (!backgroundPlaybackEnabled && !holder.mini.active.value) player?.pause()
            }
        }
        controller.setScreenInForeground(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.setScreenInForeground(false)
        }
    }

    // Subtitles are hidden in Picture-in-Picture and come back in full screen
    LaunchedEffect(isInPip, player) { controller.setSubtitlesSuppressed(isInPip) }

    // Picture-in-Picture params follow the video size, the video's on-screen bounds and play state
    var pipSourceRect by remember { mutableStateOf<android.graphics.Rect?>(null) }
    val isPlayingNow = playbackState.isPlaying
    // Auto-hide countdown: restarts whenever playback resumes, the menu, a panel or a dialog closes, a scrub ends
    // or the user interacts; it is held while any of those is active
    LaunchedEffect(controlsVisible, isPlayingNow, menuExpanded, activeDialogType, pendingDialogType, seekState.isSeeking, controlsTick) {
        if (shouldAutoHideControls(
                controlsVisible = controlsVisible,
                isPlaying = isPlayingNow,
                menuOpen = menuExpanded,
                dialogOpen = activeDialogType != null || pendingDialogType != null,
                isScrubbing = seekState.isSeeking
            )
        ) {
            delay(2000)
            controlsVisible = false
        }
    }
    val videoSize = playbackState.videoSize
    LaunchedEffect(activity, videoSize, pipSourceRect, isPlayingNow, isPrivate) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            try {
                activity?.setPictureInPictureParams(buildPipParams(videoSize, pipSourceRect, autoEnter = isPlayingNow && !isPrivate))
            } catch (_: IllegalArgumentException) {
            } catch (_: IllegalStateException) {
            }
        }
    }
    val enterPip by rememberUpdatedState {
        if (!isPrivate && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            try {
                activity?.enterPictureInPictureMode(buildPipParams(videoSize, pipSourceRect, autoEnter = isPlayingNow))
            } catch (_: IllegalArgumentException) {
            } catch (_: IllegalStateException) {
            }
        }
    }
    // API 26-30 have no auto-enter: MainActivity.onUserLeaveHint asks for PiP, but only while playing
    DisposableEffect(activity, isPlayingNow, isPrivate) {
        val main = activity as? MainActivity
        val legacy = android.os.Build.VERSION.SDK_INT in android.os.Build.VERSION_CODES.O until android.os.Build.VERSION_CODES.S
        if (main != null && legacy && isPlayingNow && !isPrivate) main.pipRequest = { enterPip() }
        onDispose { main?.pipRequest = null }
    }
    // Leaving the player must not leave auto-enter armed for the library screens
    DisposableEffect(activity) {
        onDispose {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                try {
                    activity?.setPictureInPictureParams(
                        android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
                    )
                } catch (_: IllegalStateException) {
                }
            }
        }
    }

    // Handle Orientation Auto Rotate
    // Shape: the decoded size once known (no flicker: the effect only re-runs when the shape changes), else the library metadata
    val videoLandscape: Boolean? = videoShapeLandscape(
        videoSize.width, videoSize.height, 0, videoSize.pixelWidthHeightRatio // Media3 reports the size already rotated
    ) ?: if (video?.width != null && video.height != null) video.isLandscape else null
    LaunchedEffect(video?.id, rotationLocked, holdCurrentOrientation, videoLandscape) {
        if (video != null && activity != null) {
            resolvePlayerOrientation(rotationLocked, videoLandscape, holdCurrentOrientation)?.let {
                activity.requestedOrientation = it
            }
        }
    }

    // Leave the player: the controller saves the position and the player is released. A configuration
    // change keeps both, because the recreated screen re-attaches to the same controller.
    DisposableEffect(Unit) {
        onDispose {
            // Leaving mid-scrub (rotation, back): land where the finger was so the controller is not stuck scrubbing
            if (seekState.isSeeking) finishScrub(seekState.seekValue)
            playerViewRef[0]?.player = null
            if (activity?.isChangingConfigurations != true) {
                controller.stopForScreenExit()
                // The whole activity going away (swiped from recents) must not cut background audio
                // that is playing: leave it to the service. Leaving the screen (back) always stops,
                // except into the mini player, which carries on with the same controller.
                val activityGone = (activity as? LifecycleOwner)?.lifecycle?.currentState == Lifecycle.State.DESTROYED
                if (activityGone) holder.releaseIfIdle()
                else if (!holder.mini.active.value) holder.release()
            }
        }
    }

    // Glass here sits over the video (extra Surface tint on API < 31)
    androidx.compose.runtime.CompositionLocalProvider(com.player1.app.ui.components.LocalGlassOverVideo provides true) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
        ) {
        // Layer 1: ExoPlayer Video Surface
        player?.let { exo ->
            AndroidView(
                factory = { ctx ->
                    val view = android.view.LayoutInflater.from(ctx).inflate(com.player1.app.R.layout.custom_player_view, null) as androidx.media3.ui.PlayerView
                    playerViewRef[0] = view
                    StartTrace.mark { "PlayerView inflated" }
                    hdrLiftApplied[0] = false
                    // The picture may be zoomed and the subtitles may sit below it: neither may be clipped to the content frame
                    // (a child's clip to its bounds also clips what its own children draw outside it, so the PlayerView too)
                    view.clipChildren = false
                    (view.subtitleView?.parent as? ViewGroup)?.let { frame ->
                        frame.clipChildren = false
                        frame.clipToPadding = false
                        // Size or position changes (rotation, PiP, split screen, aspect mode) re-place the subtitles
                        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> subtitlePlacer.apply(view, zoom) }
                    }
                    zoom.attach(view)
                    zoom.onChanged = { subtitlePlacer.apply(view, zoom) }
                    view.apply {
                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.player = exo
                    view.resizeMode = aspectMode.resizeMode
                    if (hdrLiftApplied[0] != hdrLift) {
                        hdrLiftApplied[0] = hdrLift
                        (view.videoSurfaceView as? android.view.TextureView)?.setLayerPaint(if (hdrLift) hdrLiftPaint else null)
                    }
                    view.subtitleView?.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, subtitleSettings.fontSizeSp)
                    val subtitleView = view.subtitleView
                    if (subtitleView != null) {
                        // Embedded styling (italic/bold/underline, CEA) is kept; the user's style sets the base look
                        subtitleView.setStyle(subtitleSettings.toCaptionStyle())
                        // The view fills the video; SubtitlePlacer moves the cue's bottom anchor with the Position (live, no re-prepare)
                        val lp = subtitleView.layoutParams as? FrameLayout.LayoutParams
                        if (lp != null && (lp.gravity != android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL ||
                                lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0)) {
                            lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                            lp.setMargins(0, 0, 0, 0)
                            subtitleView.layoutParams = lp
                        }
                        subtitlePlacer.position = subtitleSettings.positionFraction
                        subtitlePlacer.apply(view, zoom)
                    }
                },
                onRelease = { view -> zoom.detach(view) },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .onGloballyPositioned { pipSourceRect = it.boundsInWindow().roundToIntRect().let { r -> android.graphics.Rect(r.left, r.top, r.right, r.bottom) } }
            )
        } ?: Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color.White)
        }

        // Until the first frame is on screen the surface is black: show progress (after a short grace, so fast starts do not flash it)
        if (player != null && !isInitialized && playbackState.errorMessage == null && startSpinnerDue && !isInPip) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        // Layer 2: Gesture Control Layer
        if (isInitialized && playerSettings.gesturesEnabled && !isInPip) {
            PlayerGestureLayer(
                player = player,
                activity = activity,
                seekState = seekState,
                indicator = indicator,
                volume = volumeControl,
                coroutineScope = coroutineScope,
                seekBackSec = playerSettings.seekBackSec,
                seekForwardSec = playerSettings.seekForwardSec,
                swipeSeekSensitivity = playerSettings.swipeSeekSensitivity,
                totalDuration = totalDuration,
                currentPosition = currentPosition,
                onToggleControls = { toggleControls() },
                onFlashIcon = { flashIcon(it) },
                onQuickSeek = { target ->
                    controller.overridePosition(target)
                    video?.let { v -> viewModel.setLastResumableVideo(v.id, target, totalDuration) }
                },
                onBeginScrub = { beginScrub(it) },
                onScrubTo = { scrubTo(it) },
                onEndScrub = { finishScrub(it) },
                onHoldSpeedStart = {
                    val started = controller.beginHoldSpeed()
                    if (started) showHint("2x", autoHideMs = 0L)
                    started
                },
                onHoldSpeedEnd = {
                    controller.endHoldSpeed()
                    if (hintText == "2x") {
                        hintJob?.cancel()
                        hintText = null
                    }
                },
                zoom = zoom
            )
        }

        // Layer 2b: tap-only layer so the controls stay reachable when gestures are turned off
        if (isInitialized && !playerSettings.gesturesEnabled && !isInPip) {
            PlayerTapOnlyLayer(onToggleControls = { toggleControls() })
        }

        // Layer 3: Controls Overlay
        PlayerControlsOverlay(
            visible = (controlsVisible || seekState.isSeeking) && !isInPip && playbackState.errorMessage == null,
            title = video?.title ?: "",
            player = player,
            seekState = seekState,
            indicator = indicator,
            currentPosition = currentPosition,
            totalDuration = totalDuration,
            defaultSpeed = playerSettings.defaultSpeed,
            visibleNavButtons = playerSettings.visibleNavButtons,
            currentIndex = currentIndex,
            navCount = videosToNavigate.size + queuedVideos.size,
            rotationLocked = rotationLocked,
            backgroundPlaybackEnabled = backgroundPlaybackEnabled,
            isPrivate = isPrivate,
            sleepTimeRemainingMs = playbackState.sleepRemainingMs,
            menuExpanded = menuExpanded,
            onBack = { onBack() },
            onEnterPip = { enterPip() },
            onEnterMiniPlayer = {
                menuExpanded = false
                // Leaving the screen with the mini player up keeps the controller playing (see the dispose below)
                if (player != null) {
                    holder.mini.enter()
                    latestOnBack()
                }
            },
            onOpenMenu = { menuExpanded = true; resetControlsTimer() },
            onDismissMenu = { menuExpanded = false; resetControlsTimer() },
            onMenuDismissFinished = {
                pendingDialogType?.let {
                    activeDialogType = it
                    pendingDialogType = null
                }
            },
            onSelectDialog = { type ->
                pendingDialogType = type
                menuExpanded = false
            },
            onMenuToggleRotationLock = {
                toggleRotationLock()
                menuExpanded = false
            },
            onMenuToggleBackgroundPlayback = {
                val enable = !backgroundPlaybackEnabled
                viewModel.updatePlayerSettings { it.copy(backgroundPlayback = enable) }
                menuExpanded = false
                if (enable && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.POST_NOTIFICATIONS
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                Toast.makeText(context, if (enable) "Background playback enabled" else "Background playback disabled", Toast.LENGTH_SHORT).show()
            },
            onToggleRotationLock = {
                resetControlsTimer()
                toggleRotationLock()
            },
            seekBackSec = playerSettings.seekBackSec,
            seekForwardSec = playerSettings.seekForwardSec,
            onSeekBy = { deltaSec ->
                resetControlsTimer()
                val base = player?.currentPosition ?: currentPosition()
                val target = com.player1.app.playback.relativeSeekTarget(
                    base, deltaSec * 1000L, totalDuration, player?.isCurrentMediaItemSeekable == true
                )
                if (target != null) {
                    player?.seekTo(target)
                    controller.overridePosition(target)
                    video?.let { v -> viewModel.setLastResumableVideo(v.id, target, totalDuration) }
                }
            },
            canSeek = playbackState.canSeek,
            onPreviousVideo = {
                resetControlsTimer()
                if (!controller.previous()) {
                    Toast.makeText(context, "First video", Toast.LENGTH_SHORT).show()
                }
            },
            onNextVideo = {
                resetControlsTimer()
                if (!controller.next()) {
                    Toast.makeText(context, "Last video", Toast.LENGTH_SHORT).show()
                }
            },
            onInteraction = { resetControlsTimer() },
            onBeginScrub = { beginScrub(it) },
            onScrubTo = { scrubTo(it) },
            onEndScrub = { finishScrub(it) },
            aspectLabel = aspectMode.label,
            onCycleAspect = {
                val next = aspectMode.next()
                aspectIndex = next.ordinal
                menuExpanded = false
                showHint(next.label)
            },
            abAMs = playbackState.abAMs,
            abBMs = playbackState.abBMs,
            onSeekBarLongPress = {
                resetControlsTimer()
                val ab = controller.toggleAbRepeat()
                showHint(
                    when {
                        ab.isActive -> "A-B ${formatTimeMs(ab.aMs)} - ${formatTimeMs(ab.bMs)}"
                        ab.hasA -> "A ${formatTimeMs(ab.aMs)}"
                        else -> "A-B off"
                    }
                )
            },
            isPlaying = isPlayingNow,
            onTogglePlayPause = {
                resetControlsTimer()
                player?.let { if (it.isPlaying) it.pause() else it.play() }
            }
        )
        }

        // Layer 3b: the one-time gesture tutorial. It sits above the gesture layer and the controls and takes the
        // dismissing tap itself, so nothing underneath reacts; playback keeps running. The flag is saved on dismissal.
        var gestureHintShown by remember { mutableStateOf(viewModel.isGestureHintShown()) }
        GestureHintOverlay(
            visible = shouldShowGestureHint(
                alreadyShown = gestureHintShown,
                gesturesEnabled = playerSettings.gesturesEnabled,
                initialized = isInitialized,
                inPip = isInPip,
                dialogOpen = activeDialogType != null
            ),
            seekBackSec = playerSettings.seekBackSec,
            seekForwardSec = playerSettings.seekForwardSec,
            onDismiss = {
                gestureHintShown = true
                viewModel.markGestureHintShown()
            }
        )

        // Layer 4: Subtitle popup (a dialog window; hidden in PiP like the other dialogs)
        if (activeDialogType == PlayerDialog.Subtitle && !isInPip) {
            SubtitlePanel(
                player = player,
                isInitialized = isInitialized,
                config = videoSubConfig,
                subtitleSettings = subtitleSettings,
                onDismiss = {
                    activeDialogType = null
                },
                onPositionChange = { pos -> viewModel.updateSubtitleSettings { it.copy(positionFraction = pos) } },
                onPickLocalFile = { uri ->
                    val targetVideoId = currentVideoId
                    coroutineScope.launch {
                        val copiedFile = withContext(Dispatchers.IO) {
                            copyUriToLocalSubtitles(context, uri, targetVideoId)
                        }
                        if (copiedFile != null && targetVideoId == currentVideoId) {
                            val updatedConfig = withSideLoaded(videoSubConfig, copiedFile.absolutePath)
                            videoSubConfig = updatedConfig
                            viewModel.saveVideoSubtitleConfig(currentVideoId, updatedConfig)
                            controller.reloadSubtitles(updatedConfig)
                        }
                    }
                },
                onToggleTrack = { trackId, wasChecked ->
                    val updatedConfig = videoSubConfig.copy(
                        selectedTrackIds = toggleTrackId(videoSubConfig.selectedTrackIds, trackId, wasChecked)
                    )
                    videoSubConfig = updatedConfig
                    viewModel.saveVideoSubtitleConfig(currentVideoId, updatedConfig)
                    controller.applySubtitleSelection(updatedConfig)
                },
                onSyncShift = { deltaMs ->
                    val updated = videoSubConfig.copy(syncOffsetMs = videoSubConfig.syncOffsetMs + deltaMs)
                    videoSubConfig = updated
                    viewModel.saveVideoSubtitleConfig(currentVideoId, updated)
                    controller.scheduleSubtitleSync(updated)
                }
            )
        }

        // Layer 5: Drag / Gesture Indicator (Volume/Brightness/Seek Pill Overlay)
        if (indicator.visible && indicator.gestureType != GestureKind.Seek) {
            GestureIndicator(
                indicator = indicator,
            )
        }
        SeekPill(indicator = indicator, modifier = Modifier.align(Alignment.Center))

        HintPill(text = if (isInPip) null else hintText, modifier = Modifier.align(Alignment.TopCenter))
        ZoomPill(zoom = zoom, modifier = Modifier.align(Alignment.TopCenter))

        PlaybackFlashIcon(
            visible = flashVisible,
            isPlay = flashIsPlay,
            modifier = Modifier.align(Alignment.Center)
        )

        playbackState.errorMessage?.let { message ->
            if (!isInPip) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .frostedGlass(hazeState, GlassTier.Surface, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(message, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                    Button(onClick = { controller.retry() }) { Text("Retry") }
                    TextButton(onClick = { latestOnBack() }) { Text("Back") }
                }
            }
        }
    }

    // ── BOTTOM SHEET CONTROL DIALOGS ──
    if (activeDialogType != null && !isInPip) {
        when (activeDialogType) {
        PlayerDialog.Resume -> ResumeDialog(
            resolveResumePosition = {
                resumeOfferPos.takeIf { it > 0L } ?: app.settingsRepository.getLastPosition(currentVideoId)
            },
            onResume = { controller.answerResume(true) },
            onStartOver = { controller.answerResume(false) },
            onRememberChoice = { resume ->
                viewModel.updatePlayerSettings { it.copy(resumeMode = resumeModeAfterAnswer(true, resume, it.resumeMode)) }
            },
            onDismiss = {
                controller.dismissResumeOffer()
                activeDialogType = null
            }
        )

        PlayerDialog.Speed -> SpeedDialog(
            speed = playerSettings.defaultSpeed,
            onSpeedChange = { applySpeed(it) },
            onDismiss = { activeDialogType = null }
        )

        PlayerDialog.SleepTimer -> SleepTimerDialog(
            remainingMs = playbackState.sleepRemainingMs,
            onAddTime = { controller.startSleepTimer(it) },
            onCancelTimer = { controller.cancelSleepTimer() },
            onDismiss = { activeDialogType = null }
        )

        PlayerDialog.Decoder -> DecoderDialog(
            hardwareDecoding = playerSettings.hardwareDecoding,
            onHardwareDecodingChange = { value ->
                viewModel.updatePlayerSettings { it.copy(hardwareDecoding = value) }
                Toast.makeText(context, "Decoder changed", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { activeDialogType = null }
        )

        PlayerDialog.Audio -> AudioTrackDialog(
            player = player,
            externalAudio = playbackState.externalAudio,
            canAddFile = !isPrivate,
            onTrackChosen = { controller.rememberAudioTrack(it) },
            onExternalChosen = { controller.selectExternalAudio() },
            onAddFile = { audioFilePicker.launch(EXTERNAL_AUDIO_MIME_TYPES) },
            onRemoveFile = { controller.removeExternalAudio() },
            onDismiss = { activeDialogType = null }
        )
        else -> Unit
    }

    }
}
}
