package com.player1.app.ui.screens

import com.player1.app.ui.theme.secondaryTextAlpha
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.player1.app.ui.haptics.IconButton
import com.player1.app.ui.haptics.Checkbox
import com.player1.app.ui.haptics.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.player1.app.ui.components.GridCardPadding
import com.player1.app.ui.components.GridCardRadius
import com.player1.app.ui.components.GridThumbnailRadius
import com.player1.app.ui.components.ListCardPadding
import com.player1.app.ui.components.ListCardRadius
import com.player1.app.ui.components.ListThumbnailRadius
import com.player1.app.ui.components.glassCard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.layout.layout
import com.player1.app.ui.motion.rememberMotion
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.player1.app.MainApplication
import com.player1.app.model.VideoItem
import com.player1.app.viewmodel.*
import java.io.File
import com.player1.app.ui.components.ActionContext
import com.player1.app.ui.components.ActionScope
import com.player1.app.ui.components.FolderMenuActions
import com.player1.app.ui.components.VideoAction
import com.player1.app.ui.components.VideoActionMenu
import com.player1.app.ui.icons.P1Icons

@Composable
fun FolderThumbnailImage(video: VideoItem, app: MainApplication, thumbnailEpoch: Int, modifier: Modifier) {
    var thumbnailFile by androidx.compose.runtime.remember(video.id, thumbnailEpoch) { androidx.compose.runtime.mutableStateOf<java.io.File?>(null) }
    androidx.compose.runtime.LaunchedEffect(video.id, thumbnailEpoch) {
        thumbnailFile = app.thumbnailGenerator.getOrCreateLibraryThumbnail(video.id, video.path, thumbnailEpoch)
    }
    coil.compose.AsyncImage(
        model = thumbnailRequest(thumbnailFile),
        contentDescription = null,
        modifier = modifier.background(thumbnailPlaceholderColor()),
        contentScale = androidx.compose.ui.layout.ContentScale.Crop
    )
}

/** Extra inset of a grid card's title row on top of the card padding, so the text clears the card border. */
private val GridTitleInsets = androidx.compose.foundation.layout.PaddingValues(start = 6.dp, end = 2.dp, bottom = 6.dp)

/** Soft theme tint behind a thumbnail while it loads (or when none can be made), instead of a black box. */
@Composable
private fun thumbnailPlaceholderColor(): Color = MaterialTheme.colorScheme.surfaceVariant

/** Thumbnail request that fades the image in when it arrives. */
@Composable
private fun thumbnailRequest(file: File?): coil.request.ImageRequest =
    coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
        .data(file)
        .crossfade(true)
        .build()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridItem(
    folder: FolderItem,
    app: MainApplication,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: (VideoAction) -> Unit,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    thumbnailEpoch: Int = 0,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GridCardRadius))
            .glassCard(selected = isSelected, shape = RoundedCornerShape(GridCardRadius))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(GridCardPadding)
    ) {
        Card(
            shape = RoundedCornerShape(GridThumbnailRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(GridThumbnailRadius))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val previewVideos = folder.previewVideos
                Column(modifier = Modifier.fillMaxSize()) {
                    if (previewVideos.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            Icon(P1Icons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                        }
                    } else if (previewVideos.size == 1) {
                        FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.fillMaxSize())
                    } else if (previewVideos.size == 2) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                            Spacer(modifier = Modifier.width(2.dp))
                            FolderThumbnailImage(video = previewVideos[1], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                            Spacer(modifier = Modifier.width(2.dp))
                            FolderThumbnailImage(video = previewVideos[1], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        FolderThumbnailImage(video = previewVideos[2], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                }
                SelectionCheckVisibility(visible = isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else Color.Transparent)
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onClick() },
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        
        Row(
            modifier = Modifier.fillMaxWidth().padding(GridTitleInsets),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
            }
            if (isSelectionMode) {
                Spacer(modifier = Modifier.size(48.dp))
            } else {
                FolderMenuButton(
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    videoCount = folder.videoCount,
                    onAction = onAction
                )
            }
        }
    }
}

/** The folder's MoreVert: Select, Lock folder, Details (see [FolderMenuActions]). */
@Composable
private fun FolderMenuButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    videoCount: Int,
    onAction: (VideoAction) -> Unit
) {
    Box {
        IconButton(onClick = { onExpandedChange(true) }, modifier = Modifier.size(48.dp)) {
            Icon(P1Icons.MoreVert, contentDescription = "Folder options", tint = MaterialTheme.colorScheme.onSurface)
        }
        VideoActionMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            actionContext = ActionContext(ActionScope.Folder, count = videoCount),
            onAction = onAction,
            candidates = FolderMenuActions
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderListItem(
    folder: FolderItem,
    app: MainApplication,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: (VideoAction) -> Unit,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    thumbnailEpoch: Int = 0,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(ListCardRadius))
            .glassCard(selected = isSelected, shape = RoundedCornerShape(ListCardRadius))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(ListCardPadding)
    ) {
        SelectionCheckVisibility(visible = isSelectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                modifier = Modifier.padding(end = 12.dp)
            )
        }

        val previewVideos = folder.previewVideos
        Box(
            modifier = Modifier
                .size(width = 110.dp, height = 69.dp)
                .clip(RoundedCornerShape(ListThumbnailRadius))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(ListThumbnailRadius))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (previewVideos.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(P1Icons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                    }
                } else if (previewVideos.size == 1) {
                    FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.fillMaxSize())
                } else if (previewVideos.size == 2) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                        Spacer(modifier = Modifier.width(1.dp))
                        FolderThumbnailImage(video = previewVideos[1], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        FolderThumbnailImage(video = previewVideos[0], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                        Spacer(modifier = Modifier.width(1.dp))
                        FolderThumbnailImage(video = previewVideos[1], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    FolderThumbnailImage(video = previewVideos[2], app = app, thumbnailEpoch = thumbnailEpoch, modifier = Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isSelectionMode) {
            Spacer(modifier = Modifier.size(48.dp))
        } else {
            FolderMenuButton(
                expanded = menuExpanded,
                onExpandedChange = { menuExpanded = it },
                videoCount = folder.videoCount,
                onAction = onAction
            )
        }
    }
}

/** Title colour for a video row: slightly lower emphasis once the video is watched. */
@Composable
private fun watchedTitleColor(watched: Boolean): Color =
    if (watched) MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.6f)) else Color.Unspecified

/** Small circular check chip on a thumbnail of a fully watched video. */
@Composable
private fun WatchedBadge(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 20.dp) {
    Box(
        modifier = modifier
            .size(size)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f), androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = P1Icons.Check,
            contentDescription = "Watched",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.65f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridItem(
    video: VideoItem,
    app: MainApplication,
    onAction: (VideoAction) -> Unit,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    thumbnailEpoch: Int = 0,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var thumbnailFile by remember(video.id, thumbnailEpoch) { mutableStateOf<File?>(null) }
    LaunchedEffect(video.id, thumbnailEpoch) {
        thumbnailFile = app.thumbnailGenerator.getOrCreateLibraryThumbnail(video.id, video.path, thumbnailEpoch)
    }

    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GridCardRadius))
            .glassCard(selected = isSelected, shape = RoundedCornerShape(GridCardRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(GridCardPadding)
    ) {
        Card(
            shape = RoundedCornerShape(GridThumbnailRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            colors = CardDefaults.cardColors(
                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(GridThumbnailRadius))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(thumbnailPlaceholderColor())
            ) {
                coil.compose.AsyncImage(
                    model = thumbnailRequest(thumbnailFile),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )

                SelectionCheckVisibility(visible = isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else androidx.compose.ui.graphics.Color.Transparent)
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onClick() },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(GridCardPadding),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = video.formattedDuration,
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (video.isWatched && !isSelectionMode) {
                    WatchedBadge(Modifier.align(Alignment.TopEnd).padding(GridCardPadding))
                }

                if (!video.isWatched && video.progress > 0f) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { video.progress },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = androidx.compose.ui.graphics.Color.Transparent,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Row(
            modifier = Modifier.fillMaxWidth().padding(GridTitleInsets),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = watchedTitleColor(video.isWatched),
                    // Always two lines tall, so the cards of a row are the same height
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // No file size in the grid (the list view still shows it): keeps the tablet grid calm
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = P1Icons.MoreVert,
                            contentDescription = "More options",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    VideoActionMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        actionContext = ActionContext(if (video.isLocked) ActionScope.Vault else ActionScope.Library),
                        onAction = onAction
                    )
                }
            }
        }
    }

}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListItem(
    video: VideoItem,
    app: MainApplication,
    onAction: (VideoAction) -> Unit,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    thumbnailEpoch: Int = 0,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var thumbnailFile by remember(video.id, thumbnailEpoch) { mutableStateOf<File?>(null) }
    LaunchedEffect(video.id, thumbnailEpoch) {
        thumbnailFile = app.thumbnailGenerator.getOrCreateLibraryThumbnail(video.id, video.path, thumbnailEpoch)
    }

    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(ListCardRadius))
            .glassCard(selected = isSelected, shape = RoundedCornerShape(ListCardRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(ListCardPadding)
    ) {
        SelectionCheckVisibility(visible = isSelectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                modifier = Modifier.padding(end = 12.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(width = 110.dp, height = 69.dp)
                .clip(RoundedCornerShape(ListThumbnailRadius))
                .background(thumbnailPlaceholderColor())
        ) {
            AsyncImage(
                model = thumbnailRequest(thumbnailFile),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(ListCardPadding)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = video.formattedDuration,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (video.isWatched) {
                WatchedBadge(Modifier.align(Alignment.TopEnd).padding(ListCardPadding), size = 16.dp)
            }

            if (!video.isWatched && video.progress > 0f) {
                LinearProgressIndicator(
                    progress = { video.progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .align(Alignment.BottomCenter)
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = video.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = watchedTitleColor(video.isWatched),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = video.formattedSize,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!isSelectionMode) {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(P1Icons.MoreVert, contentDescription = "More options")
                }
                VideoActionMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    actionContext = ActionContext(if (video.isLocked) ActionScope.Vault else ActionScope.Library),
                    onAction = onAction
                )
            }
        }
    }
}


/** Selection checkmark overlay: fade + scale at Fast (a top-level helper so no layout scope's AnimatedVisibility is picked). */
@Composable
private fun SelectionCheckVisibility(visible: Boolean, content: @Composable () -> Unit) {
    val motion = rememberMotion()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fast()) + scaleIn(motion.fast(), initialScale = 0.8f),
        exit = fadeOut(motion.fast()) + scaleOut(motion.fast(), targetScale = 0.8f)
    ) { content() }
}
