package com.player1.app.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.player1.app.ui.adaptive.FloatingBarSidePadding
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.viewmodel.ActionDialog
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.ui.icons.P1Icons

/**
 * Selection bar: close with the count, then Select all, Share, Lock/Unlock, Delete and More. The same bar serves the
 * library and the vault (vault: no Share, Lock becomes Unlock). Delete and the More actions go through the shared
 * dialogs; More is a bottom sheet on phones and a popup on wide windows (rail layout). While folders are selected the bar
 * offers only Select all, Move and Delete.
 */
@Composable
fun SelectionNavBar(
    viewModel: MainViewModel,
    isVault: Boolean,
    modifier: Modifier = Modifier
) {
    val selectedIds by viewModel.selectedVideoIds.collectAsStateWithLifecycle()
    val folderMode by viewModel.isFolderSelection.collectAsStateWithLifecycle()
    val selectedFolders by viewModel.selectedFolderPaths.collectAsStateWithLifecycle()
    val isWide = rememberWindowClass().showRail
    val scope = if (isVault) ActionScope.Vault else ActionScope.Library
    val actionContext = ActionContext(scope, count = selectedIds.size, inSelectionBar = true, transferRunning = LocalTransferRunning.current)
    val performer = rememberVideoActionPerformer(viewModel, onPlay = {})
    val selectedCount = if (folderMode) selectedFolders.size else selectedIds.size
    val hasSelection = selectedCount > 0
    var moreOpen by remember { mutableStateOf(false) }

    // Runs one action on the current selection; queueing is done with the selection, so it ends here
    val perform: (VideoAction) -> Unit = { action ->
        val ids = selectedIds.toList()
        performer.perform(action, ids, scope)
        if (action == VideoAction.PlayNext || action == VideoAction.AddToQueue) {
            viewModel.clearSelection()
        }
    }

    val hazeState = LocalHazeState.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = FloatingBarSidePadding, end = FloatingBarSidePadding, top = floatingBarTopGap(), bottom = floatingBarBottomGap())
            .height(floatingBarHeight())
            .frostedGlass(
                hazeState = hazeState,
                tier = GlassTier.Bars,
                shape = RoundedCornerShape(40.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp)
        ) {
            // Leading: close the selection, with the count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(32.dp))
                    .clickable { viewModel.clearSelection() }
                    .padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = P1Icons.Close,
                    contentDescription = "Cancel selection",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }

            ActionItem(
                icon = P1Icons.SelectAll,
                contentDescription = "Select all",
                onClick = { if (folderMode) viewModel.selectAllFolders() else viewModel.selectAll(isVault) },
                modifier = Modifier.weight(1f)
            )
            if (folderMode) {
                // Folders: Move to… and Delete, applied to every video inside (subfolders included)
                val folderPaths = selectedFolders.toList()
                ActionItem(
                    icon = VideoAction.Move.icon(),
                    contentDescription = "Move folders",
                    isEnabled = hasSelection && !LocalTransferRunning.current,
                    onClick = { viewModel.showActionDialog(ActionDialog.MoveFolders(folderPaths)) },
                    modifier = Modifier.weight(1f)
                )
                ActionItem(
                    icon = VideoAction.Delete.icon(),
                    contentDescription = "Delete folders",
                    isEnabled = hasSelection && !LocalTransferRunning.current,
                    isDestructive = true,
                    onClick = { viewModel.showActionDialog(ActionDialog.DeleteFolders(folderPaths)) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Vault items never leave the app by sharing
                if (!isVault) {
                    ActionItem(
                        icon = VideoAction.Share.icon(),
                        contentDescription = "Share",
                        isEnabled = hasSelection && VideoAction.Share.isAvailable(actionContext),
                        onClick = { perform(VideoAction.Share) },
                        modifier = Modifier.weight(1f)
                    )
                }
                // One slot: Move to Vault in the library, Unlock in the vault
                val lockAction = if (isVault) VideoAction.Unlock else VideoAction.Lock
                ActionItem(
                    icon = lockAction.icon(),
                    contentDescription = if (isVault) "Unlock" else "Move to Vault",
                    isEnabled = hasSelection && lockAction.isAvailable(actionContext),
                    onClick = { perform(lockAction) },
                    modifier = Modifier.weight(1f)
                )
                ActionItem(
                    icon = VideoAction.Delete.icon(),
                    contentDescription = "Delete",
                    isEnabled = hasSelection && VideoAction.Delete.isAvailable(actionContext),
                    isDestructive = true,
                    onClick = { perform(VideoAction.Delete) },
                    modifier = Modifier.weight(1f)
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ActionItem(
                        icon = P1Icons.MoreVert,
                        contentDescription = "More",
                        isEnabled = hasSelection,
                        onClick = { moreOpen = true },
                        modifier = Modifier.fillMaxSize()
                    )
                    // Wide windows: a popup anchored on the button instead of the bottom sheet
                    if (isWide) {
                        VideoActionMenu(
                            expanded = moreOpen,
                            onDismissRequest = { moreOpen = false },
                            actionContext = actionContext,
                            onAction = perform,
                            candidates = MoreSheetActions
                        )
                    }
                }
            }
        }
    }

    if (moreOpen && !isWide && !folderMode) {
        ActionsSheet(
            actionContext = actionContext,
            onDismissRequest = { moreOpen = false },
            onAction = perform
        )
    }
}

/** One icon slot of the selection bar; the caller sizes it (usually `Modifier.weight(1f)` in the bar's row). */
@Composable
fun ActionItem(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    isDestructive: Boolean = false
) {
    val tint = if (!isEnabled) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    } else if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier.fillMaxHeight(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                // 48dp touch target (44dp ripple look), narrowed to the slot when the bar is tight so neighbours never overlap
                .widthIn(max = 48.dp)
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .background(Color.Transparent)
                .then(
                    if (isEnabled) Modifier.clickable { onClick() } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
