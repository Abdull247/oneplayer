package com.player1.app.ui.screens

import com.player1.app.ui.theme.secondaryTextAlpha
import com.player1.app.ui.haptics.Button
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.layout.layout
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.player1.app.MainApplication
import com.player1.app.permissions.MediaPermissionState
import com.player1.app.model.VideoItem
import com.player1.app.viewmodel.*
import java.io.File
import com.player1.app.ui.adaptive.ContentMaxWidth
import com.player1.app.ui.adaptive.adaptiveGridCells
import com.player1.app.ui.components.TabReselectEffect
import com.player1.app.ui.components.ActionScope
import com.player1.app.ui.components.CollapsingFrostedHeader
import com.player1.app.ui.components.collapseProgress
import com.player1.app.ui.components.headerScrollPx
import com.player1.app.ui.components.rememberHeaderMetrics
import com.player1.app.ui.components.VideoAction
import com.player1.app.ui.components.rememberVideoActionPerformer
import com.player1.app.ui.components.floatingBarReserve
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.player1.app.ui.icons.P1Icons

data class FolderItem(
    val name: String,
    val path: String,
    val videoCount: Int,
    val previewVideos: List<VideoItem> = emptyList(),
    val videoIds: List<String> = emptyList()
)

/** What the library content area shows (animated swap key): a tab, or a folder opened in a folder-based tab. */
private data class LibraryPane(val tab: LibraryTab, val folder: String?)

/** Which scroll states a pane uses: 0 = Folders list, 1 = All videos, 2 = an open folder's videos, 3 = All folders list. */
private fun paneScrollKind(p: LibraryPane): Int = when {
    p.tab == LibraryTab.ALL_VIDEOS -> 1
    p.folder != null -> 2
    p.tab == LibraryTab.ALL_FOLDERS -> 3
    else -> 0
}

private fun paneVideos(searched: List<VideoItem>, pane: LibraryPane): List<VideoItem> =
    if (pane.folder != null) searched.filter { (File(it.path).parent ?: "Root") == pane.folder } else searched

/** One card per folder that directly holds videos, in the order of [videos]. */
private fun buildFolderItems(videos: List<VideoItem>): List<FolderItem> =
    videos.groupBy { File(it.path).parent ?: "Root" }
        .map { (parentPath, folderVideos) ->
            FolderItem(
                name = File(parentPath).name,
                path = parentPath,
                videoCount = folderVideos.size,
                previewVideos = folderVideos.take(3),
                videoIds = folderVideos.map { it.id }
            )
        }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: MainViewModel,
    onNavigateToPlayer: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as MainApplication
    val motion = rememberMotion()

    val videos by viewModel.filteredVideos.collectAsStateWithLifecycle()
    val searchedVideos by viewModel.searchedVideos.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val mediaPermission by viewModel.mediaPermission.collectAsStateWithLifecycle()
    val thumbnailEpoch by viewModel.thumbnailEpoch.collectAsStateWithLifecycle()

    val libraryTab by viewModel.libraryTab.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedVideoIds.collectAsStateWithLifecycle()
    val isFolderSelection by viewModel.isFolderSelection.collectAsStateWithLifecycle()
    val selectedFolders by viewModel.selectedFolderPaths.collectAsStateWithLifecycle()

    androidx.activity.compose.BackHandler(isSelectionMode) {
        viewModel.clearSelection()
    }

    // Saved so the open folder survives the NavHost disposing this screen while the player is on top
    var currentFolder by rememberSaveable { mutableStateOf<String?>(null) }
    // "Select" on a folder: open it and select its videos (the pane change would otherwise clear the selection)
    var pendingFolderSelection by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    val performer = rememberVideoActionPerformer(viewModel, onPlay = onNavigateToPlayer)
    val onVideoAction: (VideoAction, VideoItem) -> Unit = { action, video ->
        performer.perform(action, listOf(video.id), if (video.isLocked) ActionScope.Vault else ActionScope.Library)
    }
    val onFolderAction: (FolderItem, VideoAction) -> Unit = { folder, action ->
        if (action == VideoAction.Select) {
            pendingFolderSelection = folder.path to folder.videoIds
            currentFolder = folder.path
        } else {
            performer.perform(action, folder.videoIds, ActionScope.Folder, folder.name)
        }
    }
    var folderTab by rememberSaveable { mutableStateOf(libraryTab) }

    // Reset current folder if the tab changes (not when returning to a restored screen)
    LaunchedEffect(libraryTab) {
        if (folderTab != libraryTab) {
            folderTab = libraryTab
            currentFolder = null
        }
    }

    // Scroll states for all list modes
    val foldersGridState = rememberLazyGridState()
    val foldersListState = rememberLazyListState()
    // All folders has its own states, so switching between the two folder tabs does not share a scroll position
    val allFoldersGridState = rememberLazyGridState()
    val allFoldersListState = rememberLazyListState()
    val videosGridState = rememberLazyGridState()
    val videosListState = rememberLazyListState()
    // An open folder has its own states so it does not share scroll with the All Videos pane while crossfading
    val folderVideosGridState = rememberLazyGridState()
    val folderVideosListState = rememberLazyListState()

    // What the content area shows; the animated swap is keyed on it
    val pane = remember(libraryTab, currentFolder) {
        LibraryPane(libraryTab, if (libraryTab.hasFolders) currentFolder else null)
    }

    // Reset scroll to top when changing folder or library tab: the incoming pane at once, the outgoing one
    // only after it has faded out (so it does not jump to the top while it is still visible)
    var lastPaneTab by rememberSaveable { mutableStateOf(pane.tab) }
    var lastPaneFolder by rememberSaveable { mutableStateOf(pane.folder) }
    LaunchedEffect(pane) {
        // Re-entry with the same pane (back from the player) keeps the restored scroll position
        if (lastPaneTab == pane.tab && lastPaneFolder == pane.folder) return@LaunchedEffect
        suspend fun reset(kind: Int) {
            when (kind) {
                0 -> { foldersGridState.scrollToItem(0); foldersListState.scrollToItem(0) }
                1 -> { videosGridState.scrollToItem(0); videosListState.scrollToItem(0) }
                2 -> { folderVideosGridState.scrollToItem(0); folderVideosListState.scrollToItem(0) }
                else -> { allFoldersGridState.scrollToItem(0); allFoldersListState.scrollToItem(0) }
            }
        }
        val incoming = paneScrollKind(pane)
        reset(incoming)
        delay(Motion.EmphasizedMs.toLong())
        // Panes that were on screen before may still be fading out; reset the others once they are gone
        for (kind in 0..3) if (kind != incoming) reset(kind)
    }

    // Filter videos by folder if currentFolder is set (searchedVideos already applies the search query by title)
    val displayedVideos = remember(searchedVideos, pane) { paneVideos(searchedVideos, pane) }

    // The folder cards of the Folders and All folders tabs (search applied); also the scope of folder selection
    val folderItems = remember(videos) { buildFolderItems(videos) }
    val visibleFolders = remember(folderItems, searchQuery) {
        filterByQuery(folderItems, searchQuery) { it.name }
    }
    val visibleFolderPaths = remember(visibleFolders, libraryTab, currentFolder) {
        if (libraryTab.hasFolders && currentFolder == null) visibleFolders.map { it.path } else emptyList()
    }
    LaunchedEffect(visibleFolderPaths) { viewModel.setFolderSelectionScope(visibleFolderPaths) }

    // Select All only targets what is visible: nothing on the folder list, the folder's videos in a folder
    val visibleIds = remember(displayedVideos, libraryTab, currentFolder) {
        if (libraryTab.hasFolders && currentFolder == null) emptyList() else displayedVideos.map { it.id }
    }
    LaunchedEffect(visibleIds) {
        viewModel.setSelectionScope(isVault = false, visibleIds = visibleIds)
    }
    // A query or selection does not carry into the next folder/tab; skipped on re-entry (e.g. back from the player).
    // Declared after the scroll reset so that one still sees the previous pane when it runs.
    LaunchedEffect(pane) {
        if (lastPaneTab != pane.tab || lastPaneFolder != pane.folder) {
            viewModel.setSearchQuery("")
            val folderSelection = pendingFolderSelection?.takeIf { it.first == pane.folder }
            pendingFolderSelection = null
            if (folderSelection != null) viewModel.selectVideos(folderSelection.second) else viewModel.clearSelection()
        }
        lastPaneTab = pane.tab
        lastPaneFolder = pane.folder
    }

    val sideInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val density = LocalDensity.current
    // Short windows (landscape phones): a fixed 48dp bar that never expands
    val headerMetrics = rememberHeaderMetrics()
    val expandedHeaderHeight = headerMetrics.expanded
    val collapseDistancePx = with(density) { headerMetrics.distance.toPx() }

    val currentScrollOffset by remember(libraryTab, currentFolder, viewMode) {
        derivedStateOf {
            when {
                libraryTab == LibraryTab.FOLDERS && currentFolder == null -> {
                    if (viewMode == LibraryViewMode.GRID) headerScrollPx(foldersGridState.firstVisibleItemIndex, foldersGridState.firstVisibleItemScrollOffset)
                    else headerScrollPx(foldersListState.firstVisibleItemIndex, foldersListState.firstVisibleItemScrollOffset)
                }
                libraryTab == LibraryTab.ALL_FOLDERS && currentFolder == null -> {
                    if (viewMode == LibraryViewMode.GRID) headerScrollPx(allFoldersGridState.firstVisibleItemIndex, allFoldersGridState.firstVisibleItemScrollOffset)
                    else headerScrollPx(allFoldersListState.firstVisibleItemIndex, allFoldersListState.firstVisibleItemScrollOffset)
                }
                else -> {
                    val inFolder = libraryTab.hasFolders
                    if (viewMode == LibraryViewMode.GRID) {
                        val s = if (inFolder) folderVideosGridState else videosGridState
                        headerScrollPx(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset)
                    } else {
                        val s = if (inFolder) folderVideosListState else videosListState
                        headerScrollPx(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset)
                    }
                }
            }
        }
    }

    // Read only inside layout/graphicsLayer lambdas: the scroll never recomposes this screen
    val headerProgress: () -> Float = { collapseProgress(currentScrollOffset, collapseDistancePx) }

    val pullToRefreshState = rememberPullToRefreshState()
    var isRefreshing by remember { mutableStateOf(false) }
    val refreshHaptics = com.player1.app.ui.haptics.rememberHaptics()
    val startRefresh: () -> Unit = {
        if (!isRefreshing) {
            isRefreshing = true
            refreshHaptics.confirm()
            viewModel.refreshLibrary { isRefreshing = false }
        }
    }
    // A tick the moment the pull crosses the release threshold (and again if the finger goes back above it)
    LaunchedEffect(pullToRefreshState) {
        snapshotFlow { pullToRefreshState.distanceFraction >= 1f }
            .collect { crossed -> if (crossed && !isRefreshing) refreshHaptics.tick() }
    }

    val hasBack = folderOpenIn(libraryTab, currentFolder)
    // System Back closes the open folder first (selection mode has its own handler above)
    androidx.activity.compose.BackHandler(enabled = hasBack && !isSelectionMode) { currentFolder = null }

    // Re-tap of the Library tab: close the open folder, else scroll the visible pane to the top, else refresh
    TabReselectEffect(viewModel, "library") {
        when (decideReselect("library", atTop = currentScrollOffset <= 0f, folderOpen = hasBack)) {
            ReselectAction.CloseFolder -> currentFolder = null
            ReselectAction.ScrollToTop -> {
                val inFolder = libraryTab.hasFolders
                val folderList = inFolder && currentFolder == null
                val allFolders = libraryTab == LibraryTab.ALL_FOLDERS
                if (viewMode == LibraryViewMode.GRID) {
                    (if (folderList) (if (allFolders) allFoldersGridState else foldersGridState) else if (inFolder) folderVideosGridState else videosGridState).animateScrollToItem(0)
                } else {
                    (if (folderList) (if (allFolders) allFoldersListState else foldersListState) else if (inFolder) folderVideosListState else videosListState).animateScrollToItem(0)
                }
            }
            ReselectAction.Refresh -> startRefresh()
            ReselectAction.None -> Unit
        }
    }

    val titleText = when {
        isFolderSelection -> "${selectedFolders.size} selected"
        libraryTab == LibraryTab.ALL_VIDEOS -> "All Videos"
        libraryTab == LibraryTab.FOLDERS && currentFolder == null -> "Folders"
        libraryTab == LibraryTab.ALL_FOLDERS && currentFolder == null -> "All folders"
        else -> {
            val path = currentFolder ?: ""
            File(path).name
        }
    }

    val contentHazeState = remember { HazeState() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pullToRefresh(
                isRefreshing = isRefreshing,
                state = pullToRefreshState,
                onRefresh = startRefresh
            )
    ) {
        // ── SCROLLABLE CONTENT LAYER ──
        // One spring drives the content shift and the indicator, for pulls and for the tab re-tap alike
        val refreshProgress = com.player1.app.ui.components.rememberRefreshProgress(pullToRefreshState.distanceFraction, isRefreshing)
        val shiftPx = with(density) { PullToRefreshDefaults.PositionalThreshold.toPx() } * com.player1.app.ui.components.RefreshContentShift

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = refreshProgress.value * shiftPx
                }
                .hazeSource(contentHazeState)
        ) {
        // Every slot is built from its own pane (not from currentFolder), so the outgoing pane keeps its content while it fades
        AnimatedContent(
            targetState = pane,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val opening = targetState.folder != null && initialState.folder == null
                val closing = initialState.folder != null && targetState.folder == null
                if (opening || closing) {
                    // Folder open/close: crossfade plus a 4% scale
                    val enterScale = if (opening) 0.96f else 1.04f
                    val exitScale = if (opening) 1.04f else 0.96f
                    (fadeIn(motion.emphasizedEnter()) + scaleIn(motion.emphasized(), initialScale = enterScale)) togetherWith
                        (fadeOut(motion.emphasizedExit()) + scaleOut(motion.emphasized(), targetScale = exitScale))
                } else {
                    fadeIn(motion.standardEnter()) togetherWith fadeOut(motion.standardExit())
                }
            },
            label = "libraryPane"
        ) { p ->
        val paneIsFolderList = p.tab.hasFolders && p.folder == null
        val paneIsAllFolders = p.tab == LibraryTab.ALL_FOLDERS
        if (mediaPermission != MediaPermissionState.GRANTED) {
            MediaPermissionEmptyState(
                state = mediaPermission,
                onGrant = onRequestPermission,
                onOpenSettings = onOpenAppSettings,
                modifier = Modifier.fillMaxSize().padding(top = expandedHeaderHeight)
            )
        } else if (paneIsFolderList) {
            val folders = visibleFolders

            if (folders.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No folders found",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.5f))
                    )
                }
            } else {
                if (viewMode == LibraryViewMode.GRID) {
                    LazyVerticalGrid(
                        state = if (paneIsAllFolders) allFoldersGridState else foldersGridState,
                        columns = adaptiveGridCells(),
                        contentPadding = PaddingValues(top = expandedHeaderHeight + 12.dp, bottom = floatingBarReserve() + 8.dp, start = 16.dp + sideInsets.calculateLeftPadding(LayoutDirection.Ltr), end = 16.dp + sideInsets.calculateRightPadding(LayoutDirection.Ltr)),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(folders, key = { it.path }, contentType = { "folder" }) { folder ->
                            FolderGridItem(
                                folder = folder,
                                app = app,
                                onClick = { if (isFolderSelection) viewModel.toggleFolderSelection(folder.path) else currentFolder = folder.path },
                                onLongClick = { if (!isFolderSelection && !isSelectionMode) viewModel.enterFolderSelection(folder.path) },
                                onAction = { onFolderAction(folder, it) },
                                isSelectionMode = isFolderSelection,
                                isSelected = folder.path in selectedFolders,
                                thumbnailEpoch = thumbnailEpoch,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = if (paneIsAllFolders) allFoldersListState else foldersListState,
                        contentPadding = PaddingValues(top = expandedHeaderHeight + 12.dp, bottom = floatingBarReserve() + 8.dp, start = sideInsets.calculateLeftPadding(LayoutDirection.Ltr), end = sideInsets.calculateRightPadding(LayoutDirection.Ltr)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(folders, key = { it.path }, contentType = { "folder" }) { folder ->
                            FolderListItem(
                                folder = folder,
                                app = app,
                                onClick = { if (isFolderSelection) viewModel.toggleFolderSelection(folder.path) else currentFolder = folder.path },
                                onLongClick = { if (!isFolderSelection && !isSelectionMode) viewModel.enterFolderSelection(folder.path) },
                                onAction = { onFolderAction(folder, it) },
                                isSelectionMode = isFolderSelection,
                                isSelected = folder.path in selectedFolders,
                                thumbnailEpoch = thumbnailEpoch,
                                modifier = Modifier.animateItem().widthIn(max = ContentMaxWidth)
                            )
                        }
                    }
                }
            }
        } else {
            val paneList = remember(searchedVideos, p) { paneVideos(searchedVideos, p) }
            if (paneList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No videos found",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.5f))
                    )
                }
            } else {
                if (viewMode == LibraryViewMode.GRID) {
                    LazyVerticalGrid(
                        state = if (p.folder != null) folderVideosGridState else videosGridState,
                        columns = adaptiveGridCells(),
                        contentPadding = PaddingValues(top = expandedHeaderHeight + 12.dp, bottom = floatingBarReserve() + 8.dp, start = 16.dp + sideInsets.calculateLeftPadding(LayoutDirection.Ltr), end = 16.dp + sideInsets.calculateRightPadding(LayoutDirection.Ltr)),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(paneList, key = { it.id }, contentType = { "video" }) { video ->
                            val isSelected = selectedIds.contains(video.id)
                            VideoGridItem(
                                modifier = Modifier.animateItem(),
                                video = video,
                                app = app,
                                onAction = { onVideoAction(it, video) },
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                thumbnailEpoch = thumbnailEpoch,
                                onClick = {
                                    if (isSelectionMode) {
                                        viewModel.toggleSelection(video.id)
                                    } else {
                                        onNavigateToPlayer(video.id)
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        viewModel.enterSelectionMode()
                                        viewModel.toggleSelection(video.id)
                                    }
                                }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = if (p.folder != null) folderVideosListState else videosListState,
                        contentPadding = PaddingValues(top = expandedHeaderHeight + 12.dp, bottom = floatingBarReserve() + 8.dp, start = sideInsets.calculateLeftPadding(LayoutDirection.Ltr), end = sideInsets.calculateRightPadding(LayoutDirection.Ltr)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(paneList, key = { it.id }, contentType = { "video" }) { video ->
                            val isSelected = selectedIds.contains(video.id)
                            VideoListItem(
                                modifier = Modifier.animateItem().widthIn(max = ContentMaxWidth),
                                video = video,
                                app = app,
                                onAction = { onVideoAction(it, video) },
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                thumbnailEpoch = thumbnailEpoch,
                                onClick = {
                                    if (isSelectionMode) {
                                        viewModel.toggleSelection(video.id)
                                    } else {
                                        onNavigateToPlayer(video.id)
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        viewModel.enterSelectionMode()
                                        viewModel.toggleSelection(video.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        }
        }

        // ── FLOATING COLLAPSIBLE HEADER LAYER (shared with every other section screen) ──
        CollapsingFrostedHeader(
            title = titleText,
            hazeState = contentHazeState,
            metrics = headerMetrics,
            progress = headerProgress,
            modifier = Modifier.align(Alignment.TopCenter),
            onBack = if (hasBack) ({ currentFolder = null }) else null
        )

        com.player1.app.ui.components.RefreshIndicator(
            progress = refreshProgress,
            isRefreshing = isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}


/** Library placeholder while storage access is missing: explains why, and offers the way to fix it. */
@Composable
private fun MediaPermissionEmptyState(
    state: MediaPermissionState,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val permanentlyDenied = state == MediaPermissionState.PERMANENTLY_DENIED
    Box(modifier = modifier.padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                P1Icons.Library,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.size(80.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Allow access to your videos",
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.6f))
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (permanentlyDenied) {
                    "Access was turned off. Enable it in the app settings to see your library."
                } else {
                    "oneplayer needs permission to find the videos on this device."
                },
                fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.5f))
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = if (permanentlyDenied) onOpenSettings else onGrant) {
                Text(if (permanentlyDenied) "Open settings" else "Grant access")
            }
        }
    }
}
