package com.player1.app.ui.components

import java.util.Locale

/**
 * The one list of things a user can do with videos. Grid, list, folder and vault items and the selection bar all
 * draw their menus from it, filtered by [isAvailable]; nothing here depends on Compose or Android.
 */
enum class VideoAction(
    /** True when the action opens a dialog: menus run it after they have faded out. */
    val opensDialog: Boolean = false
) {
    Play,
    PlayNext,
    AddToQueue,
    Share,
    Copy(opensDialog = true),
    Move(opensDialog = true),
    Lock,
    Unlock,
    Rename(opensDialog = true),
    Details(opensDialog = true),
    Delete(opensDialog = true),
    Select
}

/** Where the target lives: it decides which actions make sense (vault videos never share, folders only lock/select). */
enum class ActionScope { Library, Vault, Folder }

/**
 * What an action would apply to. [count] is the number of videos (a folder's video count for [ActionScope.Folder]);
 * [inSelectionBar] is true for the selection bar and its More sheet, where the targets are already selected.
 */
data class ActionContext(
    val scope: ActionScope,
    val count: Int = 1,
    val inSelectionBar: Boolean = false,
    /** True while a vault or copy/move transfer runs: Lock, Unlock, Delete, Copy and Move are unavailable. */
    val transferRunning: Boolean = false
)

fun VideoAction.isAvailable(c: ActionContext): Boolean {
    if (c.count < 1) return false
    if (c.transferRunning && (this == VideoAction.Lock || this == VideoAction.Unlock || this == VideoAction.Delete ||
            this == VideoAction.Copy || this == VideoAction.Move)) return false
    val single = c.count == 1
    return when (c.scope) {
        ActionScope.Folder -> when (this) {
            VideoAction.Lock, VideoAction.Details -> true
            VideoAction.Select -> !c.inSelectionBar
            else -> false
        }
        // Vault videos stay inside the app: no share, queue or rename; they leave only through Unlock or Delete
        ActionScope.Vault -> when (this) {
            VideoAction.Play -> single && !c.inSelectionBar
            VideoAction.Unlock, VideoAction.Details, VideoAction.Delete -> true
            VideoAction.Select -> !c.inSelectionBar
            else -> false
        }
        ActionScope.Library -> when (this) {
            VideoAction.Play -> single && !c.inSelectionBar
            VideoAction.PlayNext, VideoAction.AddToQueue, VideoAction.Share, VideoAction.Copy, VideoAction.Move,
            VideoAction.Lock, VideoAction.Details, VideoAction.Delete -> true
            VideoAction.Rename -> single
            VideoAction.Select -> !c.inSelectionBar
            VideoAction.Unlock -> false
        }
    }
}

/** Order of the per-item popup menu (grid, list and vault items). Lock and Unlock never both apply. */
val ItemMenuActions: List<VideoAction> = listOf(
    VideoAction.Play, VideoAction.PlayNext, VideoAction.AddToQueue, VideoAction.Share,
    VideoAction.Copy, VideoAction.Move, VideoAction.Lock, VideoAction.Unlock, VideoAction.Rename, VideoAction.Details,
    VideoAction.Delete, VideoAction.Select
)

/** Order of the folder item menu. */
val FolderMenuActions: List<VideoAction> = listOf(VideoAction.Select, VideoAction.Lock, VideoAction.Details)

/** What the selection bar's More button offers (the bar itself shows Share, Lock/Unlock and Delete). */
val MoreSheetActions: List<VideoAction> = listOf(
    VideoAction.Copy, VideoAction.Move, VideoAction.Details, VideoAction.Rename, VideoAction.PlayNext, VideoAction.AddToQueue
)

fun availableActions(candidates: List<VideoAction>, context: ActionContext): List<VideoAction> =
    candidates.filter { it.isAvailable(context) }

fun VideoAction.label(scope: ActionScope): String = when (this) {
    VideoAction.Play -> "Play"
    VideoAction.PlayNext -> "Play next"
    VideoAction.AddToQueue -> "Add to queue"
    VideoAction.Share -> "Share"
    VideoAction.Copy -> "Copy to…"
    VideoAction.Move -> "Move to…"
    VideoAction.Lock -> if (scope == ActionScope.Folder) "Lock folder" else "Add to Vault"
    VideoAction.Unlock -> "Unlock from Vault"
    VideoAction.Rename -> "Rename"
    VideoAction.Details -> "Details"
    VideoAction.Delete -> "Delete"
    VideoAction.Select -> "Select"
}

/** Binary-unit size, one decimal from KB up ("1.2 GB"); plain bytes below 1 KB. */
fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes < 1024) return "${bytes.coerceAtLeast(0)} B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(locale, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(locale, "%.1f MB", mb)
    return String.format(locale, "%.1f GB", mb / 1024.0)
}

private const val NBSP = ' '

/** "Delete 3 videos (1.2 GB)?" with a no-break space inside the size, so a wrapped title never splits "20.7 / MB". */
fun deleteTitle(count: Int, totalBytes: Long, locale: Locale = Locale.getDefault()): String =
    "Delete $count ${if (count == 1) "video" else "videos"} (${formatBytes(totalBytes, locale).replace(' ', NBSP)})?"

/** "Move 12 videos (1.2 GB) to the vault?" */
fun lockFolderTitle(count: Int, totalBytes: Long, locale: Locale = Locale.getDefault()): String =
    "Move $count ${if (count == 1) "video" else "videos"} (${formatBytes(totalBytes, locale).replace(' ', NBSP)}) to the vault?"

/** "1:02:03" or "02:03". */
fun formatDurationMs(ms: Long, locale: Locale = Locale.getDefault()): String {
    val totalSecs = (ms / 1000).coerceAtLeast(0)
    val hours = totalSecs / 3600
    val minutes = (totalSecs % 3600) / 60
    val seconds = totalSecs % 60
    return if (hours > 0) String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(locale, "%02d:%02d", minutes, seconds)
}
