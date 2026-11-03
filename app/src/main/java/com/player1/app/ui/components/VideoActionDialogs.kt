package com.player1.app.ui.components

import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.player1.app.model.VideoItem
import com.player1.app.transfer.FolderTransfer
import com.player1.app.transfer.LibraryTransferText
import com.player1.app.viewmodel.ActionDialog
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.viewmodel.RenameCheck
import com.player1.app.viewmodel.checkRename
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** Vault content is kept out of screenshots and Recents in the dialog windows too. */
private fun dialogProperties(secure: Boolean) =
    DialogProperties(securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)

/**
 * Shows the dialog requested through [MainViewModel.showActionDialog] (details, delete confirmation, rename).
 * Composed once, in the shell, so every menu and the selection bar share the same three dialogs.
 */
@Composable
fun VideoActionDialogs(viewModel: MainViewModel) {
    val dialog by viewModel.actionDialog.collectAsStateWithLifecycle()
    val allVideos by viewModel.allVideos.collectAsStateWithLifecycle()
    val vaultVideos by viewModel.vaultVideos.collectAsStateWithLifecycle()
    val request = dialog ?: return
    val dismiss = viewModel::dismissActionDialog
    if (request is ActionDialog.MoveFolders || request is ActionDialog.DeleteFolders) {
        FolderActionDialog(viewModel, request, dismiss)
        return
    }

    val ids = when (request) {
        is ActionDialog.Details -> request.ids
        is ActionDialog.Delete -> request.ids
        is ActionDialog.Rename -> listOf(request.id)
        is ActionDialog.LockFolder -> request.ids
        is ActionDialog.CopyMove -> request.ids
        is ActionDialog.MoveFolders, is ActionDialog.DeleteFolders -> emptyList()
    }
    val videos = remember(request, allVideos, vaultVideos) {
        val wanted = ids.toSet()
        allVideos.filter { it.id in wanted } + vaultVideos.filter { it.id in wanted }
    }
    // The videos vanished (deleted, vault locked again): nothing left to show
    if (videos.isEmpty()) {
        LaunchedEffect(request) { dismiss() }
        return
    }
    val secure = videos.any { it.isLocked }

    when (request) {
        is ActionDialog.Details -> DetailsDialog(videos, request.title, secure, dismiss)
        is ActionDialog.Delete -> DeleteConfirmDialog(
            videos = videos,
            fromVault = request.fromVault,
            secure = secure,
            onConfirm = {
                dismiss()
                viewModel.deleteVideos(request.ids, fromVault = request.fromVault) { viewModel.clearSelection() }
            },
            onDismiss = dismiss
        )
        is ActionDialog.LockFolder -> {
            val total = videos.sumOf { it.sizeBytes }
            FrostedGlassAlertDialog(
                onDismissRequest = dismiss,
                title = { Text(lockFolderTitle(videos.size, total)) },
                text = { Text("They will be hidden in the vault and removed from the library until you unlock them.") },
                confirmButton = {
                    Button(enabled = !LocalTransferRunning.current, onClick = {
                        dismiss()
                        viewModel.lockVideos(request.ids)
                    }) { Text("Lock") }
                },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
            )
        }
        is ActionDialog.CopyMove -> TransferDestinationSheet(viewModel, request.op, videos, dismiss)
        is ActionDialog.MoveFolders, is ActionDialog.DeleteFolders -> Unit
        is ActionDialog.Rename -> {
            val video = videos.first()
            val parent = File(video.path).parent
            val siblings = remember(allVideos, parent) {
                allVideos.filter { File(it.path).parent == parent }.map { File(it.path).name }
            }
            RenameDialog(
                video = video,
                siblingFileNames = siblings,
                onConfirm = { baseName ->
                    dismiss()
                    viewModel.renameVideo(video.id, baseName)
                    viewModel.clearSelection()
                },
                onDismiss = dismiss
            )
        }
    }
}

/** Move or delete of whole folders: the videos inside (subfolders included) are counted from the library as it is now. */
@Composable
private fun FolderActionDialog(viewModel: MainViewModel, request: ActionDialog, dismiss: () -> Unit) {
    val visible by viewModel.filteredVideos.collectAsStateWithLifecycle()
    val paths = when (request) {
        is ActionDialog.MoveFolders -> request.paths
        is ActionDialog.DeleteFolders -> request.paths
        else -> return
    }
    val videoCount = remember(paths, visible) { FolderTransfer.videosUnder(paths, visible).size }
    // Nothing left in these folders (deleted, excluded meanwhile): nothing to ask about
    if (videoCount == 0) {
        LaunchedEffect(request) { dismiss() }
        return
    }
    if (request is ActionDialog.MoveFolders) {
        FolderMoveSheet(viewModel, paths, dismiss)
        return
    }
    FrostedGlassAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(LibraryTransferText.deleteFoldersTitle(paths.size, videoCount)) },
        text = {
            Text(
                buildString {
                    append("The videos in them, subfolders included, are deleted from storage for good. This cannot be undone.")
                    append("\n\nFolders left empty are removed.")
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        append("\n\nAndroid will ask you to confirm.")
                    }
                }
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    dismiss()
                    viewModel.deleteFolders(paths) { viewModel.clearSelection() }
                },
                enabled = !LocalTransferRunning.current,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}

@Composable
fun DetailsDialog(videos: List<VideoItem>, title: String?, secure: Boolean, onDismiss: () -> Unit) {
    val rows = remember(videos, title) {
        if (videos.size == 1 && title == null) {
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            singleDetailRows(videos[0]) { format.format(it) }
        } else {
            multiDetailRows(videos, title)
        }
    }
    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        properties = dialogProperties(secure),
        title = { Text("Details") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                rows.forEach { row ->
                    Column {
                        Text(row.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(row.value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun DeleteConfirmDialog(
    videos: List<VideoItem>,
    fromVault: Boolean,
    secure: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val total = remember(videos) { videos.sumOf { it.sizeBytes } }
    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        properties = dialogProperties(secure),
        title = { Text(deleteTitle(videos.size, total)) },
        text = {
            Text(
                buildString {
                    if (videos.size == 1) append("\"${videos[0].title}\"\n\n")
                    append(if (fromVault) "Deleted from the vault for good." else "Deleted from storage for good.")
                    append(" This cannot be undone.")
                    if (!fromVault && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        append("\n\nAndroid will ask you to confirm.")
                    }
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !LocalTransferRunning.current,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun RenameDialog(
    video: VideoItem,
    siblingFileNames: Collection<String>,
    onConfirm: (baseName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val file = remember(video.path) { File(video.path) }
    val baseName = file.nameWithoutExtension
    val extension = file.extension
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(baseName, TextRange(0, baseName.length)))
    }
    val check = checkRename(text.text, baseName, extension, siblingFileNames)
    val valid = check as? RenameCheck.Valid
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                isError = check is RenameCheck.Invalid,
                suffix = if (extension.isNotEmpty()) ({ Text(".$extension") }) else null,
                supportingText = (check as? RenameCheck.Invalid)?.let { invalid -> { Text(invalid.reason) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { valid?.let { onConfirm(it.baseName) } }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = {
            Button(onClick = { valid?.let { onConfirm(it.baseName) } }, enabled = valid != null) { Text("Rename") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
