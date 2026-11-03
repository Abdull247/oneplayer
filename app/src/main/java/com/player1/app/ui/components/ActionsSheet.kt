package com.player1.app.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.clickable as plainClickable
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import com.player1.app.ui.adaptive.DialogMaxWidth
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.motion.rememberMotion
import com.player1.app.transfer.FileOp
import com.player1.app.viewmodel.ActionDialog
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.ui.icons.P1Icons

/** True while a vault transfer runs; menus, sheets and dialogs then disable Lock, Unlock and Delete. */
val LocalTransferRunning = androidx.compose.runtime.compositionLocalOf { false }

fun VideoAction.icon(): ImageVector = when (this) {
    VideoAction.Play -> P1Icons.Play
    VideoAction.PlayNext -> P1Icons.PlayNext
    VideoAction.AddToQueue -> P1Icons.AddToQueue
    VideoAction.Share -> P1Icons.Share
    VideoAction.Copy -> P1Icons.CopyTo
    VideoAction.Move -> P1Icons.MoveTo
    VideoAction.Lock -> P1Icons.Lock
    VideoAction.Unlock -> P1Icons.LockOpen
    VideoAction.Rename -> P1Icons.Edit
    VideoAction.Details -> P1Icons.Info
    VideoAction.Delete -> P1Icons.Delete
    VideoAction.Select -> P1Icons.SelectItems
}

/** The icon of [action]; Play is the oneplayer mark (base in [tint], accent in the theme primary), the rest are stroke icons in [tint]. */
@Composable
fun ActionIcon(action: VideoAction, tint: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 24.dp) {
    if (action == VideoAction.Play) OnePlayMark(modifier, size, base = tint)
    else Icon(action.icon(), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/**
 * Runs a [VideoAction] for the given ids: the one place every menu, the selection bar and its sheet end up in.
 * Dialog actions only post a request; [VideoActionDialogs] shows it.
 */
class VideoActionPerformer(
    private val viewModel: MainViewModel,
    private val context: Context,
    private val onPlay: (String) -> Unit
) {
    fun perform(action: VideoAction, ids: List<String>, scope: ActionScope, folderTitle: String? = null) {
        if (ids.isEmpty()) return
        when (action) {
            VideoAction.Play -> onPlay(ids.first())
            VideoAction.PlayNext -> viewModel.queueVideos(ids, playNext = true)
            VideoAction.AddToQueue -> viewModel.queueVideos(ids, playNext = false)
            VideoAction.Share -> viewModel.shareVideos(context, ids)
            VideoAction.Copy -> viewModel.showActionDialog(ActionDialog.CopyMove(FileOp.COPY, ids))
            VideoAction.Move ->
                if (viewModel.currentPlayingId() in ids) {
                    Toast.makeText(context, "Stop playback before moving this video", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.showActionDialog(ActionDialog.CopyMove(FileOp.MOVE, ids))
                }
            // Locking a whole folder asks first (count, size); single and selected videos lock at once
            VideoAction.Lock ->
                if (scope == ActionScope.Folder) viewModel.showActionDialog(ActionDialog.LockFolder(ids, folderTitle ?: ""))
                else viewModel.lockVideos(ids)
            VideoAction.Unlock -> viewModel.unlockVideos(ids)
            // The video the player holds (it may play in the background) cannot be renamed under it
            VideoAction.Rename -> if (ids.size == 1) {
                if (viewModel.currentPlayingId() == ids[0]) {
                    Toast.makeText(context, "Stop playback before renaming this video", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.showActionDialog(ActionDialog.Rename(ids[0]))
                }
            }
            VideoAction.Details -> viewModel.showActionDialog(ActionDialog.Details(ids, folderTitle))
            VideoAction.Delete -> viewModel.showActionDialog(ActionDialog.Delete(ids, fromVault = scope == ActionScope.Vault))
            VideoAction.Select -> viewModel.selectVideos(ids)
        }
    }
}

@Composable
fun rememberVideoActionPerformer(viewModel: MainViewModel, onPlay: (String) -> Unit): VideoActionPerformer {
    val context = LocalContext.current
    val latestOnPlay by rememberUpdatedState(onPlay)
    return remember(viewModel, context) { VideoActionPerformer(viewModel, context) { latestOnPlay(it) } }
}

/** The item popup menu: Surface-tier frosted dropdown listing [candidates] that are available for [actionContext]. */
@Composable
fun VideoActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    actionContext: ActionContext,
    onAction: (VideoAction) -> Unit,
    modifier: Modifier = Modifier,
    candidates: List<VideoAction> = ItemMenuActions,
    offset: DpOffset = DpOffset(0.dp, 0.dp)
) {
    val running = LocalTransferRunning.current
    val actions = remember(actionContext, candidates, running) { availableActions(candidates, actionContext.copy(transferRunning = running)) }
    // Dialog actions run once the menu has faded out, so the dialog does not open over a half-closed popup
    var pending by remember { mutableStateOf<VideoAction?>(null) }
    FrostedGlassDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        onDismissFinished = {
            pending?.let(onAction)
            pending = null
        }
    ) {
        ActionMenuItems(actions, actionContext.scope) { action ->
            onDismissRequest()
            if (action.opensDialog) pending = action else onAction(action)
        }
    }
}

/** The menu rows, scrollable when the window is too short for all of them (landscape phones). */
@Composable
private fun ActionMenuItems(actions: List<VideoAction>, scope: ActionScope, onClick: (VideoAction) -> Unit) {
    val maxHeight = (rememberWindowClass().heightDp * 0.6f).dp
    Column(modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
        actions.forEach { action ->
            val destructive = action == VideoAction.Delete
            DropdownMenuItem(
                text = {
                    Text(
                        action.label(scope),
                        color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                },
                leadingIcon = {
                    ActionIcon(action, tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                },
                onClick = { onClick(action) }
            )
        }
    }
}

/** Surface-tier bottom sheet listing the More actions (phones). Picks run after the sheet has slid away. */
@Composable
fun ActionsSheet(
    actionContext: ActionContext,
    onDismissRequest: () -> Unit,
    onAction: (VideoAction) -> Unit,
    candidates: List<VideoAction> = MoreSheetActions
) {
    val running = LocalTransferRunning.current
    val actions = remember(actionContext, candidates, running) { availableActions(candidates, actionContext.copy(transferRunning = running)) }
    var pending by remember { mutableStateOf<VideoAction?>(null) }
    FrostedGlassBottomSheet(
        onDismissRequest = {
            onDismissRequest()
            pending?.let(onAction)
            pending = null
        },
        secure = actionContext.scope == ActionScope.Vault
    ) { close ->
        actions.forEach { action ->
            val destructive = action == VideoAction.Delete
            val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        pending = action
                        close()
                    }
                    .padding(horizontal = 16.dp)
                    .heightIn(min = 52.dp)
            ) {
                ActionIcon(action, tint = tint, size = 22.dp)
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    action.label(actionContext.scope),
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

/**
 * Simple frosted bottom sheet in its own window: Surface tier, slides up at Emphasized and fades, closes on a tap
 * outside or back. [content] gets a `close` that plays the exit animation; [onDismissRequest] fires once it is gone.
 */
@Composable
fun FrostedGlassBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    secure: Boolean = false,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    val motion = rememberMotion()
    val transitionState = remember { MutableTransitionState(false).apply { targetState = true } }
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    LaunchedEffect(transitionState.currentState, transitionState.targetState) {
        if (!transitionState.currentState && !transitionState.targetState) currentOnDismiss()
    }
    val transition = rememberTransition(transitionState, label = "sheet")
    val progress by transition.animateFloat(
        transitionSpec = { if (targetState) motion.emphasizedEnter() else motion.emphasizedExit() },
        label = "sheetProgress"
    ) { if (it) 1f else 0f }
    val close: () -> Unit = { transitionState.targetState = false }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit
        )
    ) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.let { window ->
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setWindowAnimations(0)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .plainClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = modifier
                    .widthIn(max = DialogMaxWidth)
                    .fillMaxWidth()
                    .padding(8.dp)
                    .graphicsLayer {
                        alpha = progress
                        translationY = (1f - progress) * size.height * 0.5f
                    }
                    .frostedGlass(
                        hazeState = LocalHazeState.current,
                        tier = GlassTier.Surface,
                        shape = RoundedCornerShape(24.dp)
                    )
                    // Taps inside the sheet must not reach the close-on-outside-tap layer behind it
                    .plainClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                content(close)
            }
        }
    }
}
