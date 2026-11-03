package com.player1.app.ui.components

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.player1.app.model.VideoItem
import com.player1.app.transfer.FileOp
import com.player1.app.transfer.LibraryTransferText
import com.player1.app.transfer.TransferDestination
import com.player1.app.transfer.TransferRules
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.haptics.Button
import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.ui.icons.P1Icons
import com.player1.app.viewmodel.FolderEntry
import com.player1.app.viewmodel.MainViewModel

/** A readable name for a folder picked with the system picker: the last segment of its tree document id. */
private fun treeLabel(uri: Uri): String {
    val id = try { DocumentsContract.getTreeDocumentId(uri) } catch (_: IllegalArgumentException) { "" }
    return id.substringAfterLast(':').substringAfterLast('/').ifEmpty { "Selected folder" }
}

/**
 * Surface-tier sheet for Copy to / Move to: the library's folders, "Choose another folder" (system folder picker) and
 * "New folder" (inside Movies), the chosen path spelled out, and a Copy here / Move here button.
 */
@Composable
fun TransferDestinationSheet(
    viewModel: MainViewModel,
    op: FileOp,
    videos: List<VideoItem>,
    onDismiss: () -> Unit
) {
    val folders by viewModel.libraryFolderList.collectAsStateWithLifecycle()
    val excluded by viewModel.excludedFolders.collectAsStateWithLifecycle()
    val ids = remember(videos) { videos.map { it.id } }
    val suggestions = remember(folders, excluded, ids, op) { viewModel.libraryFolderSuggestions(op, ids, folders, excluded) }
    DestinationSheet(
        viewModel = viewModel,
        title = LibraryTransferText.sheetTitle(op, videos.size),
        confirmLabel = LibraryTransferText.confirmLabel(op),
        hint = null,
        suggestions = suggestions,
        validate = { viewModel.destinationError(op, ids, it) },
        onConfirm = { viewModel.transferVideos(op, ids, it) },
        onDismiss = onDismiss
    )
}

/** The same sheet for moving whole folders: each keeps its name and subfolders inside the chosen folder. */
@Composable
fun FolderMoveSheet(
    viewModel: MainViewModel,
    folderPaths: List<String>,
    onDismiss: () -> Unit
) {
    val folders by viewModel.libraryFolderList.collectAsStateWithLifecycle()
    val excluded by viewModel.excludedFolders.collectAsStateWithLifecycle()
    val suggestions = remember(folders, excluded, folderPaths) { viewModel.folderMoveSuggestions(folders, excluded, folderPaths) }
    DestinationSheet(
        viewModel = viewModel,
        title = LibraryTransferText.folderSheetTitle(folderPaths.size),
        confirmLabel = LibraryTransferText.confirmLabel(FileOp.MOVE),
        hint = "Each folder keeps its name and subfolders. A folder with the same name is merged; nothing is overwritten.",
        suggestions = suggestions,
        validate = { viewModel.folderMoveError(folderPaths, it) },
        onConfirm = { viewModel.moveFolders(folderPaths, it) },
        onDismiss = onDismiss
    )
}

@Composable
private fun DestinationSheet(
    viewModel: MainViewModel,
    title: String,
    confirmLabel: String,
    hint: String?,
    suggestions: List<FolderEntry>,
    validate: (TransferDestination) -> String?,
    onConfirm: (TransferDestination) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()

    // Saveable so a rotation keeps the choice
    var selectedPath by rememberSaveable { mutableStateOf<String?>(null) }
    var treeUri by rememberSaveable { mutableStateOf<String?>(null) }
    var treeName by rememberSaveable { mutableStateOf("") }
    var newFolderOpen by rememberSaveable { mutableStateOf(false) }

    val destination: TransferDestination? = when {
        treeUri != null -> TransferDestination.Tree(Uri.parse(treeUri), treeName)
        selectedPath != null -> TransferDestination.Folder(selectedPath!!)
        else -> null
    }
    val error = destination?.let(validate)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = treeUriToFolderPath(context, uri, primaryStorageRoot(context))
            when (val d = viewModel.destinationForTree(uri, treeLabel(uri), path)) {
                is TransferDestination.Folder -> {
                    selectedPath = d.path
                    treeUri = null
                }
                is TransferDestination.Tree -> {
                    selectedPath = null
                    treeUri = d.uri.toString()
                    treeName = d.label
                }
            }
        }
    }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) { close ->
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
        )
        val listMax = (rememberWindowClass().heightDp * 0.34f).dp
        LazyColumn(modifier = Modifier.heightIn(max = listMax)) {
            // A folder chosen with the picker or created here is not in the library list yet: show it first
            val extra = selectedPath?.takeIf { p -> suggestions.none { it.path == p } }
            if (extra != null) {
                item(key = "picked:$extra") {
                    FolderRow(extra.substringAfterLast('/').ifEmpty { extra }, extra, selected = true) { }
                }
            }
            if (treeUri != null) {
                item(key = "picked-tree") { FolderRow(treeName, "Chosen with the folder picker", selected = true) { } }
            }
            items(suggestions, key = { it.path }) { folder ->
                val count = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos"
                FolderRow(
                    name = folder.path.substringAfterLast('/').ifEmpty { folder.path },
                    detail = "${folder.path} · $count",
                    selected = treeUri == null && selectedPath == folder.path
                ) {
                    selectedPath = folder.path
                    treeUri = null
                }
            }
        }
        ActionRow(P1Icons.FolderOpen, "Choose another folder") { picker.launch(null) }
        ActionRow(P1Icons.FolderAdd, "New folder") { newFolderOpen = true }

        val shown = when (destination) {
            is TransferDestination.Folder -> destination.path
            is TransferDestination.Tree -> destination.label
            null -> "Pick a folder"
        }
        Text(
            shown,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
        )
        hint?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
            )
        }
        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            TextButton(onClick = close) { Text("Cancel") }
            Button(
                enabled = destination != null && error == null && !LocalTransferRunning.current,
                onClick = {
                    if (destination != null) onConfirm(destination)
                    close()
                }
            ) { Text(confirmLabel) }
        }
    }

    if (newFolderOpen) {
        NewFolderDialog(
            onCreate = { name ->
                newFolderOpen = false
                selectedPath = viewModel.newFolderDestination(name).path
                treeUri = null
                haptics.confirm()
            },
            onDismiss = { newFolderOpen = false }
        )
    }
}

@Composable
private fun FolderRow(name: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name, maxLines = 1) },
        supportingContent = { Text(detail, maxLines = 1) },
        leadingContent = { Icon(P1Icons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = {
            if (selected) Icon(P1Icons.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    )
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .heightIn(min = 48.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

/** Asks for a folder name; the folder is created inside Movies when the copy or move starts. */
@Composable
private fun NewFolderDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val error = if (name.isEmpty()) null else TransferRules.folderNameError(name)
    val valid = name.isNotBlank() && error == null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                isError = error != null,
                label = { Text("Created in Movies") },
                supportingText = error?.let { e -> { Text(e) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onCreate(name.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = { Button(onClick = { onCreate(name.trim()) }, enabled = valid) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
