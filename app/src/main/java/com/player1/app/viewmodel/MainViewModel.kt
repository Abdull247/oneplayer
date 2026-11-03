package com.player1.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.player1.app.MainApplication
import com.player1.app.model.*
import com.player1.app.permissions.AllFilesAccess
import com.player1.app.permissions.MediaPermissionState
import com.player1.app.permissions.MediaPermissions
import com.player1.app.playback.NetworkIds
import com.player1.app.playback.addRecentLink
import com.player1.app.playback.mimeForIntentType
import com.player1.app.playback.titleForStream
import com.player1.app.transfer.CancelToken
import com.player1.app.transfer.DestinationCheck
import com.player1.app.transfer.FileOp
import com.player1.app.transfer.FolderTransfer
import com.player1.app.transfer.LibraryTransferState
import com.player1.app.transfer.LibraryTransferText
import com.player1.app.transfer.TransferDestination
import com.player1.app.transfer.TransferItem
import com.player1.app.transfer.TransferRules
import com.player1.app.vault.LegacyVaultMigration
import com.player1.app.vault.SharedPreferencesVaultPrefs
import com.player1.app.vault.LockCandidate
import com.player1.app.vault.SpacePolicy
import com.player1.app.vault.TransferKind
import com.player1.app.vault.TransferMode
import com.player1.app.vault.VaultTransferService
import com.player1.app.vault.VaultTransferState
import com.player1.app.vault.VaultIds
import com.player1.app.vault.VaultLocation
import com.player1.app.vault.VaultSessionRules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.io.File
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.app.RecoverableSecurityException
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

private const val VAULT_DIR = "hidden_vault"

/** Settings changes are saved this long after the last one (slider drags). */
private const val SETTINGS_SAVE_DELAY_MS = 300L


class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MainApplication
    private val settingsRepository = app.settingsRepository
    private val videoScanner = app.videoScanner
    private val vaultStore = app.vaultStore
    private val libraryTransferEngine = app.libraryTransferEngine
    // Completed once the vault index is loaded, migrated and settled; vault scans wait for it
    private val vaultReady = CompletableDeferred<Unit>()

    // Settings States
    private val _appSettings = MutableStateFlow(settingsRepository.loadAppSettings())
    val appSettings: StateFlow<AppSettings> = _appSettings.asStateFlow()
    private val _playerSettings = MutableStateFlow(settingsRepository.loadPlayerSettings())
    val playerSettings: StateFlow<PlayerSettings> = _playerSettings.asStateFlow()
    private val _subtitleSettings = MutableStateFlow(settingsRepository.loadSubtitleSettings())
    val subtitleSettings: StateFlow<SubtitleSettings> = _subtitleSettings.asStateFlow()
    private val positionStore = app.playbackPositionStore
    val lastResumableVideoId: StateFlow<String?> = positionStore.lastResumableVideoId

    // Storage permission state, driven by MainActivity (request results and ON_RESUME re-checks)
    private val _mediaPermission = MutableStateFlow(
        if (MediaPermissions.isGranted(application)) MediaPermissionState.GRANTED else MediaPermissionState.DENIED
    )
    val mediaPermission: StateFlow<MediaPermissionState> = _mediaPermission.asStateFlow()

    /** Records the permission state; the library is rescanned when access becomes granted. */
    fun setMediaPermission(state: MediaPermissionState) {
        val previous = _mediaPermission.value
        _mediaPermission.value = state
        if (state == MediaPermissionState.GRANTED && previous != MediaPermissionState.GRANTED) scanVideos()
    }

    // Consent requests (system delete dialogs) and one-shot user messages. Buffered channels so events
    // are not dropped while the activity is not STARTED.
    private val _deleteRequests = Channel<android.content.IntentSender>(Channel.BUFFERED)
    val deleteRequests: Flow<android.content.IntentSender> = _deleteRequests.receiveAsFlow()
    private val _uiMessages = Channel<String>(Channel.BUFFERED)
    val uiMessages: Flow<String> = _uiMessages.receiveAsFlow()

    fun clearLastResumableVideoId(videoId: String? = null) = positionStore.clearLastResumableVideoId(videoId)

    fun setLastResumableVideo(videoId: String, positionMs: Long, totalDurationMs: Long) =
        positionStore.setLastResumableVideo(videoId, positionMs, totalDurationMs)

    fun isGestureHintShown(): Boolean = settingsRepository.isGestureHintShown()

    fun markGestureHintShown() = settingsRepository.setGestureHintShown()

    fun getVideoSubtitleConfig(videoId: String): VideoSubtitleConfig {
        return settingsRepository.getVideoSubtitleConfig(videoId)
    }

    fun saveVideoSubtitleConfig(videoId: String, config: VideoSubtitleConfig) {
        settingsRepository.saveVideoSubtitleConfig(videoId, config)
    }

    // Transient item opened from a link or another app. Not in any library list; the player resolves its id here.
    private val _transientVideo = MutableStateFlow<VideoItem?>(null)
    val transientVideo: StateFlow<VideoItem?> = _transientVideo.asStateFlow()
    // Ids the UI must open in the player (from a VIEW intent or the Open URL dialog)
    private val _openRequests = Channel<String>(Channel.CONFLATED)
    val openRequests: Flow<String> = _openRequests.receiveAsFlow()

    // Re-tap of the active bottom tab (the route). No replay and no buffering beyond one: a recreated screen never sees an old tap.
    private val _tabReselects = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val tabReselects: SharedFlow<String> = _tabReselects.asSharedFlow()
    fun onTabReselected(route: String) { _tabReselects.tryEmit(route) }

    /** Registers [uri] (a validated link or an incoming content/file Uri string) as the transient item and asks the UI to play it. */
    fun openStream(uri: String, mimeType: String? = null, title: String? = null) {
        val clean = uri.trim()
        val item = VideoItem(
            id = NetworkIds.idFor(clean),
            title = title ?: titleForStream(clean),
            path = clean,
            extension = "",
            durationMs = 0L,
            sizeBytes = 0L,
            dateAdded = java.util.Date(),
            isNetwork = true,
            mimeType = mimeForIntentType(mimeType)
        )
        _transientVideo.value = item
        _openRequests.trySend(item.id)
    }

    private val _recentLinks = MutableStateFlow(settingsRepository.getRecentLinks())
    val recentLinks: StateFlow<List<String>> = _recentLinks.asStateFlow()

    /** Remembers a played link without its query string, fragment or credentials. */
    fun rememberLink(url: String) {
        val updated = addRecentLink(_recentLinks.value, url)
        _recentLinks.value = updated
        settingsRepository.saveRecentLinks(updated)
    }

    fun clearRecentLinks() {
        _recentLinks.value = emptyList()
        settingsRepository.saveRecentLinks(emptyList())
    }

    /** Bumped by "Clear thumbnail cache": visible cards key their thumbnail load on it and regenerate with a new frame. */
    private val _thumbnailEpoch = MutableStateFlow(settingsRepository.getThumbnailEpoch())
    val thumbnailEpoch: StateFlow<Int> = _thumbnailEpoch.asStateFlow()

    // Library UI States loaded from repo
    private val _viewMode = MutableStateFlow(enumOrDefault(settingsRepository.getViewMode(LibraryViewMode.GRID.name), LibraryViewMode.GRID))
    val viewMode: StateFlow<LibraryViewMode> = _viewMode.asStateFlow()
    private val _sortMode = MutableStateFlow(enumOrDefault(settingsRepository.getSortMode(DEFAULT_SORT_MODE.name), DEFAULT_SORT_MODE))
    val sortMode: StateFlow<LibrarySortMode> = _sortMode.asStateFlow()
    private val _sortDirection = MutableStateFlow(enumOrDefault(settingsRepository.getSortDirection(DEFAULT_SORT_DIRECTION.name), DEFAULT_SORT_DIRECTION))
    val sortDirection: StateFlow<SortDirection> = _sortDirection.asStateFlow()
    private val _libraryTab = MutableStateFlow(libraryTabFromName(settingsRepository.getLibraryTab(LibraryTab.ALL_VIDEOS.name)))
    val libraryTab: StateFlow<LibraryTab> = _libraryTab.asStateFlow()
    private val _showHidden = MutableStateFlow(settingsRepository.getShowHidden(false))
    val showHidden: StateFlow<Boolean> = _showHidden.asStateFlow()

    fun setViewMode(mode: LibraryViewMode) {
        _viewMode.value = mode
        settingsRepository.saveViewMode(mode.name)
    }

    fun setSortMode(mode: LibrarySortMode) {
        _sortMode.value = mode
        settingsRepository.saveSortMode(mode.name)
    }

    fun setSortDirection(dir: SortDirection) {
        _sortDirection.value = dir
        settingsRepository.saveSortDirection(dir.name)
    }

    fun setLibraryTab(tab: LibraryTab) {
        _libraryTab.value = tab
        settingsRepository.saveLibraryTab(tab.name)
    }

    fun setShowHidden(show: Boolean) {
        _showHidden.value = show
        settingsRepository.saveShowHidden(show)
    }

    // Excluded folders: hidden from every library list (never deleted); applied in filteredVideos
    private val _excludedFolders = MutableStateFlow(settingsRepository.getExcludedFolders())
    val excludedFolders: StateFlow<Set<String>> = _excludedFolders.asStateFlow()

    fun setFolderExcluded(folder: String, excluded: Boolean) {
        val path = normalizeFolderPath(folder)
        if (path.isEmpty()) return
        val updated = if (excluded) _excludedFolders.value + path else _excludedFolders.value - path
        saveExcluded(updated)
    }

    fun clearExcludedFolders() = saveExcluded(emptySet())

    private fun saveExcluded(updated: Set<String>) {
        _excludedFolders.value = updated
        settingsRepository.saveExcludedFolders(updated)
        // Lists filter reactively; only the play-next queue must drop videos that just became excluded
        app.playbackHolder.playQueue.retain(_allVideos.value.filter { !isInExcludedFolder(it.path, updated) })
    }

    // Selection States
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()
    private val _selectedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedVideoIds: StateFlow<Set<String>> = _selectedVideoIds.asStateFlow()

    // Vault session: true from a successful PIN/answer until the activity stops or the user leaves the vault
    // (any route other than the vault and the player). Vault videos are only loaded while it is active.
    private val _vaultAuthenticated = MutableStateFlow(false)
    val vaultAuthenticated: StateFlow<Boolean> = _vaultAuthenticated.asStateFlow()

    // In-screen search: one shared bar, applied by whichever screen is showing
    private val _isSearchOpen = MutableStateFlow(false)
    val isSearchOpen: StateFlow<Boolean> = _isSearchOpen.asStateFlow()
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun openSearch() {
        _isSearchOpen.value = true
    }

    /** Closes the search bar and restores the full list. */
    fun closeSearch() {
        _isSearchOpen.value = false
        _searchQuery.value = ""
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** The PIN (or the security answer) was accepted: opens the session and loads the vault list. */
    fun startVaultSession() {
        if (_vaultAuthenticated.value) return
        _vaultAuthenticated.value = true
        scanVaultVideos()
    }

    /** Ends the session: the list is dropped, selection cleared and cached images released. Idempotent. */
    fun endVaultSession() {
        if (!_vaultAuthenticated.value && _vaultVideos.value.isEmpty()) return
        _vaultAuthenticated.value = false
        _vaultVideos.value = emptyList()
        vaultSelectionScope.value = emptyList()
        if (_selectedVideoIds.value.any { VaultIds.isVaultId(it) }) clearSelection()
        coil.Coil.imageLoader(getApplication<Application>()).memoryCache?.clear()
    }

    fun enterSelectionMode() {
        _isSelectionMode.value = true
    }

    private val _vaultVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val vaultVideos: StateFlow<List<VideoItem>> = _vaultVideos.asStateFlow()

    // Raw Videos List
    private val _allVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val allVideos: StateFlow<List<VideoItem>> = _allVideos.asStateFlow()

    // Folders of the scan (including excluded ones) for the exclusion picker
    val libraryFolderList: StateFlow<List<FolderEntry>> = combine(_allVideos, _excludedFolders, _showHidden) { videos, excluded, hidden ->
        libraryFolders(applyLibraryFilters(videos, hidden, emptySet()), excluded)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // The resume shortcut target, unless that video sits in an excluded folder
    val resumeVideoId: StateFlow<String?> = combine(lastResumableVideoId, _allVideos, _excludedFolders) { id, videos, excluded ->
        val video = if (id == null) null else videos.firstOrNull { it.id == id }
        if (video != null && isInExcludedFolder(video.path, excluded)) null else id
    }.stateIn(viewModelScope, SharingStarted.Eagerly, lastResumableVideoId.value)

    fun refreshLibrary(onComplete: () -> Unit) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val startTime = System.currentTimeMillis()
            val job1 = scanVideos()
            val job2 = scanVaultVideos()
            job1.join()
            job2.join()
            val elapsed = System.currentTimeMillis() - startTime
            if (elapsed < 1200L) {
                kotlinx.coroutines.delay(1200L - elapsed)
            }
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                onComplete()
            }
        }
    }

    /** Settings "Refresh library": rescans, then reports how many videos the library now shows. */
    fun refreshLibraryReportingCount(onComplete: () -> Unit) {
        refreshLibrary {
            val count = applyLibraryFilters(_allVideos.value, _showHidden.value, _excludedFolders.value).size
            postMessage(if (count == 1) "Found 1 video" else "Found $count videos")
            onComplete()
        }
    }

    /**
     * Deletes the cached library thumbnails and bumps the persisted refresh epoch, so the next ones use a different
     * frame; visible cards reload at once through [thumbnailEpoch]. Vault thumbnails live elsewhere and are kept.
     */
    fun clearThumbnailCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val epoch = settingsRepository.bumpThumbnailEpoch()
            app.thumbnailGenerator.clearLibraryThumbnails()
            coil.Coil.imageLoader(getApplication<Application>()).memoryCache?.clear()
            _thumbnailEpoch.value = epoch
            postMessage("Thumbnail cache cleared")
        }
    }

    fun scanVaultVideos(): kotlinx.coroutines.Job {
        return viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            vaultReady.await()
            // Nothing vault-related is held for display while the vault is locked
            if (!_vaultAuthenticated.value) {
                _vaultVideos.value = emptyList()
                askedForListing = false
                return@launch
            }
            ensureVaultDir()
            val accessMissing = !vaultAccessGranted()

            val watched = settingsRepository.loadWatchedIds()
            val list =vaultStore.entries().mapNotNull { entry ->
                val file = vaultStore.fileFor(entry)
                // Without access a shared file cannot be seen: keep the entry listed rather than silently dropping it
                if (!file.isFile && !(accessMissing && entry.location == VaultLocation.SHARED)) return@mapNotNull null
                val videoId = VaultIds.toVideoId(entry.id)
                VideoItem(
                    id = videoId,
                    isWatched = videoId in watched,
                    lastPositionMs = entry.positionMs,
                    title = entry.displayName.substringBeforeLast('.', entry.displayName),
                    path = file.absolutePath,
                    extension = entry.displayName.substringAfterLast('.', ""),
                    durationMs = entry.durationMs,
                    sizeBytes = entry.sizeBytes,
                    dateAdded = java.util.Date(entry.dateAdded),
                    width = if (entry.width > 0) entry.width else null,
                    height = if (entry.height > 0) entry.height else null,
                    isLocked = true
                )
            }
            // The session may have ended while the index was read
            _vaultVideos.value = if (_vaultAuthenticated.value) list else emptyList()
            if (!accessMissing) askedForListing = false
            else if (!askedForListing && vaultStore.entries().any { it.location == VaultLocation.SHARED }) {
                askedForListing = true
                vaultAccessMissing()
            }
        }
    }

    // Scans in flight and when the last one ended (automatic refresh waits for / spaces itself by these)
    private val activeScans = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var lastScanDoneMs = Long.MIN_VALUE
    private var autoRefreshJob: kotlinx.coroutines.Job? = null

    fun scanVideos(): kotlinx.coroutines.Job {
        activeScans.incrementAndGet()
        return viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                scanVideosNow()
            } finally {
                lastScanDoneMs = android.os.SystemClock.elapsedRealtime()
                activeScans.decrementAndGet()
            }
        }
    }

    /**
     * Debounced, coalesced rescan for app resume and MediaStore changes (main thread). Waits while a scan or a
     * transfer runs (those end with their own rescan) and does nothing without media access.
     */
    fun requestAutoRefresh() {
        autoRefreshJob?.cancel()
        autoRefreshJob = viewModelScope.launch {
            kotlinx.coroutines.delay(AUTO_REFRESH_DEBOUNCE_MS)
            var checks = 0
            while (true) {
                val busy = activeScans.get() > 0 || app.vaultTransferEngine.isRunning ||
                    app.vaultTransfers.state.value is VaultTransferState.Running ||
                    _libraryTransfer.value !is LibraryTransferState.Idle
                val sinceLast = if (lastScanDoneMs == Long.MIN_VALUE) Long.MAX_VALUE
                else android.os.SystemClock.elapsedRealtime() - lastScanDoneMs
                when (decideAutoRefresh(_mediaPermission.value == MediaPermissionState.GRANTED, busy, sinceLast)) {
                    AutoRefreshDecision.RUN -> { scanVideos(); return@launch }
                    AutoRefreshDecision.SKIP -> return@launch
                    AutoRefreshDecision.WAIT -> if (++checks > AUTO_REFRESH_MAX_BUSY_CHECKS) return@launch
                }
                kotlinx.coroutines.delay(AUTO_REFRESH_DEBOUNCE_MS)
            }
        }
    }

    private suspend fun scanVideosNow() {
        run {
            val scanned = videoScanner.scanVideos()

            val lastPositions = settingsRepository.loadLastPositions()

            val watched = settingsRepository.loadWatchedIds()

            // Durations already resolved by an earlier scan are kept (the retriever pass runs only for new files)
            val knownDurations = _allVideos.value.filter { it.durationMs > 0 }.associate { it.id to it.durationMs }
            val videos = scanned.map { video ->
                video.copy(
                    lastPositionMs = lastPositions[video.id] ?: 0L,
                    isWatched = video.id in watched,
                    durationMs = if (video.durationMs > 0) video.durationMs else knownDurations[video.id] ?: video.durationMs
                )
            }

            _allVideos.value = videos
            // A position synced while the scan ran went to the old list: re-apply the stored ones to the new list
            // (an id absent from the stored map means no saved position)
            settingsRepository.loadLastPositions().let { fresh ->
                _allVideos.update { list -> list.withPositions(list.associate { it.id to (fresh[it.id] ?: 0L) }) ?: list }
            }
            settingsRepository.loadWatchedIds().let { freshWatched ->
                _allVideos.update { list ->
                    if (list.all { (it.id in freshWatched) == it.isWatched }) list
                    else list.map { v -> (v.id in freshWatched).let { w -> if (w == v.isWatched) v else v.copy(isWatched = w) } }
                }
            }
            // Queued videos that were deleted, locked or renamed follow the library
            app.playbackHolder.playQueue.retain(videos.filter { !isInExcludedFolder(it.path, _excludedFolders.value) })

            // Resolve duration fallback in the background (bounded parallelism, throttled emission)
            val missingDurations = videos.filter { it.durationMs <= 0 }
            if (missingDurations.isNotEmpty()) {
                val resolved = java.util.concurrent.ConcurrentHashMap<String, Long>()
                var lastEmitMs = 0L
                fun flush() {
                    val snapshot = HashMap(resolved)
                    if (snapshot.isEmpty()) return
                    _allVideos.update { current ->
                        current.map { v ->
                            val d = snapshot[v.id]
                            if (d != null && d != v.durationMs) v.copy(durationMs = d) else v
                        }
                    }
                }
                @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                val dispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(2)
                try {
                    kotlinx.coroutines.coroutineScope {
                        missingDurations.map { video ->
                            async(dispatcher) {
                                val duration = readDurationMs(video.path)
                                if (duration > 0) {
                                    resolved[video.id] = duration
                                    val emit = synchronized(resolved) {
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - lastEmitMs >= 500L) { lastEmitMs = now; true } else false
                                    }
                                    if (emit) flush()
                                }
                            }
                        }.awaitAll()
                    }
                } finally {
                    flush()
                }
            }
        }
    }

    private fun readDurationMs(path: String): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            android.util.Log.w("MainViewModel", "Operation failed: ${t.javaClass.simpleName}")
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {}
        }
    }

    // Combined filtered video list
    val filteredVideos: StateFlow<List<VideoItem>> = combine(
        _allVideos,
        sortMode,
        sortDirection,
        showHidden,
        _excludedFolders
    ) { videos, sort, direction, hidden, excluded ->
        // Hide hidden files if not enabled, and anything inside an excluded folder
        var list = applyLibraryFilters(videos, hidden, excluded)

        // Apply Sort
        list = when (sort) {
            LibrarySortMode.DATE -> {
                if (direction == SortDirection.DESCENDING) list.sortedByDescending { it.dateAdded }
                else list.sortedBy { it.dateAdded }
            }
            LibrarySortMode.SIZE -> {
                if (direction == SortDirection.DESCENDING) list.sortedByDescending { it.sizeBytes }
                else list.sortedBy { it.sizeBytes }
            }
            LibrarySortMode.NAME -> {
                val comp = { a: VideoItem, b: VideoItem -> naturalCompare(a.title, b.title) }
                if (direction == SortDirection.DESCENDING) list.sortedWith { a, b -> comp(b, a) }
                else list.sortedWith { a, b -> comp(a, b) }
            }
            LibrarySortMode.TYPE -> {
                if (direction == SortDirection.DESCENDING) list.sortedByDescending { it.extension }
                else list.sortedBy { it.extension }
            }
        }

        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Library list after the search query (title contains). filteredVideos stays unsearched: the player uses it
    // as its next/previous playlist. Filtering runs off the main thread.
    val searchedVideos: StateFlow<List<VideoItem>> = combine(filteredVideos, _searchQuery) { videos, query ->
        filterByQuery(videos, query) { it.title }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchedVaultVideos: StateFlow<List<VideoItem>> = combine(_vaultVideos, _searchQuery) { videos, query ->
        filterByQuery(videos, query) { it.title }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ── Selection Actions ────────────────────────────────────────────

    fun toggleSelection(id: String) {
        val current = selectedVideoIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
            if (current.isEmpty()) {
                _isSelectionMode.value = false
            }
        } else {
            current.add(id)
        }
        _selectedVideoIds.value = current
    }

    fun clearSelection() {
        _isSelectionMode.value = false
        _selectedVideoIds.value = emptySet()
        _folderSelection.value = false
        _selectedFolderPaths.value = emptySet()
    }

    // ── Folder selection (Folders and All folders lists): the folders themselves are selected, not their videos ──

    private val _folderSelection = MutableStateFlow(false)
    /** True while folder cards are being selected; [isSelectionMode] is true then too, so the selection bar shows. */
    val isFolderSelection: StateFlow<Boolean> = _folderSelection.asStateFlow()
    private val _selectedFolderPaths = MutableStateFlow<Set<String>>(emptySet())
    val selectedFolderPaths: StateFlow<Set<String>> = _selectedFolderPaths.asStateFlow()
    private val folderSelectionScope = MutableStateFlow<List<String>>(emptyList())

    /** Long-press on a folder card: starts folder selection with that folder. */
    fun enterFolderSelection(path: String) {
        _selectedVideoIds.value = emptySet()
        _selectedFolderPaths.value = setOf(path)
        _folderSelection.value = true
        _isSelectionMode.value = true
    }

    fun toggleFolderSelection(path: String) {
        val current = _selectedFolderPaths.value.toMutableSet()
        if (!current.remove(path)) current.add(path)
        if (current.isEmpty()) clearSelection() else _selectedFolderPaths.value = current
    }

    /** The folder cards visible now; a search that hides a selected folder drops it from the selection. */
    fun setFolderSelectionScope(visiblePaths: List<String>) {
        folderSelectionScope.value = visiblePaths
        if (!_folderSelection.value) return
        val selected = _selectedFolderPaths.value
        val trimmed = trimSelection(selected, visiblePaths)
        if (trimmed.size != selected.size) {
            _selectedFolderPaths.value = trimmed
            if (trimmed.isEmpty()) clearSelection()
        }
    }

    fun selectAllFolders() {
        val scope = folderSelectionScope.value.toSet()
        _selectedFolderPaths.value = if (scope.isNotEmpty() && _selectedFolderPaths.value.containsAll(scope)) emptySet() else scope
    }

    // Ids currently visible on each screen; Select All only ever targets these.
    private val librarySelectionScope = MutableStateFlow<List<String>>(emptyList())
    private val vaultSelectionScope = MutableStateFlow<List<String>>(emptyList())

    fun setSelectionScope(isVault: Boolean, visibleIds: List<String>) {
        (if (isVault) vaultSelectionScope else librarySelectionScope).value = visibleIds
        // A search or list change hides items: they leave the selection too
        val selected = _selectedVideoIds.value
        val trimmed = trimSelection(selected, visibleIds)
        if (trimmed.size != selected.size) {
            _selectedVideoIds.value = trimmed
            if (trimmed.isEmpty()) _isSelectionMode.value = false
        }
    }

    /** Id of the video the player is on (it may still be playing in the background), or null. */
    fun currentPlayingId(): String? = app.playbackHolder.peek()?.state?.value?.currentVideo?.id

    fun selectAll(isVault: Boolean) {
        val scope = (if (isVault) vaultSelectionScope else librarySelectionScope).value.toSet()
        if (scope.isNotEmpty() && selectedVideoIds.value.containsAll(scope)) {
            _selectedVideoIds.value = emptySet()
        } else {
            _selectedVideoIds.value = scope
        }
    }

    // ── Settings Updates ─────────────────────────────────────────────

    // Slider drags change these many times a second: the state updates at once, the save waits for the last value
    private val appSettingsSaver = DebouncedSaver(viewModelScope, SETTINGS_SAVE_DELAY_MS) { s: AppSettings -> settingsRepository.saveAppSettings(s) }
    private val playerSettingsSaver = DebouncedSaver(viewModelScope, SETTINGS_SAVE_DELAY_MS) { s: PlayerSettings -> settingsRepository.savePlayerSettings(s) }
    private val subtitleSettingsSaver = DebouncedSaver(viewModelScope, SETTINGS_SAVE_DELAY_MS) { s: SubtitleSettings -> settingsRepository.saveSubtitleSettings(s) }

    fun updateAppSettings(updater: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val updated = updater(appSettings.value)
            if (updated == appSettings.value) return@launch
            _appSettings.value = updated
            appSettingsSaver.submit(updated)
        }
    }

    fun updatePlayerSettings(updater: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch {
            val updated = updater(playerSettings.value)
            if (updated == playerSettings.value) return@launch
            _playerSettings.value = updated
            playerSettingsSaver.submit(updated)
        }
    }

    fun updateSubtitleSettings(updater: (SubtitleSettings) -> SubtitleSettings) {
        viewModelScope.launch {
            val updated = updater(subtitleSettings.value)
            if (updated == subtitleSettings.value) return@launch
            _subtitleSettings.value = updated
            subtitleSettingsSaver.submit(updated)
        }
    }

    // ── Last Position Updates ────────────────────────────────────────

    fun saveLastPosition(videoId: String, positionMs: Long) = positionStore.saveLastPosition(videoId, positionMs)

    fun clearLastPosition(videoId: String) = positionStore.clearLastPosition(videoId)

    /** Pushes the positions saved during playback into the library list (watch-progress bars). */
    fun syncLibraryPositions() = positionStore.syncLibraryPositions()

    private fun applyLibraryPositions(dirty: Map<String, Long>) {
        // Atomic updates: the duration back-fill of a scan writes the same lists and must not undo a position
        _allVideos.update { it.withPositions(dirty) ?: it }
        _vaultVideos.update { it.withPositions(dirty) ?: it }
    }

    private fun applyLibraryWatched(changes: Map<String, Boolean>) {
        fun List<VideoItem>.withWatched(): List<VideoItem>? {
            if (none { changes[it.id].let { w -> w != null && w != it.isWatched } }) return null
            return map { v -> changes[v.id]?.takeIf { it != v.isWatched }?.let { v.copy(isWatched = it) } ?: v }
        }
        _allVideos.update { it.withWatched() ?: it }
        _vaultVideos.update { it.withWatched() ?: it }
    }

    // ── Vault Actions ────────────────────────────────────────────────

    private class DeleteItem(val uri: Uri, val path: String)

    // A library delete that is waiting for the user's answer to a system consent dialog.
    // senders is null on API 30+ (one batched request); on API 29 it holds one sender per item, in order.
    private class PendingConsent(
        val items: MutableList<DeleteItem>,
        val senders: ArrayDeque<IntentSender>?,
        var ok: Int,
        var failed: Int,
        // Set by a move: runs instead of the "deleted" message once the originals have been dealt with
        val onDone: ((ok: Int, failed: Int) -> Unit)? = null
    )

    private sealed class DeleteOutcome {
        object Deleted : DeleteOutcome()
        object Failed : DeleteOutcome()
        class NeedsConsent(val sender: IntentSender?) : DeleteOutcome()
    }

    @Volatile
    private var pendingConsent: PendingConsent? = null

    // A rename waiting for the user's write-access consent (API 29+ for files this app does not own)
    private class PendingRename(val uri: Uri, val newName: String)

    @Volatile
    private var pendingRename: PendingRename? = null

    private fun postMessage(message: String) {
        _uiMessages.trySend(message)
    }

    private fun ensureVaultDir(): File {
        val vaultDir = File(getApplication<Application>().filesDir, VAULT_DIR)
        if (!vaultDir.exists()) vaultDir.mkdirs()
        val nomedia = File(vaultDir, ".nomedia")
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile()
            } catch (_: Exception) {}
        }
        return vaultDir
    }

    /** Removes the thumbnail, subtitle and sync-temp files of a vault video that left the vault. */
    private fun clearVaultCaches(videoId: String) {
        val cache = getApplication<Application>().cacheDir
        app.thumbnailGenerator.deleteVaultThumbnail(videoId)
        File(File(cache, "video_subtitles"), videoId).deleteRecursively()
        cache.listFiles { f -> f.name.startsWith("temp_sync_${videoId}_") }?.forEach { it.delete() }
    }

    /** Deletes one MediaStore item. Reports when the user's consent is needed instead of failing silently. */
    private fun tryDelete(uri: Uri, path: String): DeleteOutcome {
        val resolver = getApplication<Application>().contentResolver
        return try {
            if (resolver.delete(uri, null, null) > 0) {
                DeleteOutcome.Deleted
            } else {
                val file = File(path)
                if (!file.exists() || file.delete()) DeleteOutcome.Deleted else DeleteOutcome.Failed
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                DeleteOutcome.NeedsConsent(null)
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                DeleteOutcome.NeedsConsent(e.userAction.actionIntent.intentSender)
            } else {
                DeleteOutcome.Failed
            }
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "Operation failed: ${e.javaClass.simpleName}")
            DeleteOutcome.Failed
        }
    }

    private fun finishOp(ok: Int, failed: Int, onDone: ((Int, Int) -> Unit)? = null) {
        if (onDone != null) {
            onDone(ok, failed)
            return
        }
        scanVideos()
        scanVaultVideos()
        postMessage(
            when {
                ok > 0 && failed == 0 -> "$ok video(s) deleted"
                ok > 0 -> "$ok deleted, $failed not deleted"
                else -> "No videos were deleted"
            }
        )
    }

    /** Deletes library items, asking for consent where Android requires it. */
    private suspend fun processDeletes(items: List<DeleteItem>, initialFailed: Int, onDone: ((Int, Int) -> Unit)? = null) {
        var ok = 0
        var failed = initialFailed
        val needConsent = mutableListOf<DeleteItem>()
        val senders = ArrayDeque<IntentSender>()
        items.forEach { item ->
            when (val outcome = tryDelete(item.uri, item.path)) {
                DeleteOutcome.Deleted -> ok++
                DeleteOutcome.Failed -> failed++
                is DeleteOutcome.NeedsConsent -> {
                    needConsent.add(item)
                    outcome.sender?.let { senders.add(it) }
                }
            }
        }
        if (needConsent.isEmpty()) {
            finishOp(ok, failed, onDone)
            return
        }

        val resolver = getApplication<Application>().contentResolver
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val request = MediaStore.createDeleteRequest(resolver, needConsent.map { it.uri })
                pendingConsent = PendingConsent(needConsent, null, ok, failed, onDone)
                _deleteRequests.trySend(request.intentSender)
            } else if (senders.size == needConsent.size) {
                pendingConsent = PendingConsent(needConsent, senders, ok, failed, onDone)
                _deleteRequests.trySend(senders.first())
            } else {
                throw IllegalStateException("No consent request available")
            }
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "Operation failed: ${e.javaClass.simpleName}")
            pendingConsent = null
            finishOp(ok, failed + needConsent.size, onDone)
        }
    }

    /** Called by the activity with the outcome of the system consent dialog (approved or cancelled). */
    fun onConsentResult(approved: Boolean) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val rename = pendingRename
            if (rename != null) {
                // The consent was for a rename (write access), not a delete
                pendingRename = null
                if (!approved) {
                    postMessage("Rename cancelled")
                    return@launch
                }
                val ok = try {
                    updateDisplayName(rename.uri, rename.newName)
                } catch (e: Exception) {
                    android.util.Log.w("MainViewModel", "Operation failed: ${e.javaClass.simpleName}")
                    false
                }
                finishRename(ok)
                return@launch
            }
            val pending = pendingConsent
            if (pending == null) {
                scanVideos()
                scanVaultVideos()
                return@launch
            }
            val senders = pending.senders
            if (senders == null) {
                // API 30+: the user answered for the whole batch
                if (approved) pending.ok += pending.items.size else pending.failed += pending.items.size
                pending.items.clear()
            } else if (approved) {
                // API 29: retry the delete the user just granted, then ask for the next one
                val item = pending.items.removeAt(0)
                senders.removeFirst()
                val deleted = tryDelete(item.uri, item.path) == DeleteOutcome.Deleted
                if (deleted) pending.ok++ else pending.failed++
                if (pending.items.isNotEmpty()) {
                    _deleteRequests.trySend(senders.first())
                    return@launch
                }
            } else {
                pending.failed += pending.items.size
                pending.items.clear()
            }
            pendingConsent = null
            finishOp(pending.ok, pending.failed, pending.onDone)
        }
    }

    // ── Vault transfers (lock / unlock through the journal + foreground service) ──

    val transferState: StateFlow<VaultTransferState> = app.vaultTransfers.state

    private fun transferBusy(): Boolean {
        val busy = app.vaultTransferEngine.isRunning ||
            app.vaultTransfers.state.value is VaultTransferState.Running || _libraryTransfer.value !is LibraryTransferState.Idle
        if (busy) postMessage("A vault transfer is already running")
        return busy
    }

    /** Starts the service. If the system refuses (background start limits), the journal stays and Resume is offered. */
    private fun startService(action: String, kind: TransferKind?) {
        try {
            VaultTransferService.start(getApplication(), action, kind)
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "Service start refused: ${e.javaClass.simpleName}")
            app.vaultTransferEngine.publishRecoverableIfUnfinished()
        }
    }

    private fun freeBytes(): Long = try {
        android.os.StatFs(getApplication<Application>().filesDir.path).availableBytes
    } catch (_: Exception) {
        Long.MAX_VALUE
    }
    // The vault only works with direct file access: all-files access on API 30+ (legacy storage below)
    private val _allFilesPrompt = MutableStateFlow(false)
    val allFilesPrompt: StateFlow<Boolean> = _allFilesPrompt.asStateFlow()
    private var askedForListing = false

    private fun vaultAccessGranted(): Boolean = app.vaultTransferEngine.currentMode() == TransferMode.FILE

    /**
     * True (after a toast and, on API 30+, the all-files dialog) when the vault cannot move files; nothing is started.
     * Every later attempt asks again.
     */
    private fun vaultAccessMissing(): Boolean {
        if (vaultAccessGranted()) return false
        postMessage("Allow all files access to use the vault")
        if (AllFilesAccess.isSupported) _allFilesPrompt.value = true
        return true
    }

    /** "Allow" was chosen: the caller opens system settings; the user retries the action afterwards. */
    fun onAllFilesPromptAllow() {
        _allFilesPrompt.value = false
    }

    /** "Not now": nothing moves without the access. */
    fun onAllFilesPromptDecline() {
        _allFilesPrompt.value = false
    }

    fun lockVideos(ids: Collection<String>) {
        if (vaultAccessMissing()) return
        val idList = ids.toList()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            vaultReady.await()
            if (transferBusy()) return@launch
            if (vaultAccessMissing()) return@launch // revoked in the meantime
            val candidates = idList.mapNotNull { id ->
                val video = _allVideos.value.find { it.id == id }
                val mediaId = id.toLongOrNull()
                if (video == null || mediaId == null) null else {
                    val file = File(video.path)
                    LockCandidate(
                        mediaStoreId = mediaId, srcPath = video.path, displayName = file.name,
                        mimeType = LegacyVaultMigration.androidMimeLookup(file.extension.lowercase()) ?: "video/mp4",
                        sizeBytes = video.sizeBytes, durationMs = video.durationMs, width = video.width ?: 0,
                        height = video.height ?: 0, dateAdded = video.dateAdded.time, dateModified = file.lastModified()
                    )
                }
            }
            if (candidates.isEmpty()) {
                postMessage("Could not move to vault")
                return@launch
            }
            val largest = candidates.maxOf { it.sizeBytes }
            if (!SpacePolicy.fits(largest, freeBytes())) postMessage("Not enough free space for the largest video; it will be skipped")
            startPreparedLock(candidates)
        }
    }

    /** Writes the lock journal and starts the service. The selection is only cleared once that worked. */
    private suspend fun startPreparedLock(candidates: List<LockCandidate>) {
        if (app.vaultTransferEngine.prepareLock(candidates)) {
            clearSelection()
            startService(VaultTransferService.ACTION_START, TransferKind.LOCK)
        } else if (!app.vaultTransferEngine.publishRecoverableIfUnfinished()) {
            postMessage("A vault transfer is already running")
        }
    }
    fun unlockVideos(ids: Collection<String>) {
        val entryIds = ids.mapNotNull { VaultIds.entryId(it) }
        if (entryIds.isEmpty()) return
        if (vaultAccessMissing()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            vaultReady.await()
            if (transferBusy()) return@launch
            if (vaultAccessMissing()) return@launch
            if (app.vaultTransferEngine.prepareUnlock(entryIds)) {
                clearSelection()
                startService(VaultTransferService.ACTION_START, TransferKind.UNLOCK)
            } else if (!app.vaultTransferEngine.publishRecoverableIfUnfinished()) {
                postMessage("A vault transfer is already running")
            }
        }
    }

    /** Restores every video in the vault. */
    fun unlockAllVaultVideos() = unlockVideos(vaultStore.entries().map { VaultIds.toVideoId(it.id) })

    /** Continues an interrupted transfer (Recoverable state). */
    fun resumeTransfer() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (app.vaultTransferEngine.isRunning) return@launch
            if (vaultAccessMissing()) return@launch // the journal stays; Resume is offered again
            val journal = app.vaultTransferEngine.unfinishedJournal()
            if (journal == null) {
                app.vaultTransfers.acknowledge()
                return@launch
            }
            startService(VaultTransferService.ACTION_RESUME, journal.kind)
        }
    }

    /** Gives up on an interrupted transfer; originals and finished files stay as they are. */
    fun discardTransfer() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { app.vaultTransferEngine.discardUnfinished() }
    }

    fun cancelTransfer() = app.vaultTransferEngine.cancel()

    fun acknowledgeTransfer() = app.vaultTransfers.acknowledge()

    override fun onCleared() {
        appSettingsSaver.flush()
        playerSettingsSaver.flush()
        subtitleSettingsSaver.flush()
        app.vaultTransferEngine.onLibraryChanged = {}
        super.onCleared()
    }

    /**
     * Deletes the given ids. The scope is explicit: fromVault deletes only vault files, otherwise only
     * MediaStore items. Ids are never looked up in the other scope.
     */
    fun deleteVideos(ids: Collection<String>, fromVault: Boolean, onComplete: () -> Unit = {}) {
        val idList = ids.toList()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (fromVault) {
                vaultReady.await()
                var ok = 0
                var failed = 0
                idList.forEach { id ->
                    val entry = VaultIds.entryId(id)?.let { vaultStore.get(it) }
                    val vaultFile = entry?.let { vaultStore.fileFor(it) }
                    // A shared file that "does not exist" only counts when the listing can be believed
                    val untrusted = entry?.location == VaultLocation.SHARED && !vaultStore.sharedListingTrusted()
                    if (entry == null || vaultFile == null || untrusted || (vaultFile.exists() && !vaultFile.delete())) {
                        failed++
                    } else {
                        vaultStore.remove(entry.id)
                        clearVaultCaches(id)
                        ok++
                    }
                }
                scanVaultVideos()
                postMessage(if (failed == 0) "$ok video(s) deleted" else "$ok deleted, $failed not deleted")
            } else if (pendingConsent != null || pendingRename != null) {
                postMessage("Finish the pending confirmation first")
            } else {
                val items = idList.mapNotNull { id ->
                    val video = _allVideos.value.find { it.id == id }
                    val mediaId = id.toLongOrNull()
                    if (video == null || mediaId == null) null
                    else DeleteItem(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId), video.path)
                }
                if (items.isEmpty()) {
                    finishOp(0, idList.size)
                } else {
                    processDeletes(items, idList.size - items.size)
                }
            }

            viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                onComplete()
            }
        }
    }

    /**
     * Shares library videos through their MediaStore content URIs: the one share path for the selection bar and the
     * per-item menus. Vault files are never shared (they are not in the library list).
     */
    fun shareVideos(context: Context, ids: Collection<String>) {
        val wanted = ids.toSet()
        val videos = _allVideos.value.filter { it.id in wanted }
        if (exceedsShareLimit(videos.size)) {
            android.widget.Toast.makeText(context, "Share up to $MAX_SHARE_VIDEOS videos at a time", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val started = try {
            shareLibraryVideos(context, videos)
        } catch (e: RuntimeException) {
            // ActivityNotFoundException, or a TransactionTooLargeException surfacing as a RuntimeException
            android.util.Log.w("MainViewModel", "Share failed: ${e.javaClass.simpleName}")
            android.widget.Toast.makeText(context, "Could not share these videos", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (!started) {
            android.widget.Toast.makeText(context, "No shareable files found", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** Selects exactly [ids] and enters selection mode (Select on a folder). */
    fun selectVideos(ids: Collection<String>) {
        if (ids.isEmpty()) return
        _selectedVideoIds.value = ids.toSet()
        _isSelectionMode.value = true
    }

    // ── Shared dialogs (details, delete confirmation, rename) ────────────

    private val _actionDialog = MutableStateFlow<ActionDialog?>(null)
    val actionDialog: StateFlow<ActionDialog?> = _actionDialog.asStateFlow()

    fun showActionDialog(dialog: ActionDialog) {
        _actionDialog.value = dialog
    }

    fun dismissActionDialog() {
        _actionDialog.value = null
    }

    // ── Queue ────────────────────────────────────────────────────────

    /**
     * Play next (front of the queue) or Add to queue (end) for library videos; vault videos are never queued. The queue
     * is in memory and played by the player after the current video. With nothing playing the videos just stay queued.
     */
    fun queueVideos(ids: Collection<String>, playNext: Boolean) {
        val wanted = ids.toSet()
        val videos = _allVideos.value.filter { it.id in wanted }
        if (videos.isEmpty()) return
        val holder = app.playbackHolder
        val currentId = holder.peek()?.state?.value?.currentVideo?.id
        if (playNext) holder.playQueue.playNext(videos, currentId) else holder.playQueue.add(videos, currentId)
        postMessage(
            when {
                currentId == null -> "Queued"
                playNext -> "Playing next"
                else -> "Added to queue"
            }
        )
    }

    // ── Rename ───────────────────────────────────────────────────────

    /**
     * Renames a library video to [newBaseName] plus its current extension. API 29+: MediaStore DISPLAY_NAME, asking for
     * write access when the file belongs to another app; below: File.renameTo and a media scan.
     */
    fun renameVideo(id: String, newBaseName: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (pendingConsent != null || pendingRename != null) {
                postMessage("Finish the pending confirmation first")
                return@launch
            }
            if (currentPlayingId() == id) {
                postMessage("Stop playback before renaming this video")
                return@launch
            }
            val video = _allVideos.value.find { it.id == id }
            val uri = mediaStoreUri(id)
            if (video == null || uri == null) {
                postMessage("Could not rename this video")
                return@launch
            }
            val file = File(video.path)
            val parent = file.parentFile
            // Names on disk plus names the library knows in that folder
            val siblings = HashSet<String>()
            parent?.list()?.let { siblings.addAll(it) }
            _allVideos.value.forEach { v -> if (File(v.path).parentFile == parent) siblings.add(File(v.path).name) }

            when (val check = checkRename(newBaseName, file.nameWithoutExtension, file.extension, siblings)) {
                RenameCheck.Unchanged -> Unit
                is RenameCheck.Invalid -> postMessage(check.reason)
                is RenameCheck.Valid -> applyRename(uri, file, check.fileName)
            }
        }
    }

    private fun applyRename(uri: Uri, file: File, newName: String) {
        val context = getApplication<Application>()
        val ok = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                updateDisplayName(uri, newName)
            } else {
                val target = File(file.parentFile, newName)
                if (target.exists() || !file.renameTo(target)) {
                    false
                } else {
                    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath, target.absolutePath), null, null)
                    true
                }
            }
        } catch (e: SecurityException) {
            requestRenameConsent(uri, newName, e)
            return
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "Operation failed: ${e.javaClass.simpleName}")
            false
        }
        finishRename(ok)
    }

    /** Throws SecurityException when the app has no write access to the item. */
    private fun updateDisplayName(uri: Uri, newName: String): Boolean {
        val values = ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, newName) }
        return getApplication<Application>().contentResolver.update(uri, values, null, null) > 0
    }

    private fun requestRenameConsent(uri: Uri, newName: String, e: SecurityException) {
        val sender: IntentSender? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                MediaStore.createWriteRequest(getApplication<Application>().contentResolver, listOf(uri)).intentSender
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                e.userAction.actionIntent.intentSender
            } else {
                null
            }
        } catch (t: Exception) {
            android.util.Log.w("MainViewModel", "Operation failed: ${t.javaClass.simpleName}")
            null
        }
        if (sender == null) {
            postMessage("Could not rename this video")
            return
        }
        pendingRename = PendingRename(uri, newName)
        _deleteRequests.trySend(sender)
    }

    private fun finishRename(ok: Boolean) {
        scanVideos()
        postMessage(if (ok) "Renamed" else "Could not rename this video")
    }

    // ── Copy / move to another folder ────────────────────────────────

    private val _libraryTransfer = MutableStateFlow<LibraryTransferState>(LibraryTransferState.Idle)
    val libraryTransferState: StateFlow<LibraryTransferState> = _libraryTransfer.asStateFlow()
    private var libraryTransferCancel: CancelToken? = null

    fun cancelLibraryTransfer() {
        libraryTransferCancel?.cancelled = true
    }

    /** The Uri-free half of a destination picked with the system folder picker: path (if mappable) decides Folder or Tree. */
    fun destinationForTree(uri: Uri, label: String, path: String?): TransferDestination =
        libraryTransferEngine.resolveTree(uri, label, path)

    /** The "New folder" destination: a folder named [name] inside the primary Movies folder (created when the copy starts). */
    fun newFolderDestination(name: String): TransferDestination.Folder =
        TransferDestination.Folder(libraryTransferEngine.moviesFolder() + "/" + name.trim())

    fun libraryFolderSuggestions(op: FileOp, ids: List<String>, folders: List<FolderEntry>, excluded: Set<String>): List<FolderEntry> =
        TransferRules.suggestedFolders(op, folders, excluded, pathsOf(ids), libraryTransferEngine.blockedRoots())

    private fun pathsOf(ids: Collection<String>): List<String> {
        val wanted = ids.toSet()
        return _allVideos.value.filter { it.id in wanted }.map { it.path }
    }

    /** Why [dest] cannot be used for [op] on [ids], or null when it can. Cheap and pure enough for composition. */
    fun destinationError(op: FileOp, ids: List<String>, dest: TransferDestination): String? {
        if (dest !is TransferDestination.Folder) return null
        val check = TransferRules.validate(op, dest.path, pathsOf(ids), libraryTransferEngine.blockedRoots())
        if (check is DestinationCheck.Rejected) return check.reason
        if (!libraryTransferEngine.canWriteFolder(dest.path)) {
            return if (AllFilesAccess.isSupported) "Needs All files access, or pick it with Choose another folder"
            else "Pick this folder with Choose another folder"
        }
        return null
    }

    /**
     * Copies or moves the library videos [ids] into [dest], off the main thread, with progress in [libraryTransferState].
     * One transfer at a time; a move never removes an original before its copy is verified. See [LibraryTransferEngine].
     */
    fun transferVideos(op: FileOp, ids: Collection<String>, dest: TransferDestination) {
        if (!canStartLibraryTransfer()) return
        val wanted = ids.toSet()
        val videos = _allVideos.value.filter { it.id in wanted }
        if (videos.isEmpty()) return
        if (op == FileOp.MOVE && currentPlayingId() in wanted) {
            postMessage("Stop playback before moving this video")
            return
        }
        destinationError(op, videos.map { it.id }, dest)?.let {
            postMessage(it)
            return
        }
        runLibraryTransfer(op, videos.map { TransferItem(it.id, it.path, it.sizeBytes) }, dest, emptyList())
    }

    /** False (with a message) while another transfer runs or a system confirmation is pending. */
    private fun canStartLibraryTransfer(): Boolean {
        if (_libraryTransfer.value !is LibraryTransferState.Idle || app.vaultTransferEngine.isRunning ||
            app.vaultTransfers.state.value is VaultTransferState.Running
        ) {
            postMessage("Another transfer is running")
            return false
        }
        if (pendingConsent != null || pendingRename != null) {
            postMessage("Finish the pending confirmation first")
            return false
        }
        return true
    }

    /** The videos the library lists (hidden and excluded folders left out): the only ones a folder action ever touches. */
    private fun visibleLibraryVideos(): List<VideoItem> =
        applyLibraryFilters(_allVideos.value, _showHidden.value, _excludedFolders.value)

    /** Library folders offered as the destination of a folder move. */
    fun folderMoveSuggestions(folders: List<FolderEntry>, excluded: Set<String>, sources: Collection<String>): List<FolderEntry> =
        FolderTransfer.suggestedDestinations(folders, excluded, sources, libraryTransferEngine.blockedRoots())

    /** Why the folders [sources] cannot be moved into [dest], or null when they can. */
    fun folderMoveError(sources: Collection<String>, dest: TransferDestination): String? {
        if (dest !is TransferDestination.Folder) return "Pick a folder from the list; a folder from the system picker can't take folders"
        FolderTransfer.validateMove(sources, visibleLibraryVideos(), dest.path, libraryTransferEngine.blockedRoots())?.let { return it }
        if (!libraryTransferEngine.canWriteFolder(dest.path)) {
            return if (AllFilesAccess.isSupported) "Needs All files access, or pick it with Choose another folder"
            else "Pick this folder with Choose another folder"
        }
        return null
    }

    /**
     * Moves the folders [folders] into [dest]: every video in them, subfolders included, goes to dest/<folder name>/<same
     * subfolders>. Same engine as [transferVideos] (instant rename when possible, else copy, verify, delete; no overwrite,
     * names that clash get a free name, so folders with the same name merge). Folders left completely empty are removed.
     */
    fun moveFolders(folders: Collection<String>, dest: TransferDestination) {
        if (!canStartLibraryTransfer()) return
        val tops = FolderTransfer.topLevel(folders)
        val videos = FolderTransfer.videosUnder(tops, visibleLibraryVideos())
        if (videos.isEmpty()) return
        if (currentPlayingId() in videos.map { it.id }.toSet()) {
            postMessage("Stop playback before moving this folder")
            return
        }
        folderMoveError(tops, dest)?.let {
            postMessage(it)
            return
        }
        val folder = dest as? TransferDestination.Folder ?: return
        runLibraryTransfer(FileOp.MOVE, FolderTransfer.plan(tops, videos, folder.path), folder, tops)
    }

    /**
     * Deletes every video in [folders] (subfolders included) through the same consent flow as [deleteVideos]: one system
     * request on API 30+. Folders that end up completely empty are removed; any file left keeps its folder.
     */
    fun deleteFolders(folders: Collection<String>, onComplete: () -> Unit = {}) {
        val tops = FolderTransfer.topLevel(folders)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (pendingConsent != null || pendingRename != null) {
                postMessage("Finish the pending confirmation first")
            } else if (_libraryTransfer.value !is LibraryTransferState.Idle || app.vaultTransferEngine.isRunning ||
                app.vaultTransfers.state.value is VaultTransferState.Running
            ) {
                postMessage("Another transfer is running")
            } else {
                val videos = FolderTransfer.videosUnder(tops, visibleLibraryVideos())
                val items = videos.mapNotNull { v ->
                    v.id.toLongOrNull()?.let { DeleteItem(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it), v.path) }
                }
                if (items.isEmpty()) {
                    postMessage("No videos were deleted")
                } else {
                    processDeletes(items, videos.size - items.size) { ok, failed ->
                        val left = libraryTransferEngine.removeEmptiedFolders(tops)
                        scanVideos()
                        postMessage(LibraryTransferText.foldersDeleted(ok, failed, left))
                    }
                }
            }
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) { onComplete() }
        }
    }

    /** Runs [items] through the engine with progress, a summary message, and the system consent for originals when needed. */
    private fun runLibraryTransfer(op: FileOp, items: List<TransferItem>, dest: TransferDestination, sourceFolders: List<String>) {
        val token = CancelToken()
        libraryTransferCancel = token
        _libraryTransfer.value = LibraryTransferState.Working(op, 0, items.size, 0L, 0L, copying = false)
        clearSelection()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val outcome = libraryTransferEngine.run(op, items, dest, token) { index, done, total ->
                    _libraryTransfer.value = LibraryTransferState.Working(op, index, items.size, done, total, copying = true)
                }
                if (outcome.cleanups.isEmpty()) {
                    if (sourceFolders.isNotEmpty()) libraryTransferEngine.removeEmptiedFolders(sourceFolders)
                    scanVideos()
                    postMessage(LibraryTransferText.summary(outcome))
                } else {
                    // No file access: the originals go through the same system consent as the Delete action
                    scanVideos()
                    processDeletes(outcome.cleanups.map { DeleteItem(it.uri, it.path) }, 0) { _, failed ->
                        libraryTransferEngine.migrateAfterDelete(outcome.cleanups)
                        if (sourceFolders.isNotEmpty()) libraryTransferEngine.removeEmptiedFolders(sourceFolders)
                        scanVideos()
                        postMessage(LibraryTransferText.afterDelete(outcome, failed))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MainViewModel", "Transfer failed: ${e.javaClass.simpleName}")
                scanVideos()
                postMessage("Could not ${if (op == FileOp.COPY) "copy" else "move"} the videos")
            } finally {
                libraryTransferCancel = null
                _libraryTransfer.value = LibraryTransferState.Idle
            }
        }
    }

    // Runs last so every property above is initialised before the first scan starts
    init {
        // Watch-progress updates published by the player (via the position store)
        viewModelScope.launch {
            positionStore.libraryPositionUpdates.collect { applyLibraryPositions(it) }
        }
        viewModelScope.launch {
            positionStore.libraryWatchedUpdates.collect { applyLibraryWatched(it) }
        }
        // Load the vault index, migrate the pre-index vault once, and settle copies left by an interrupted lock
        // (process killed during the consent dialog). A copy is only discarded when its original is known to
        // still exist; otherwise it is kept, so an interruption can at worst duplicate a video, never lose it.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val dir = ensureVaultDir()
                vaultStore.awaitLoaded()
                // Under the transfer lock: finish or undo what a crash interrupted, then migrate and settle. All of it is
                // skipped while a transfer is live, since settle() would adopt that transfer's files as orphans.
                app.vaultTransferEngine.recoverAndSettle {
                    LegacyVaultMigration.migrate(
                        dir,
                        SharedPreferencesVaultPrefs(context.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)),
                        settingsRepository,
                        vaultStore
                    )
                    vaultStore.settle(LegacyVaultMigration::androidMimeLookup)
                }
                // Leftover vault ids in the resume state, and thumbnails cached under vault names, must not survive
                positionStore.lastResumableVideoId.value?.let { last ->
                    if (!VaultSessionRules.isLibraryVideoId(last)) positionStore.clearLastResumableVideoId(last)
                }
                app.thumbnailGenerator.sweepLeakedThumbnails()
            } catch (e: Exception) {
                android.util.Log.w("MainViewModel", "Vault setup failed: ${e.javaClass.simpleName}")
            } finally {
                vaultReady.complete(Unit)
            }
            scanVaultVideos()
        }
        scanVideos()
        // Partial files of a copy that a process kill interrupted
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { libraryTransferEngine.sweepLeftovers() }
        // The transfer service reports through the app-scoped engine: rescan when it changes files, and put the
        // videos that failed back into the selection so they can be retried
        app.vaultTransferEngine.onLibraryChanged = {
            scanVideos()
            scanVaultVideos()
        }
        viewModelScope.launch {
            app.vaultTransfers.state.collect { state ->
                if (state is VaultTransferState.Finished && state.failedIds.isNotEmpty()) {
                    scanVideos().join()
                    scanVaultVideos().join()
                    val present = (_allVideos.value.map { it.id } + _vaultVideos.value.map { it.id }).toSet()
                    selectVideos(state.failedIds.filter { it in present })
                }
            }
        }
    }

    // Factory Class
    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(application) as T
        }
    }
}
