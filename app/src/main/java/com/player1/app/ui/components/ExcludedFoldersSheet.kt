package com.player1.app.ui.components

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.viewmodel.PRIMARY_STORAGE_ROOT
import com.player1.app.viewmodel.treeDocumentIdToPath
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.player1.app.ui.haptics.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.viewmodel.excludingFolder
import com.player1.app.viewmodel.normalizeFolderPath

/** Mount path of the current user's primary storage ("/storage/emulated/N"). */
internal fun primaryStorageRoot(context: Context): String {
    val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.getSystemService(StorageManager::class.java)?.primaryStorageVolume?.directory
    } else {
        @Suppress("DEPRECATION")
        android.os.Environment.getExternalStorageDirectory()
    }
    return dir?.absolutePath ?: PRIMARY_STORAGE_ROOT
}

/** Filesystem path of a folder picked with the tree picker, or null when it cannot be mapped (unknown volume, cloud provider). */
internal fun treeUriToFolderPath(context: Context, uri: Uri, primaryRoot: String): String? {
    val docId = try {
        DocumentsContract.getTreeDocumentId(uri)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return treeDocumentIdToPath(docId, primaryRoot) { uuid ->
        val volumes = context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()
        val volume = volumes.firstOrNull { it.uuid.equals(uuid, ignoreCase = true) }
        when {
            volume == null -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> volume.directory?.absolutePath
            else -> "/storage/${volume.uuid}".takeIf { File(it).isDirectory }
        }
    }
}

/**
 * Surface-tier sheet listing the device's video folders with a switch each. A switched-on folder is hidden from the
 * library (its files stay untouched); its sub-folders follow it. "Clear all" empties the list.
 */
@Composable
fun ExcludedFoldersSheet(viewModel: MainViewModel, onDismiss: () -> Unit) {
    val folders by viewModel.libraryFolderList.collectAsStateWithLifecycle()
    val excluded by viewModel.excludedFolders.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val haptics = rememberHaptics()
    var pickError by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val primaryRoot = primaryStorageRoot(context)
            val path = treeUriToFolderPath(context, uri, primaryRoot)
            if (path == null) {
                pickError = "This location can't be excluded"
                haptics.reject()
            } else if (path == normalizeFolderPath(primaryRoot)) {
                pickError = "Can't exclude the whole storage"
                haptics.reject()
            } else {
                pickError = null
                viewModel.setFolderExcluded(path, true)
                haptics.confirm()
            }
        }
    }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) { _ ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
        ) {
            Text("Excluded folders", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Row {
                TextButton(onClick = { pickError = null; picker.launch(null) }) { Text("Add folder") }
                TextButton(onClick = { viewModel.clearExcludedFolders() }, enabled = excluded.isNotEmpty()) { Text("Clear all") }
            }
        }
        pickError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )
        }
        if (folders.isEmpty()) {
            Text(
                "No video folders found",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(folders, key = { it.path }) { folder ->
                    val coveredBy = excludingFolder(folder.path, excluded)
                    val own = coveredBy != null && normalizeFolderPath(coveredBy) == folder.path
                    val inherited = coveredBy != null && !own
                    val count = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos"
                    ListItem(
                        headlineContent = { Text(folder.path.substringAfterLast('/').ifEmpty { folder.path }) },
                        supportingContent = {
                            Text(if (inherited) "Hidden with ${coveredBy.substringAfterLast('/')}" else "${folder.path} · $count")
                        },
                        trailingContent = {
                            P1Switch(
                                checked = coveredBy != null,
                                enabled = !inherited,
                                onCheckedChange = { viewModel.setFolderExcluded(folder.path, it) },
                                semanticsFromParent = true
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.toggleable(
                            value = coveredBy != null,
                            enabled = !inherited,
                            role = androidx.compose.ui.semantics.Role.Switch,
                            onValueChange = { viewModel.setFolderExcluded(folder.path, it) }
                        )
                    )
                }
            }
        }
    }
}
