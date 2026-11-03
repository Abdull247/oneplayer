package com.player1.app.playback

import com.player1.app.model.RESUME_THRESHOLD_MS
import com.player1.app.repository.SettingsRepository
import com.player1.app.vault.VaultSessionRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What to do with a position reported during playback. */
enum class PositionDecision { SAVE, CLEAR }

/**
 * A video is only resumable when it is neither near its start nor near its end. An unknown
 * duration (<= 0) disables the near-end rule.
 */
fun decidePositionSave(positionMs: Long, durationMs: Long, thresholdMs: Long = RESUME_THRESHOLD_MS): PositionDecision {
    val isNearEnd = durationMs > 0 && positionMs >= (durationMs - thresholdMs)
    val isNearStart = positionMs < thresholdMs
    return if (isNearEnd || isNearStart) PositionDecision.CLEAR else PositionDecision.SAVE
}

/** Progress at or above which a video counts as watched. */
const val WATCHED_FRACTION = 0.95f

/** A watched video goes back to "in progress" when a saved position falls below this fraction. */
const val REWATCH_FRACTION = 0.9f

enum class WatchedChange { MARK, UNMARK, NONE }

/**
 * Watched-state transition for a position report. Playback reaching the end ([ended]) or >= 95% marks the video;
 * a saved position below 90% of a known duration unmarks an already watched one. Unknown duration never unmarks.
 */
fun decideWatchedChange(positionMs: Long, durationMs: Long, ended: Boolean, currentlyWatched: Boolean): WatchedChange {
    if (ended) return if (currentlyWatched) WatchedChange.NONE else WatchedChange.MARK
    if (durationMs <= 0) return WatchedChange.NONE
    val fraction = positionMs.toDouble() / durationMs.toDouble()
    return when {
        fraction >= WATCHED_FRACTION -> if (currentlyWatched) WatchedChange.NONE else WatchedChange.MARK
        fraction < REWATCH_FRACTION && currentlyWatched -> WatchedChange.UNMARK
        else -> WatchedChange.NONE
    }
}

/**
 * App-scoped owner of the "resume where you left off" data: stored positions, the last resumable
 * video id, and the set of positions that changed since the library list was last refreshed.
 * Used by the player controller and (through MainViewModel) by the library.
 */
class PlaybackPositionStore(private val settingsRepository: SettingsRepository) {

    // Position writes run on a single IO thread so a save followed by a clear can never be reordered.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val positionIo = Dispatchers.IO.limitedParallelism(1)
    private val ioScope = CoroutineScope(SupervisorJob() + positionIo)

    private val _lastResumableVideoId = MutableStateFlow<String?>(null)
    val lastResumableVideoId: StateFlow<String?> = _lastResumableVideoId.asStateFlow()

    // Ids whose stored position changed since the library list was last refreshed.
    // Maps id -> latest position (0 = cleared). Guarded by itself.
    private val positionsDirty = HashMap<String, Long>()

    private val _libraryPositionUpdates = MutableSharedFlow<Map<String, Long>>(extraBufferCapacity = 8)

    /** Emits the dirty positions drained by [syncLibraryPositions]; the library list applies them. */
    val libraryPositionUpdates: SharedFlow<Map<String, Long>> = _libraryPositionUpdates.asSharedFlow()

    // Ids whose watched state changed since the last sync (id -> watched). Guarded by itself.
    private val watchedDirty = HashMap<String, Boolean>()

    private val _libraryWatchedUpdates = MutableSharedFlow<Map<String, Boolean>>(extraBufferCapacity = 8)

    /** Emits the watched changes drained by [syncLibraryPositions]; the library list applies them. */
    val libraryWatchedUpdates: SharedFlow<Map<String, Boolean>> = _libraryWatchedUpdates.asSharedFlow()

    init {
        // Validate the last resumable video id on startup: it must be half watched
        ioScope.launch {
            val initialLastId = settingsRepository.getLastResumableVideoId()
            if (initialLastId != null && !VaultSessionRules.isLibraryVideoId(initialLastId)) {
                // A vault id (or a pre-index vault file name) must never survive as the resume shortcut
                settingsRepository.saveLastResumableVideoId(null)
            } else if (initialLastId != null) {
                val initialPos = settingsRepository.getLastPosition(initialLastId)
                if (initialPos != null && initialPos >= RESUME_THRESHOLD_MS) {
                    _lastResumableVideoId.compareAndSet(null, initialLastId)
                } else {
                    settingsRepository.saveLastResumableVideoId(null)
                }
            }
        }
    }

    fun setLastResumableVideoId(id: String) {
        if (NetworkIds.isNetworkId(id)) return
        if (!VaultSessionRules.shouldRecordResume(id)) return
        _lastResumableVideoId.value = id
        ioScope.launch {
            settingsRepository.saveLastResumableVideoId(id)
        }
    }

    fun clearLastResumableVideoId(videoId: String? = null) {
        if (videoId == null || _lastResumableVideoId.value == videoId) {
            _lastResumableVideoId.value = null
        }
        ioScope.launch {
            if (videoId != null) {
                settingsRepository.clearLastPosition(videoId)
            }
            if (videoId == null || settingsRepository.getLastResumableVideoId() == videoId) {
                settingsRepository.saveLastResumableVideoId(null)
            }
        }
    }

    fun setLastResumableVideo(videoId: String, positionMs: Long, totalDurationMs: Long) {
        if (NetworkIds.isNetworkId(videoId)) return
        val decision = decidePositionSave(positionMs, totalDurationMs)
        // Before the position is cleared (near the end); a rewatch only unmarks through a saved position
        applyWatchedDecision(videoId, positionMs, totalDurationMs, ended = false, allowUnmark = decision == PositionDecision.SAVE)
        when (decision) {
            PositionDecision.CLEAR -> {
                clearLastPosition(videoId)
                clearLastResumableVideoId(videoId)
            }
            PositionDecision.SAVE -> {
                if (!VaultSessionRules.shouldRecordResume(videoId)) {
                    // Vault videos keep their position in the private vault index only
                    saveLastPosition(videoId, positionMs)
                    return
                }
                val idChanged = _lastResumableVideoId.value != videoId
                _lastResumableVideoId.value = videoId
                saveLastPosition(videoId, positionMs)
                if (idChanged) {
                    ioScope.launch {
                        settingsRepository.saveLastResumableVideoId(videoId)
                    }
                }
            }
        }
    }

    /** Playback reached the end. Call before the position is cleared. */
    fun markWatchedOnEnd(videoId: String) {
        applyWatchedDecision(videoId, 0L, 0L, ended = true, allowUnmark = false)
    }

    private fun applyWatchedDecision(videoId: String, positionMs: Long, durationMs: Long, ended: Boolean, allowUnmark: Boolean) {
        if (NetworkIds.isNetworkId(videoId)) return
        // Same single IO thread as the position writes, so it stays ordered with them
        ioScope.launch {
            val change = decideWatchedChange(positionMs, durationMs, ended, settingsRepository.isWatched(videoId))
            when {
                change == WatchedChange.MARK -> setWatched(videoId, true)
                change == WatchedChange.UNMARK && allowUnmark -> setWatched(videoId, false)
            }
        }
    }

    private fun setWatched(videoId: String, watched: Boolean) {
        settingsRepository.setWatched(videoId, watched)
        synchronized(watchedDirty) { watchedDirty[videoId] = watched }
    }

    fun saveLastPosition(videoId: String, positionMs: Long) {
        if (NetworkIds.isNetworkId(videoId)) return
        synchronized(positionsDirty) { positionsDirty[videoId] = positionMs }
        ioScope.launch {
            settingsRepository.saveLastPosition(videoId, positionMs)
        }
    }

    fun clearLastPosition(videoId: String) {
        if (NetworkIds.isNetworkId(videoId)) return
        synchronized(positionsDirty) { positionsDirty[videoId] = 0L }
        if (_lastResumableVideoId.value == videoId) {
            _lastResumableVideoId.value = null
            ioScope.launch {
                settingsRepository.saveLastResumableVideoId(null)
            }
        }
        ioScope.launch {
            settingsRepository.clearLastPosition(videoId)
        }
    }

    /**
     * A moved video got a new library id: its position, watched flag and resume shortcut follow it. Blocking prefs work;
     * the library list picks the new id up at its next scan.
     */
    fun migrateVideoId(oldId: String, newId: String) {
        if (oldId == newId || NetworkIds.isNetworkId(oldId) || NetworkIds.isNetworkId(newId)) return
        if (!VaultSessionRules.isLibraryVideoId(oldId) || !VaultSessionRules.isLibraryVideoId(newId)) return
        settingsRepository.migrateVideoData(oldId, newId)
        _lastResumableVideoId.compareAndSet(oldId, newId)
    }

    /**
     * Publishes the positions saved during playback so the library list can show watch progress.
     * Called when playback ends or switches video, so the list is re-emitted once rather than on every save.
     */
    fun syncLibraryPositions() {
        // Positions and watched changes are written on the IO thread; draining there keeps them behind any pending
        // write or decision, so a library rescan triggered by the emission already sees the stored values
        ioScope.launch {
            val watched = synchronized(watchedDirty) {
                if (watchedDirty.isEmpty()) null else HashMap(watchedDirty).also { watchedDirty.clear() }
            }
            val dirty = synchronized(positionsDirty) {
                if (positionsDirty.isEmpty()) null else HashMap(positionsDirty).also { positionsDirty.clear() }
            }
            if (dirty != null) _libraryPositionUpdates.tryEmit(dirty)
            if (watched != null) _libraryWatchedUpdates.tryEmit(watched)
        }
    }
}
