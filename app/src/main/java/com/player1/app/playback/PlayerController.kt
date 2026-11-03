package com.player1.app.playback

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.media.audiofx.LoudnessEnhancer
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.common.Format
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import androidx.media3.exoplayer.ScrubbingModeParameters
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.session.MediaSession
import com.player1.app.BuildConfig
import com.player1.app.model.HdrLook
import com.player1.app.model.PlayerSettings
import com.player1.app.model.ResumeDecision
import com.player1.app.model.ResumeMode
import com.player1.app.model.decideResume
import com.player1.app.model.VideoItem
import com.player1.app.model.VideoSubtitleConfig
import com.player1.app.repository.SettingsRepository
import com.player1.app.ui.screens.player.shiftSubtitleTimestamps
import com.player1.app.vault.VaultIds
import com.player1.app.vault.VaultSessionRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What a built player depends on; a different key means a new player. */
private data class PlayerKey(val hardware: Boolean, val bufferSec: Int, val hdr: HdrLook, val local: Boolean)

private const val LOCAL_BACK_BUFFER_MS = 10_000
private const val NETWORK_BACK_BUFFER_MS = 30_000

/**
 * Owns the one ExoPlayer and everything that must keep working regardless of which screen is
 * composed: position polling and saving, resume logic, auto-advance and the sleep timer.
 * All methods must be called on the main thread.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerController(
    private val app: Application,
    private val store: PlaybackPositionStore,
    private val settingsRepo: SettingsRepository,
    private val playQueue: PlayNextQueue = PlayNextQueue()
) {
    private companion object {
        const val TAG = "PlayerController"
        const val PRIVATE_MEDIA_ID = "private"
        const val REFINE_DELAY_MS = 300L
        const val HOLD_SPEED = 2f
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /**
     * [state] without the 500 ms position tick (positionMs is always 0): a screen that does not draw the position
     * is not woken by it. The position alone is [positionMs].
     */
    val stateWithoutPosition: StateFlow<PlaybackState> =
        _state.map { it.copy(positionMs = 0L) }.stateIn(scope, SharingStarted.Eagerly, _state.value.copy(positionMs = 0L))
    val positionMs: StateFlow<Long> =
        _state.map { it.positionMs }.stateIn(scope, SharingStarted.Eagerly, _state.value.positionMs)

    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private var settings = PlayerSettings()
    private var builtKey: PlayerKey? = null
    // Local files get tighter buffer rules than network streams (fixed per player, see buildPlayer); set when a video opens
    private var localSource = true
    // Decoder path forced by an automatic fallback for the current video only (null = follow the setting)
    private var decoderOverride: Boolean? = null
    private var fallbackTriedVideoId: String? = null
    private var queue: List<VideoItem> = emptyList()
    private var queueCurrentId: String? = null
    private var subtitleConfig = VideoSubtitleConfig()

    // True from open() until the new media item is on the player: the player still holds the old
    // video then, so nothing may be saved or published for the new one.
    private var opening = false
    private var scrubbing = false
    // Scrub session (beginScrub .. endScrub)
    private var scrubWasPlaying = false
    private var scrubStartMs = 0L
    private var scrubLastMs = -1L
    private var scrubSeekCount = 0
    // True when the last scrub seek was re-issued EXACT because the finger rested
    private var scrubRefined = false
    private var refineJob: Job? = null
    private var scrubRestoreSeekParams: SeekParameters = SeekParameters.EXACT
    private val scrubProbe: ScrubProbe? = if (BuildConfig.DEBUG) ScrubProbe() else null
    // While a resume offer is unanswered the stored position is what the offer shows: saves are suppressed
    private var offeredPositionMs = 0L
    // The offered position while the question is open, else null. A state (not an event) so a screen that starts
    // collecting late still shows the dialog; playback stays paused until it is answered.
    private val _resumeOffer = MutableStateFlow<Long?>(null)
    val resumeOffer: StateFlow<Long?> = _resumeOffer.asStateFlow()
    private var offerPending: Boolean
        get() = _resumeOffer.value != null
        set(value) { _resumeOffer.value = if (value) offeredPositionMs else null }
    private var lastSaveMs = 0L
    private var released = false
    private var lastErrorCode = PlaybackException.ERROR_CODE_UNSPECIFIED
    // The current video has been READY since it opened (a corrupt-tail error only counts as the end after that)
    private var readySinceOpen = false
    // The end of the current video was already handled (its position is cleared and must not be saved again)
    private var endHandled = false
    // How far into the media the loader had got when a media load last failed (playback position + data buffered ahead)
    private var loadFailureFrontierMs = 0L
    // Whether a player screen is STARTED. Background auto-advance has no screen to ask the resume question.
    private var screenInForeground = false

    // One session for the controller's whole life; it follows the player across rebuilds.
    private var session: MediaSession? = null
    val mediaSession: MediaSession? get() = session
    private var serviceStarted = false

    private var openJob: Job? = null
    private var sleepJob: Job? = null
    private var reloadJob: Job? = null
    private var syncJob: Job? = null

    // PiP hides subtitles without touching the saved selection
    private var subtitlesSuppressed = false
    // Text-track layout the selection was last applied for; a change (side-loaded files finishing
    // their load, re-prepare) re-applies it
    private var appliedTextSignature: String? = null
    private var loggedTextIds = false

    // Long-press 2x: the speed to restore on release (-1 = no hold active)
    private var holdPrevSpeed = -1f
    // A-B repeat for the current video, with the player message that loops at B
    private var abRepeat = AbRepeat()
    private var abMessage: PlayerMessage? = null
    // Remembered audio track of the video being opened; applied once its tracks are known
    private var pendingAudioPref: AudioTrackPref? = null
    // Preferred-language auto picks for the video being opened (normalised language, null = none)
    private var pendingAutoAudio: String? = null
    private var pendingAutoSubtitle: String? = null
    // Audio file attached to the current video, merged into its media source (null = none)
    private var externalAudio: ExternalAudio? = null
    // The attached file should be selected once its track is known
    private var pendingExternalSelect = false
    // A source with the attached file was set and has not reached READY yet (a failure then drops the file)
    private var extPending = false

    // Volume boost above 100%: a LoudnessEnhancer on the player's audio session, created only while a boost is set
    private var enhancer: LoudnessEnhancer? = null
    private var enhancerSession = C.AUDIO_SESSION_ID_UNSET
    var volumeBoostPercent = 100
        private set
    // When the volume control last wrote the stream; the player reports such writes back (late, possibly several steps behind)
    private var ownWriteAtMs = -1_000_000L
    private var appliedGain = Int.MIN_VALUE
    // Target gain changes of a live enhancer go through a background thread (binder call), latest wins
    private val gainWriter = LatestValueWriter(LatestValueWriter.audioExecutor) { gain ->
        try {
            enhancer?.setTargetGain(gain)
        } catch (_: RuntimeException) {
        }
    }

    // A loader error surfaces while the loader is still far ahead of playback: the failure sits at the buffered end
    private val loadErrorListener = object : AnalyticsListener {
        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData,
            error: java.io.IOException, wasCanceled: Boolean
        ) {
            if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA) return
            loadFailureFrontierMs = maxOf(loadFailureFrontierMs, eventTime.currentPlaybackPositionMs + eventTime.totalBufferedDurationMs)
        }
    }

    // Debug only (see StartTrace): which video decoder was picked and how long its init took
    private val startTraceListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
        ) {
            StartTrace.mark { "video decoder $decoderName initialised in $initializationDurationMs ms" }
        }

        override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
            StartTrace.mark { "video format ${format.sampleMimeType} ${format.width}x${format.height} colorTransfer=${format.colorInfo?.colorTransfer}" }
        }

        override fun onLoadStarted(
            eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData, retryCount: Int
        ) {
            StartTrace.mark { "load started pos=${loadEventInfo.dataSpec.position} len=${loadEventInfo.dataSpec.length} type=${mediaLoadData.dataType}" }
        }

        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData
        ) {
            StartTrace.mark { "load completed pos=${loadEventInfo.dataSpec.position} bytes=${loadEventInfo.bytesLoaded} in ${loadEventInfo.loadDurationMs} ms type=${mediaLoadData.dataType}" }
        }

        override fun onTimelineChanged(eventTime: AnalyticsListener.EventTime, reason: Int) {
            StartTrace.mark { "timeline changed reason=$reason" }
        }

        override fun onTracksChanged(eventTime: AnalyticsListener.EventTime, tracks: Tracks) {
            StartTrace.mark { "tracks changed: " + tracks.groups.groupingBy { it.type }.eachCount() }
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
        ) {
            StartTrace.mark { "audio decoder $decoderName initialised in $initializationDurationMs ms" }
        }
    }

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            applyVolumeBoost()
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            // The stream volume was lowered outside the player UI (system panel, notification): drop the boost.
            // The echo of our own writes (the swipe) is ignored.
            val max = _player.value?.deviceInfo?.maxVolume ?: return
            if (externalVolumeDropsBoost(volume, max, volumeBoostPercent, SystemClock.elapsedRealtime() - ownWriteAtMs)) setVolumeBoost(100)
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            _state.update { it.copy(isPlaying = playing) }
            val exo = _player.value ?: return
            val video = _state.value.currentVideo ?: return
            // Persist immediately on pause (not when playback has ended: that path clears the position)
            if (!playing && !exo.playWhenReady && exo.playbackState != Player.STATE_ENDED && !endHandled &&
                exo.currentPosition > 0 && !offerPending && !opening && !scrubbing
            ) {
                store.setLastResumableVideo(video.id, exo.currentPosition, exo.duration.coerceAtLeast(0L))
                // Home, recents or PiP never leave the player screen: show the bar in the library already
                store.syncLibraryPositions()
                lastSaveMs = SystemClock.elapsedRealtime()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            StartTrace.mark { "playbackState=$playbackState" }
            val exo = _player.value ?: return
            if (opening) return
            when (playbackState) {
                // A scrub that reaches the end must not advance mid-drag; the commit's own seek decides
                Player.STATE_ENDED -> if (!scrubbing) handleEnded()
                Player.STATE_READY -> handleReady(exo)
                else -> Unit
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (!scrubbing && !opening) {
                _state.update { it.copy(positionMs = newPosition.positionMs) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (opening) return
            Log.w(TAG, "Playback error ${error.errorCodeName} at ${_player.value?.currentPosition} of ${_player.value?.duration} ms, loader frontier $loadFailureFrontierMs")
            val video = _state.value.currentVideo
            // The attached audio file cannot be read or parsed: drop it and carry on with the video's own audio
            if (video != null && extPending && externalAudio != null && isSourceReadError(error.errorCode)) {
                dropExternalAudio("That audio file could not be played")
                return
            }
            // A container error in the last seconds of a local file (junk after the last cluster) is its end
            if (video != null && !endHandled) {
                val exo = _player.value
                val duration = exo?.duration?.takeIf { it != C.TIME_UNSET } ?: _state.value.durationMs
                val position = maxOf(exo?.currentPosition ?: -1L, loadFailureFrontierMs, if (scrubbing) scrubLastMs else -1L)
                val isLocal = sourceKindOf(video.path).let { it == SourceKind.LOCAL_PATH || it == SourceKind.FILE_URI || it == SourceKind.CONTENT }
                if (shouldTreatErrorAsEnd(error.errorCode, isLocal && !video.isNetwork, position, duration, readySinceOpen)) {
                    Log.w(TAG, "Container error at $position of $duration ms (playback ${exo?.currentPosition}, loader $loadFailureFrontierMs) treated as the end of the video")
                    abortScrub()
                    handleEnded(fromError = true)
                    return
                }
            }
            val hardware = decoderOverride ?: settings.hardwareDecoding
            val fallback = decideDecoderFallback(error.errorCode, hardware, video != null && fallbackTriedVideoId == video.id)
            if (video != null && fallback != DecoderFallbackAction.NONE) {
                fallbackTriedVideoId = video.id
                val toHardware = fallback == DecoderFallbackAction.SWITCH_TO_HARDWARE
                // Posted: the failing player must not be released from inside its own error callback
                val failing = _player.value
                scope.launch(Dispatchers.Main) {
                    if (released || _player.value !== failing || _state.value.currentVideo?.id != video.id) return@launch
                    switchDecoder(toHardware)
                }
                return
            }
            lastErrorCode = error.errorCode
            var cause: Throwable? = error
            var httpStatus: Int? = null
            while (cause != null && httpStatus == null) {
                if (cause is HttpDataSource.InvalidResponseCodeException) httpStatus = cause.responseCode
                cause = cause.cause
            }
            _state.update { it.copy(errorMessage = streamErrorMessage(error.errorCode, httpStatus, sourceKindOf(it.currentVideo?.path ?: "")), isReady = false) }
        }

        override fun onRenderedFirstFrame() {
            StartTrace.end { "first frame rendered" }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.update { it.copy(videoSize = videoSize) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val hdr = tracks.groups.any { g ->
                g.type == C.TRACK_TYPE_VIDEO && g.isSelected && (0 until g.length).any { i ->
                    g.isTrackSelected(i) && g.getTrackFormat(i).let { isHdrVideo(it.sampleMimeType, it.colorInfo?.colorTransfer) }
                }
            }
            _state.update { it.copy(tracksVersion = it.tracksVersion + 1, isHdr = if (opening) it.isHdr else hdr) }
            if (!opening) {
                applyPendingAudioPref(tracks)
                applyPendingAutoSubtitle(tracks)
                val signature = listTextTracks(tracks).joinToString("\n") { it.configId }
                if (signature != appliedTextSignature) {
                    appliedTextSignature = signature
                    if (!loggedTextIds && signature.isNotEmpty()) {
                        loggedTextIds = true
                        Log.d(TAG, "text track format ids: " + tracks.groups
                            .filter { it.type == C.TRACK_TYPE_TEXT }
                            .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).id } })
                    }
                    applySubtitleSelection(subtitleConfig)
                }
            }
        }
    }

    init {
        // Position poll: publishes the position and saves it at most every 5 s while playing
        // (pause, seek end and exit save immediately)
        scope.launch {
            while (isActive) {
                pollPosition()
                delay(500)
            }
        }
    }

    // ── Player lifecycle ─────────────────────────────────────────────

    /** Builds the player, or rebuilds it (keeping position and play state) when decoder/buffer settings changed. */
    fun ensurePlayer(s: PlayerSettings, networkSource: Boolean? = null) {
        if (released) return
        // The first build already uses the buffer rules of the video about to open (a link or VIEW intent would otherwise rebuild at once)
        if (networkSource != null && _player.value == null) localSource = !networkSource
        // Changing the decoder setting by hand ends a fallback override
        if (s.hardwareDecoding != settings.hardwareDecoding) decoderOverride = null
        settings = s
        val hardware = decoderOverride ?: s.hardwareDecoding
        val key = PlayerKey(hardware, s.bufferSizeSec, s.hdrLook, localSource)
        val old = _player.value
        if (old == null) {
            StartTrace.mark { "ExoPlayer build start" }
            val exo = buildPlayer(s, hardware)
            StartTrace.mark { "ExoPlayer built" }
            _player.value = exo
            session = buildSession(exo)
            builtKey = key
            return
        }
        if (key == builtKey) return
        rebuildPlayer(old, hardware, keepItem = true)
        builtKey = key
    }

    /**
     * Automatic fallback: this video continues from the same position on the other decoder path. The saved
     * setting is untouched; the override ends when another video opens or the setting is changed.
     */
    private fun switchDecoder(hardware: Boolean) {
        val old = _player.value ?: return
        decoderOverride = hardware
        rebuildPlayer(old, hardware, keepItem = true)
        builtKey = PlayerKey(hardware, settings.bufferSizeSec, settings.hdrLook, localSource)
        Toast.makeText(app, if (hardware) "Switched to hardware decoder" else "Switched to software decoder", Toast.LENGTH_SHORT).show()
    }

    private fun rebuildPlayer(old: ExoPlayer, hardware: Boolean, keepItem: Boolean) {
        val s = settings
        persistPosition()
        val position = old.currentPosition
        val playWhenReady = old.playWhenReady
        val item = if (keepItem) old.currentMediaItem else null
        val trackParams = old.trackSelectionParameters
        old.removeListener(listener)
        abMessage?.cancel()
        abMessage = null
        _player.value = null
        releaseEnhancer()
        old.release()
        appliedTextSignature = null
        val exo = buildPlayer(s, hardware)
        if (item != null) {
            setItem(exo, item, position)
            exo.trackSelectionParameters = trackParams
            exo.prepare()
        }
        exo.playWhenReady = playWhenReady
        _player.value = exo
        session?.setPlayer(exo) ?: run { session = buildSession(exo) }
        applyVolumeBoost()
        holdPrevSpeed = -1f
        armAbMessage()
    }

    private fun buildSession(exo: ExoPlayer): MediaSession {
        val builder = MediaSession.Builder(app, exo).setId("player1")
        // Tapping the notification brings the existing task forward
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { launch ->
            builder.setSessionActivity(
                PendingIntent.getActivity(app, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        }
        return builder.build()
    }

    // ── Background playback service ──────────────────────────────────

    /**
     * Starts [PlaybackService] (Media3 promotes it to foreground while playing). Call only while the
     * app is visible: from the background API 31+ refuses to start it.
     */
    fun startBackgroundService() {
        if (released || session == null) return
        // A vault video never plays in the background and never gets a notification service
        if (_state.value.currentVideo?.let { isVaultVideo(it) } == true) return
        try {
            app.startService(Intent(app, PlaybackService::class.java))
            serviceStarted = true
        } catch (e: IllegalStateException) { // includes ForegroundServiceStartNotAllowedException
            Log.w(TAG, "Could not start the playback service", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start the playback service", e)
        }
    }

    fun stopBackgroundService() {
        if (!serviceStarted) return
        serviceStarted = false
        app.stopService(Intent(app, PlaybackService::class.java))
    }

    /** True while the service is running and the player is actually playing (or about to). */
    fun isPlayingInBackground(): Boolean {
        val exo = _player.value ?: return false
        return serviceStarted && exo.playWhenReady &&
            (exo.playbackState == Player.STATE_READY || exo.playbackState == Player.STATE_BUFFERING)
    }

    /** The task was swiped away: stop playing and keep the position. */
    fun pauseAndSave() {
        _player.value?.pause()
        stopForScreenExit()
    }

    private fun buildPlayer(s: PlayerSettings, hardware: Boolean): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                s.bufferSizeSec * 1000,
                s.bufferSizeSec * 1000,
                100,
                250
            )
            .setBackBuffer(if (localSource) LOCAL_BACK_BUFFER_MS else NETWORK_BACK_BUFFER_MS, true)
            // Local: the byte cap applies (a 4K remux would otherwise buffer tens of MB per second of time target)
            .setPrioritizeTimeOverSizeThresholds(!localSource)
            .build()

        val renderersFactory = FallbackRenderersFactory(app, requestSdrForHdr = s.hdrLook == HdrLook.TONE_MAPPED)
            .forceEnableMediaCodecAsynchronousQueueing()
            .setEnableDecoderFallback(true)
            .apply {
                if (!hardware) {
                    // Software decoders first, hardware ones remain as fallback.
                    setMediaCodecSelector(MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                        MediaCodecSelector.DEFAULT
                            .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                            .sortedBy { if (it.softwareOnly) 0 else 1 }
                    })
                }
            }

        return ExoPlayer.Builder(app, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory())
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.EXACT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus= */ true
            )
            .setHandleAudioBecomingNoisy(true)
            // Lets the player report stream volume changes (onDeviceVolumeChanged) so a boost cannot linger
            .setDeviceVolumeControlEnabled(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                playWhenReady = true
                setPlaybackSpeed(s.defaultSpeed)
                addListener(listener)
                scrubProbe?.let { setVideoFrameMetadataListener(it) }
                addAnalyticsListener(loadErrorListener)
                if (BuildConfig.DEBUG) {
                    addAnalyticsListener(startTraceListener)
                    addAnalyticsListener(PerfProbe.analytics)
                }
            }
    }

    // Local files are read through a read-ahead buffer (see ReadAheadDataSource)
    private fun dataSources(): DataSource.Factory {
        val base = DefaultDataSource.Factory(app)
        return DataSource.Factory { ReadAheadDataSource(base.createDataSource()) }
    }

    private fun mediaSourceFactory() =
        DefaultMediaSourceFactory(app, TolerantTailExtractorsFactory(DefaultExtractorsFactory())).setDataSourceFactory(dataSources())

    /**
     * Puts [item] on [exo]. With an attached audio file the video's own source (subtitles included) is merged with a
     * progressive source for the file, which plays in sync from the same timeline; the file's tracks are listed as extra
     * audio tracks. Without one this is a plain setMediaItem.
     */
    private fun setItem(exo: ExoPlayer, item: MediaItem, position: Long) {
        val ext = externalAudio
        if (ext == null) {
            extPending = false
            exo.setMediaItem(item, position)
            return
        }
        val video = mediaSourceFactory().createMediaSource(item)
        val audio = ProgressiveMediaSource.Factory(dataSources(), TolerantTailExtractorsFactory(DefaultExtractorsFactory()))
            .createMediaSource(MediaItem.fromUri(Uri.parse(ext.uri)))
        extPending = true
        exo.setMediaSource(MergingMediaSource(video, audio), position)
    }

    /** Saves the position, syncs the library's progress bars and releases the player. Idempotent. */
    fun release() {
        if (released) return
        persistPosition()
        store.syncLibraryPositions()
        released = true
        openJob?.cancel()
        sleepJob?.cancel()
        reloadJob?.cancel()
        syncJob?.cancel()
        scope.cancel()
        abMessage?.cancel()
        abMessage = null
        // Session first, then the player it wraps
        session?.release()
        session = null
        releaseEnhancer()
        _player.value?.let {
            it.removeListener(listener)
            it.release()
        }
        _player.value = null
        stopBackgroundService()
    }

    /** Sets the volume boost (100 = none .. 150). The stream volume is the caller's business. */
    fun setVolumeBoost(percent: Int) {
        if (released) return
        val next = percent.coerceIn(100, MAX_BOOST_PERCENT)
        if (next == volumeBoostPercent) return
        volumeBoostPercent = next
        applyVolumeBoost()
    }

    /** The volume control just wrote the stream volume: the player's report of it is not an outside change. */
    fun noteOwnVolumeWrite() {
        ownWriteAtMs = SystemClock.elapsedRealtime()
    }

    private fun applyVolumeBoost() {
        val sessionId = _player.value?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
        if (sessionId != enhancerSession) releaseEnhancer()
        val gain = boostGainMillibels(volumeBoostPercent)
        try {
            if (gain == 0) {
                enhancer?.let {
                    it.setTargetGain(0)
                    it.setEnabled(false)
                }
                appliedGain = 0
                return
            }
            if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
            val live = enhancer
            if (live != null && appliedGain > 0) {
                // Enabled already: only the gain moves, off the UI thread
                if (gain != appliedGain) {
                    appliedGain = gain
                    gainWriter.submit(gain)
                }
                return
            }
            val e = live ?: LoudnessEnhancer(sessionId).also {
                enhancer = it
                enhancerSession = sessionId
            }
            e.setTargetGain(gain)
            e.setEnabled(true)
            appliedGain = gain
        } catch (e: RuntimeException) {
            Log.w(TAG, "Volume boost unavailable", e)
            releaseEnhancer()
        }
    }

    private fun releaseEnhancer() {
        val e = enhancer ?: return
        enhancer = null
        enhancerSession = C.AUDIO_SESSION_ID_UNSET
        appliedGain = Int.MIN_VALUE
        try {
            e.setEnabled(false)
            e.release()
        } catch (_: RuntimeException) {
        }
    }

    /** Called when the player screen goes away but the controller may live on. */
    fun stopForScreenExit() {
        // The boost only lives while the player screen is up
        setVolumeBoost(100)
        persistPosition()
        store.syncLibraryPositions()
    }

    // ── Queue and opening ────────────────────────────────────────────

    fun setQueue(videos: List<VideoItem>, currentId: String) {
        queue = videos
        queueCurrentId = currentId
    }

    private fun queueIndex(): Int {
        val id = _state.value.currentVideo?.id ?: queueCurrentId
        return queue.indexOfFirst { it.id == id }
    }

    /** Videos queued with Play next / Add to queue; they play before the folder-order next. */
    val queued: StateFlow<List<VideoItem>> get() = playQueue.items

    fun next(): Boolean {
        // Queued files that vanished since they were queued are skipped
        while (true) {
            val queuedNext = playQueue.poll() ?: break
            if (!File(queuedNext.path).exists()) continue
            openInternal(queuedNext)
            return true
        }
        val idx = queueIndex()
        if (idx < 0 || idx >= queue.size - 1) return false
        openInternal(queue[idx + 1])
        return true
    }

    fun previous(): Boolean {
        val idx = queueIndex()
        if (idx <= 0) return false
        openInternal(queue[idx - 1])
        return true
    }

    private fun openInternal(video: VideoItem) =
        open(video, settingsRepo.getVideoSubtitleConfig(video.id), settings.resumeMode)

    /** Switches to [video] on the existing player. The side-loaded subtitle files are built on IO first. */
    /** Set by the player screen from its lifecycle: STARTED = true, stopped or gone = false. */
    fun setScreenInForeground(foreground: Boolean) {
        screenInForeground = foreground
    }

    fun open(video: VideoItem, sub: VideoSubtitleConfig, resumeMode: ResumeMode) {
        if (released) return
        StartTrace.mark { "open() called" }
        localSource = !video.isNetwork
        if (_player.value == null) ensurePlayer(settings)
        abortScrub()
        // Playing a queued video by hand also takes it off the queue
        playQueue.remove(video.id)

        // Leave the outgoing video the way the old per-video teardown did
        persistPosition()
        store.syncLibraryPositions()
        fallbackTriedVideoId = null
        // A decoder fallback was for the previous video only: back to the saved decoder setting
        if (decoderOverride != null) {
            decoderOverride = null
            _player.value?.let { rebuildPlayer(it, settings.hardwareDecoding, keepItem = false) }
            builtKey = PlayerKey(settings.hardwareDecoding, settings.bufferSizeSec, settings.hdrLook, localSource)
        }
        // The buffer rules differ for local and network sources and are fixed per player: a change of kind builds a new one
        if (builtKey?.local != localSource) {
            val hardware = decoderOverride ?: settings.hardwareDecoding
            _player.value?.let { rebuildPlayer(it, hardware, keepItem = false) }
            builtKey = PlayerKey(hardware, settings.bufferSizeSec, settings.hdrLook, localSource)
        }

        openJob?.cancel()
        reloadJob?.cancel()
        syncJob?.cancel()
        opening = true
        readySinceOpen = false
        endHandled = false
        loadFailureFrontierMs = 0L
        offerPending = false
        offeredPositionMs = 0L
        lastSaveMs = 0L
        subtitleConfig = sub
        holdPrevSpeed = -1f
        pendingAudioPref = null
        pendingAutoAudio = null
        pendingAutoSubtitle = null
        externalAudio = null
        pendingExternalSelect = false
        extPending = false
        abRepeat = AbRepeat()
        abMessage?.cancel()
        abMessage = null
        _state.update {
            it.copy(
                currentVideo = video,
                isReady = false,
                positionMs = 0L,
                durationMs = 0L,
                errorMessage = null,
                abAMs = -1L,
                abBMs = -1L,
                canSeek = false,
                isHdr = false,
                externalAudio = null
            )
        }
        if (VaultSessionRules.shouldRecordResume(video.id)) store.setLastResumableVideoId(video.id)

        openJob = scope.launch {
            val (item, lastPosition, audioPref) = withContext(Dispatchers.IO) {
                Triple(buildMediaItem(video, sub), settingsRepo.getLastPosition(video.id), loadAudioPref(video))
            }
            val (attached, attachedGone) = withContext(Dispatchers.IO) { loadExternalAudio(video) }
            if (attachedGone) Toast.makeText(app, "The attached audio file is no longer available", Toast.LENGTH_SHORT).show()
            externalAudio = attached
            pendingExternalSelect = attached?.active == true
            _state.update { it.copy(externalAudio = attached) }
            // Subtitles are picked automatically only for a video whose subtitles nobody has touched yet
            var autoSubtitle = resolveWantedLanguage(settings.preferredSubtitleLanguage)
            if (autoSubtitle != null && (sub.selectedTrackIds.isNotEmpty() ||
                    withContext(Dispatchers.IO) { settingsRepo.hasVideoSubtitleConfig(video.id) })) autoSubtitle = null
            StartTrace.mark { "media item built on IO" }
            // The player may have been rebuilt while the file work ran: take the current one
            val exo = _player.value ?: return@launch

            val builder = exo.trackSelectionParameters.buildUpon()
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            exo.trackSelectionParameters = builder.build()

            var startPosition = 0L
            // Nobody can answer "resume?" while backgrounded: ASK then continues where the video was left
            when (decideResume(resumeMode, lastPosition, video.durationMs, canAsk = screenInForeground)) {
                ResumeDecision.START_AT_SAVED -> startPosition = lastPosition ?: 0L
                ResumeDecision.ASK -> {
                    // Remember the offered position: it must not be overwritten while the question is open
                    offeredPositionMs = lastPosition ?: 0L
                    offerPending = true
                }
                ResumeDecision.START_AT_ZERO -> {}
            }

            appliedTextSignature = null
            pendingAudioPref = audioPref
            pendingAutoAudio = resolveWantedLanguage(settings.preferredAudioLanguage)
            pendingAutoSubtitle = autoSubtitle
            // Paused until the user answers the resume question
            exo.playWhenReady = !offerPending
            exo.setPlaybackSpeed(settings.defaultSpeed)
            setItem(exo, item, startPosition)
            exo.prepare()
            _state.update { it.copy(positionMs = startPosition) }
            StartTrace.mark { "prepare() called, startPosition=$startPosition, resumeOffer=$offerPending" }
            opening = false
        }
    }

    // Runs on IO: shifting the subtitle timestamps reads and writes files.
    private fun buildMediaItem(video: VideoItem, config: VideoSubtitleConfig): MediaItem {
        // Only a bare filesystem path becomes a file Uri; http(s), rtsp, content and file Uris are parsed as they are
        val uri = if (sourceKindOf(video.path) == SourceKind.LOCAL_PATH) {
            Uri.fromFile(File(video.path))
        } else {
            Uri.parse(video.path)
        }

        // Every added file is attached; which one renders is decided by applySubtitleSelection.
        // Temp copies of the previous build are no longer referenced once the new item replaces it.
        app.cacheDir.listFiles { f -> f.name.startsWith("temp_sync_${video.id}_") }?.forEach { it.delete() }
        val stamp = System.currentTimeMillis()
        val subtitleConfigurations = mutableListOf<MediaItem.SubtitleConfiguration>()
        config.addedPaths.forEachIndexed { index, path ->
            val originalFile = File(path)
            if (!originalFile.exists()) return@forEachIndexed
            val mimeType = when (originalFile.extension.lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            // The timecode shifter only understands SRT/VTT; ASS/SSA files are attached unshifted
            val file = if (config.syncOffsetMs == 0 || mimeType == MimeTypes.TEXT_SSA) {
                originalFile
            } else {
                val tempExt = if (mimeType == MimeTypes.TEXT_VTT) "vtt" else "srt"
                File(app.cacheDir, "temp_sync_${video.id}_${index}_$stamp.$tempExt").also {
                    shiftSubtitleTimestamps(originalFile, it, config.syncOffsetMs.toLong())
                }
            }
            subtitleConfigurations.add(
                MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
                    .setId("$CUSTOM_PREFIX$path")
                    .setMimeType(mimeType)
                    .setLabel(originalFile.name)
                    .build()
            )
        }

        return MediaItem.Builder()
            .setUri(uri)
            .apply {
                if (isVaultVideo(video)) setMediaId(PRIVATE_MEDIA_ID)
                (mimeHintFor(video.path) ?: video.mimeType)?.let { setMimeType(it) }
            }
            .setSubtitleConfigurations(subtitleConfigurations)
            .setMediaMetadata(buildMetadata(video))
            .build()
    }

    // Vault videos are generic in the notification/session: no real title, no artwork
    private fun buildMetadata(video: VideoItem): MediaMetadata {
        val builder = MediaMetadata.Builder()
        if (isVaultVideo(video)) return builder.setTitle("Private video").build()
        builder.setTitle(video.title)
        if (video.isNetwork) return builder.build()
        val thumb = File(File(File(app.cacheDir, "video_thumbnails"), video.id), "library_thumb.jpg")
        if (thumb.exists() && thumb.length() > 0) builder.setArtworkUri(Uri.fromFile(thumb))
        return builder.build()
    }

    private fun isVaultVideo(video: VideoItem): Boolean {
        if (video.isLocked || VaultIds.isVaultId(video.id)) return true
        if (video.isNetwork || sourceKindOf(video.path) != SourceKind.LOCAL_PATH) return false
        return try {
            File(video.path).canonicalPath.startsWith(File(app.filesDir, "hidden_vault").canonicalPath)
        } catch (_: java.io.IOException) {
            false
        }
    }

    // ── Player events ────────────────────────────────────────────────

    private fun handleEnded(fromError: Boolean = false) {
        val backToList = settingsRepo.loadAppSettings().backToList
        val action = decideEndAction(abRepeat.isActive, backToList)
        // A-B repeat with B at the very end: loop instead of advancing
        if (action == EndAction.LOOP_AB) {
            _player.value?.let {
                // A player stopped by an error has to be prepared again before it can seek
                if (fromError) it.prepare()
                it.seekTo(abRepeat.aMs)
                it.play()
            }
            return
        }
        endHandled = true
        val ended = _state.value.currentVideo
        ended?.let { v ->
            // Before the position is cleared
            store.markWatchedOnEnd(v.id)
            store.clearLastPosition(v.id)
            store.clearLastResumableVideoId(v.id)
        }
        if (action == EndAction.BACK_TO_LIST) {
            _events.tryEmit(PlaybackEvent.Ended(backToList = true))
            return
        }
        // Posted: advancing may rebuild the player (a decoder fallback ends here), which must not happen
        // inside the end callback of the very player being released
        scope.launch(Dispatchers.Main) {
            if (!shouldAdvanceAfterEnd(released, ended?.id, _state.value.currentVideo?.id, opening)) return@launch
            if (!next()) _events.tryEmit(PlaybackEvent.Ended(backToList = false))
        }
    }

    private fun handleReady(exo: ExoPlayer) {
        readySinceOpen = true
        extPending = false
        endHandled = false
        _state.update { it.copy(isReady = true, durationMs = exo.duration.coerceAtLeast(0L), errorMessage = null, canSeek = exo.isCurrentMediaItemSeekable && exo.duration > 0L) }
    }

    /** Retry after a playback error: prepares the same item again, from where it stopped. */
    fun retry() {
        val exo = _player.value ?: return
        if (_state.value.errorMessage == null || exo.currentMediaItem == null) return
        _state.update { it.copy(errorMessage = null) }
        loadFailureFrontierMs = 0L
        // A live stream that fell out of its window restarts at the live edge, not at the stale position
        if (lastErrorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) exo.seekToDefaultPosition()
        exo.prepare()
        exo.play()
    }

    private fun pollPosition() {
        val exo = _player.value ?: return
        if (scrubbing || opening || !exo.isPlaying) return
        val video = _state.value.currentVideo ?: return
        val position = exo.currentPosition
        // Fallback for the precise player message (a seek that landed just past B)
        abRepeat.loopTarget(position)?.let { exo.seekTo(it); return }
        // An attached audio file longer than the video keeps playing after the last frame: that is the end
        if (externalAudioOutlastsVideo(externalAudio != null, position, _state.value.durationMs, endHandled)) {
            _state.update { it.copy(positionMs = it.durationMs) }
            handleEnded()
            return
        }
        _state.update { it.copy(positionMs = position) }
        val now = SystemClock.elapsedRealtime()
        // While the resume offer is unanswered, keep the stored position the offer is showing
        if (position > 0 && now - lastSaveMs >= 5000L && !offerPending) {
            lastSaveMs = now
            store.setLastResumableVideo(video.id, position, _state.value.durationMs)
        }
    }

    private fun persistPosition() {
        val exo = _player.value ?: return
        val video = _state.value.currentVideo ?: return
        if (!shouldPersistPosition(exo.playbackState == Player.STATE_ENDED || endHandled, offerPending, opening)) return
        store.setLastResumableVideo(video.id, exo.currentPosition, exo.duration)
    }

    // ── UI hooks ─────────────────────────────────────────────────────

    /**
     * Starts a scrub (swipe or seek-bar drag): pauses and puts the player in Media3 scrubbing mode
     * (audio/metadata off, seeks coalesced, codec kept running) with CLOSEST_SYNC seeks, so the video
     * surface follows [scrubTo] live. The poll, discontinuity updates and position saves stay quiet
     * until [endScrub]. Returns false when there is nothing to scrub.
     */
    fun beginScrub(): Boolean {
        val exo = _player.value ?: return false
        if (scrubbing || opening) return false
        // Live, unknown duration or non-seekable: nothing to scrub (and C.TIME_UNSET is negative)
        if (exo.duration <= 0 || !exo.isCurrentMediaItemSeekable) return false
        // The user is steering now: a pending resume offer must not override the scrub later
        dismissResumeOffer()
        scrubbing = true
        scrubWasPlaying = exo.isPlaying || exo.playWhenReady
        scrubStartMs = exo.currentPosition
        scrubLastMs = -1L
        scrubSeekCount = 0
        scrubRefined = false
        scrubRestoreSeekParams = exo.seekParameters
        exo.pause()
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        // Defaults: audio + metadata tracks off, higher codec operating rate, codec flush skipping,
        // decode-only flag, dynamic scheduling. Seek tolerance stays null = the player's SeekParameters.
        exo.setScrubbingModeParameters(ScrubbingModeParameters.DEFAULT)
        exo.setScrubbingModeEnabled(true)
        scrubProbe?.onBegin(scrubStartMs, "wasPlaying=$scrubWasPlaying")
        return true
    }

    /** Seeks to [positionMs] (clamped to the duration); near-duplicate targets are skipped. Returns the clamped target. */
    fun scrubTo(positionMs: Long): Long {
        val exo = _player.value ?: return positionMs
        val target = clampScrubTarget(positionMs, exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L)
        if (!scrubbing) return target
        if (shouldDispatchScrubSeek(scrubLastMs, target)) {
            if (scrubRefined) {
                scrubRefined = false
                exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            }
            scrubLastMs = target
            scrubSeekCount++
            scrubProbe?.onScrubSeek(target)
            exo.seekTo(target)
        }
        // Finger at rest: after REFINE_DELAY_MS re-seek the same target EXACT
        refineJob?.cancel()
        refineJob = scope.launch {
            delay(REFINE_DELAY_MS)
            refineScrub()
        }
        return target
    }

    /** Re-seeks the last scrub target EXACT so the frame shown matches the pill and the resume point. */
    fun refineScrub() {
        val exo = _player.value ?: return
        if (!shouldRefineScrub(scrubbing, scrubRefined, scrubLastMs)) return
        scrubRefined = true
        exo.setSeekParameters(SeekParameters.EXACT)
        scrubProbe?.onRefine(scrubLastMs)
        exo.seekTo(scrubLastMs)
    }

    /** Drops an active scrub without seeking or resuming (a new video is opening). */
    private fun abortScrub() {
        if (!scrubbing) return
        scrubbing = false
        refineJob?.cancel()
        scrubRefined = false
        _player.value?.let {
            it.setScrubbingModeEnabled(false)
            it.setSeekParameters(scrubRestoreSeekParams)
        }
    }

    /**
     * Ends the scrub. With [commit] it seeks to [positionMs] using the same CLOSEST_SYNC parameters the
     * scrub used, so the landed frame is the last one shown, then resumes if the video was playing. A
     * scrub that never moved (a seek-bar tap) lands EXACT instead. Without [commit] it returns to the
     * start position.
     */
    fun endScrub(positionMs: Long, commit: Boolean = true) {
        if (!scrubbing) return
        scrubbing = false
        refineJob?.cancel()
        val exo = _player.value ?: return
        exo.setScrubbingModeEnabled(false)
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        var target = clampScrubTarget(if (commit) positionMs else scrubStartMs, duration)
        // Within the dedupe threshold of the last scrub seek: reuse it, so the target (and frame) is identical
        if (commit && scrubLastMs >= 0 && !shouldDispatchScrubSeek(scrubLastMs, target)) target = scrubLastMs
        // A commit that reaches the end is the end: no seek (a keyframe snap would play the last seconds again)
        if (scrubCommitReachesEnd(commit, target, duration)) {
            exo.setSeekParameters(scrubRestoreSeekParams)
            scrubProbe?.onEnd(positionMs, target, commit)
            _state.update { it.copy(positionMs = duration) }
            handleEnded()
            return
        }
        // Refined = the last scrub seek was already EXACT (same position, same parameters); keep them
        if (finalSeekIsExact(commit, scrubSeekCount, scrubRefined) || scrubCommitNeedsExactSeek(commit, target, duration)) exo.setSeekParameters(SeekParameters.EXACT)
        else exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        scrubProbe?.onEnd(positionMs, target, commit)
        exo.seekTo(target)
        // Messages to the playback thread are ordered: the seek above is resolved with the scrub parameters
        exo.setSeekParameters(scrubRestoreSeekParams)
        _state.update { it.copy(positionMs = target) }
        // Home mid-drag without background playback: stay paused
        if (scrubWasPlaying && (screenInForeground || serviceStarted)) exo.play() else exo.pause()
        persistPosition()
    }

    /** Publishes a position the UI just seeked to, without waiting for the next poll. */
    fun overridePosition(positionMs: Long) {
        _state.update { it.copy(positionMs = positionMs) }
    }

    // ── Subtitles ────────────────────────────────────────────────────

    /**
     * Shows the track the config selects (last checked wins) or none, without re-preparing.
     * Custom files match by Format.id (Media3 prefixes side-loaded ids with the period index, which
     * is stripped); embedded tracks by language|label|ordinal. Legacy embedded:g_t ids are migrated.
     */
    fun applySubtitleSelection(config: VideoSubtitleConfig) {
        subtitleConfig = config
        val exo = _player.value ?: return
        val resolution = resolveSubtitleSelection(exo.currentTracks, config.selectedTrackIds)
        val builder = exo.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        resolution.override?.let { builder.setOverrideForType(it) }
        // Nothing resolvable (nothing checked, or its track has not loaded yet) shows nothing
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitlesSuppressed || resolution.override == null)
        exo.trackSelectionParameters = builder.build()

        resolution.migratedIds?.let { ids ->
            subtitleConfig = config.copy(selectedTrackIds = ids)
            _state.value.currentVideo?.let { _events.tryEmit(PlaybackEvent.SubtitleIdsMigrated(it.id, ids)) }
        }
    }

    /** Hides the subtitles (Picture-in-Picture) or brings the selected one back. */
    fun setSubtitlesSuppressed(suppressed: Boolean) {
        if (subtitlesSuppressed == suppressed) return
        subtitlesSuppressed = suppressed
        applySubtitleSelection(subtitleConfig)
    }

    /** A subtitle file was added: rebuilds the media item once, keeping position and play state. */
    fun reloadSubtitles(config: VideoSubtitleConfig) {
        subtitleConfig = config
        val video = _state.value.currentVideo ?: return
        syncJob?.cancel()
        reloadJob?.cancel()
        reloadJob = scope.launch {
            val item = withContext(Dispatchers.IO) { buildMediaItem(video, config) }
            val exo = _player.value ?: return@launch
            if (_state.value.currentVideo?.id != video.id || opening) return@launch
            val position = exo.currentPosition
            val playWhenReady = exo.playWhenReady
            appliedTextSignature = null
            setItem(exo, item, position)
            exo.prepare()
            exo.playWhenReady = playWhenReady
            armAbMessage()
        }
    }

    /** The sync offset changed: re-prepares once after the user stops tapping (600 ms). */
    fun scheduleSubtitleSync(config: VideoSubtitleConfig) {
        subtitleConfig = config
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(600)
            reloadSubtitles(config)
        }
    }

    fun answerResume(resume: Boolean) {
        if (!offerPending) return
        offerPending = false
        val target = if (resume) offeredPositionMs else 0L
        _player.value?.let { it.seekTo(target); it.playWhenReady = true }
        _state.update { it.copy(positionMs = target) }
    }

    /** The offer was dismissed without an answer: playback starts from the beginning and saving resumes. */
    fun dismissResumeOffer() {
        if (!offerPending) return
        offerPending = false
        _player.value?.playWhenReady = true
    }

    // ── Long-press 2x speed ──────────────────────────────────────────

    /** Plays at 2x while the finger is held. Only while playing; the previous speed is restored by [endHoldSpeed]. */
    fun beginHoldSpeed(): Boolean {
        val exo = _player.value ?: return false
        // Already at or above 2x (default speed): nothing to boost, no pill
        if (holdPrevSpeed >= 0f || opening || scrubbing || !exo.isPlaying || exo.playbackParameters.speed >= HOLD_SPEED) return false
        holdPrevSpeed = exo.playbackParameters.speed
        exo.setPlaybackSpeed(HOLD_SPEED)
        return true
    }

    fun endHoldSpeed() {
        if (holdPrevSpeed < 0f) return
        val speed = holdPrevSpeed
        holdPrevSpeed = -1f
        _player.value?.setPlaybackSpeed(speed)
    }

    // ── A-B repeat ───────────────────────────────────────────────────

    /** Seek-bar long-press: sets A, then B, then clears. Returns the new points. */
    fun toggleAbRepeat(): AbRepeat {
        val exo = _player.value ?: return abRepeat
        if (opening || exo.duration <= 0 || !exo.isCurrentMediaItemSeekable) return abRepeat
        abRepeat = abRepeat.advance(exo.currentPosition)
        _state.update { it.copy(abAMs = abRepeat.aMs, abBMs = abRepeat.bMs) }
        armAbMessage()
        return abRepeat
    }

    // Delivered on the main looper when playback reaches B, so the loop is exact instead of the 500 ms poll
    private fun armAbMessage() {
        abMessage?.cancel()
        abMessage = null
        val exo = _player.value ?: return
        val ab = abRepeat
        if (!ab.isActive) return
        abMessage = exo.createMessage { _, _ -> _player.value?.seekTo(abRepeat.aMs) }
            .setLooper(Looper.getMainLooper())
            .setPosition(ab.bMs)
            .setDeleteAfterDelivery(false)
            .send()
    }

    // ── Audio track memory ───────────────────────────────────────────

    // Library videos only: vault items stay out of app prefs, links have no stable identity
    private fun canRememberAudio(video: VideoItem): Boolean = !video.isNetwork && !isVaultVideo(video)

    // Runs on IO: SharedPreferences read
    private fun loadAudioPref(video: VideoItem): AudioTrackPref? =
        if (canRememberAudio(video)) decodeAudioPref(settingsRepo.getAudioPref(video.id)) else null

    // The video's own audio groups: the attached file's track is not part of the remembered choice or the language picks
    private fun embeddedAudioGroups(tracks: Tracks): List<Tracks.Group> =
        tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && !it.isExternalAudio() }

    private fun Tracks.Group.isExternalAudio(): Boolean =
        externalAudio != null && type == C.TRACK_TYPE_AUDIO && length > 0 && isExternalAudioFormatId(getTrackFormat(0).id)

    private fun audioLanguages(tracks: Tracks): List<String?> = embeddedAudioGroups(tracks)
        .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).language } }

    /**
     * Called by the audio dialog when an embedded track is chosen: remembers it (position among the video's own audio
     * tracks) for this video. An attached audio file stays listed but is no longer the active audio.
     */
    fun rememberAudioTrack(index: Int) {
        val exo = _player.value ?: return
        val video = _state.value.currentVideo ?: return
        externalAudio?.takeIf { it.active }?.let { storeExternalAudio(video, it.copy(active = false)) }
        if (!canRememberAudio(video)) return
        val languages = audioLanguages(exo.currentTracks)
        if (index !in languages.indices) return
        settingsRepo.saveAudioPref(video.id, encodeAudioPref(AudioTrackPref(languages[index], index)))
    }

    private fun Format.toLanguageTrack() = LanguageTrack(
        language = language,
        forced = selectionFlags and C.SELECTION_FLAG_FORCED != 0 || label?.contains("forced", ignoreCase = true) == true,
        commentary = roleFlags and (C.ROLE_FLAG_COMMENTARY or C.ROLE_FLAG_DESCRIBES_VIDEO) != 0 ||
            label?.contains("commentary", ignoreCase = true) == true
    )

    /**
     * Once per opened video, when its audio tracks are known: the remembered choice wins; if there is none (or it no
     * longer resolves) the preferred audio language picks a track; otherwise the default stays.
     */
    private fun applyPendingAudioPref(tracks: Tracks) {
        if (pendingExternalSelect) {
            val external = tracks.groups.firstOrNull { it.isExternalAudio() }
            if (external != null) {
                // The attached file is the active audio: it wins over the remembered embedded track
                pendingExternalSelect = false
                pendingAudioPref = null
                pendingAutoAudio = null
                _player.value?.let { exo ->
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .addOverride(TrackSelectionOverride(external.mediaTrackGroup, 0))
                        .build()
                }
                return
            }
            // Embedded audio is known but the file brought none (no audio in it): fall back to the usual picks
            if (embeddedAudioGroups(tracks).isNotEmpty()) pendingExternalSelect = false
        }
        val pref = pendingAudioPref
        val auto = pendingAutoAudio
        if (pref == null && auto == null) return
        val languages = audioLanguages(tracks)
        if (languages.isEmpty()) return // tracks not known yet
        pendingAudioPref = null
        pendingAutoAudio = null
        val target = pref?.let { pickAudioTrack(it, languages) }
            ?: pickPreferredTrack(
                embeddedAudioGroups(tracks)
                    .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).toLanguageTrack() } },
                auto
            )
            ?: return
        val exo = _player.value ?: return
        var counter = 0
        for (group in embeddedAudioGroups(tracks)) {
            for (i in 0 until group.length) {
                if (counter++ == target) {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .addOverride(TrackSelectionOverride(group.mediaTrackGroup, i))
                        .build()
                    return
                }
            }
        }
    }

    /**
     * Once per opened video with untouched subtitles: checks the embedded track matching the preferred subtitle
     * language (the UI saves it like a manual pick, so the panel shows it and unchecking it sticks).
     */
    private fun applyPendingAutoSubtitle(tracks: Tracks) {
        val wanted = pendingAutoSubtitle ?: return
        val embedded = listTextTracks(tracks).filter { !it.isCustom }
        if (embedded.isEmpty()) return // not known yet (or none)
        pendingAutoSubtitle = null
        val target = pickPreferredTrack(embedded.map { it.group.getTrackFormat(it.trackIndex).toLanguageTrack() }, wanted)
            ?.let { embedded[it] } ?: return
        val ids = listOf(target.configId)
        subtitleConfig = subtitleConfig.copy(selectedTrackIds = ids)
        _state.value.currentVideo?.let { _events.tryEmit(PlaybackEvent.SubtitleIdsMigrated(it.id, ids)) }
        appliedTextSignature = null // the selection is applied by the signature check that follows
    }

    // ── Attached audio file ──────────────────────────────────────────

    // Runs on IO. The stored file must still open; otherwise it is dropped (second = it was gone).
    private fun loadExternalAudio(video: VideoItem): Pair<ExternalAudio?, Boolean> {
        if (!canRememberAudio(video)) return null to false
        val stored = decodeExternalAudio(settingsRepo.getExternalAudio(video.id)) ?: return null to false
        val readable = try {
            app.contentResolver.openAssetFileDescriptor(Uri.parse(stored.uri), "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
        if (readable) return stored to false
        settingsRepo.clearExternalAudio(video.id)
        releaseUriPermission(stored.uri)
        return null to true
    }

    private fun releaseUriPermission(uri: String) {
        try {
            app.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }

    // Keeps the field, the published state and (for library videos) the stored copy in step
    private fun storeExternalAudio(video: VideoItem, audio: ExternalAudio?) {
        externalAudio = audio
        _state.update { it.copy(externalAudio = audio) }
        if (!canRememberAudio(video)) return
        if (audio == null) settingsRepo.clearExternalAudio(video.id)
        else settingsRepo.saveExternalAudio(video.id, encodeExternalAudio(audio))
    }

    /** Attaches [uri] (read permission already persisted by the caller) to the current video and plays it. */
    fun attachExternalAudio(uri: Uri, name: String) {
        val video = _state.value.currentVideo ?: return
        if (isVaultVideo(video) || opening) return
        externalAudio?.takeIf { it.uri != uri.toString() }?.let { releaseUriPermission(it.uri) }
        storeExternalAudio(video, ExternalAudio(uri.toString(), name, active = true))
        pendingExternalSelect = true
        reloadSubtitles(subtitleConfig) // rebuilds the source once, keeping position and play state
    }

    /** The audio dialog picked the attached file's track. */
    fun selectExternalAudio() {
        val video = _state.value.currentVideo ?: return
        externalAudio?.let { storeExternalAudio(video, it.copy(active = true)) }
    }

    /** Detaches the audio file: the video's own (remembered) audio returns. */
    fun removeExternalAudio() {
        val video = _state.value.currentVideo ?: return
        val old = externalAudio ?: return
        releaseUriPermission(old.uri)
        storeExternalAudio(video, null)
        pendingExternalSelect = false
        pendingAudioPref = loadAudioPref(video)
        _player.value?.let { exo ->
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        }
        reloadSubtitles(subtitleConfig)
    }

    // The file failed before playback got going: forget it and re-prepare with the video alone
    private fun dropExternalAudio(message: String) {
        val video = _state.value.currentVideo ?: return
        externalAudio?.let { releaseUriPermission(it.uri) }
        storeExternalAudio(video, null)
        extPending = false
        pendingExternalSelect = false
        pendingAudioPref = loadAudioPref(video)
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
        reloadSubtitles(subtitleConfig)
    }

    // ── Sleep timer ──────────────────────────────────────────────────

    /** Adds [ms] to the sleep timer (starting it if needed). It survives next/previous. */
    fun startSleepTimer(ms: Long) {
        _state.update { it.copy(sleepRemainingMs = it.sleepRemainingMs + ms) }
        sleepJob?.cancel()
        sleepJob = scope.launch {
            while (_state.value.sleepRemainingMs > 0) {
                delay(1000)
                _state.update { it.copy(sleepRemainingMs = (it.sleepRemainingMs - 1000).coerceAtLeast(0L)) }
            }
            _player.value?.pause()
            _events.emit(PlaybackEvent.SleepExpired)
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _state.update { it.copy(sleepRemainingMs = 0L) }
    }
}
