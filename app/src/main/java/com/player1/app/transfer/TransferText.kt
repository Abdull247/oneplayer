package com.player1.app.transfer

/** Progress of a library copy/move. [copying] turns true once bytes are really copied; the bar shows only then. */
sealed interface LibraryTransferState {
    data object Idle : LibraryTransferState

    data class Working(
        val op: FileOp,
        val index: Int,
        val total: Int,
        val bytesDone: Long,
        val bytesTotal: Long,
        val copying: Boolean
    ) : LibraryTransferState
}

/** User-facing wording for copy/move. Success is a single word; only failures say more. */
object LibraryTransferText {
    fun title(op: FileOp): String = if (op == FileOp.COPY) "Copying" else "Moving"

    private fun past(op: FileOp): String = if (op == FileOp.COPY) "Copied" else "Moved"

    /** "Copy 3 videos to" */
    fun sheetTitle(op: FileOp, count: Int): String =
        "${if (op == FileOp.COPY) "Copy" else "Move"} $count ${if (count == 1) "video" else "videos"} to"

    /** "Move 3 folders to" */
    fun folderSheetTitle(count: Int): String = "Move $count ${if (count == 1) "folder" else "folders"} to"

    /** "Delete 3 folders with 41 videos?" */
    fun deleteFoldersTitle(folders: Int, videos: Int): String =
        "Delete $folders ${if (folders == 1) "folder" else "folders"} with $videos ${if (videos == 1) "video" else "videos"}?"

    /** The message after a folder delete: [left] folders were not removed (they still hold files, or access is missing). */
    fun foldersDeleted(ok: Int, failed: Int, left: Int): String {
        val tail = if (left > 0) ", $left ${if (left == 1) "folder" else "folders"} left in place" else ""
        return when {
            ok > 0 && failed == 0 -> "Deleted $ok ${if (ok == 1) "video" else "videos"}$tail"
            ok > 0 -> "$ok deleted, $failed not deleted$tail"
            else -> "No videos were deleted"
        }
    }

    fun confirmLabel(op: FileOp): String = if (op == FileOp.COPY) "Copy here" else "Move here"

    fun percent(done: Long, total: Long): Int = if (total <= 0L) 0 else ((done.coerceIn(0L, total) * 100L) / total).toInt()

    /** "2 of 5 · 41%" */
    fun progress(index: Int, total: Int, done: Long, bytesTotal: Long): String =
        "${index.coerceAtLeast(1)} of $total · ${percent(done, bytesTotal)}%"

    fun reasonText(reason: TransferFailure): String = when (reason) {
        TransferFailure.NO_SPACE -> "not enough space"
        TransferFailure.SOURCE_GONE -> "file missing"
        TransferFailure.IO -> "read or write error"
        TransferFailure.VERIFY -> "copy could not be verified"
        TransferFailure.PERMISSION -> "no access to that folder"
    }

    private fun why(reasons: Map<TransferFailure, Int>): String =
        reasons.entries.sortedByDescending { it.value }.joinToString(", ") { reasonText(it.key) }

    /** The one message after a run. Brief on success, specific on failure. */
    fun summary(o: TransferOutcome): String {
        val verb = past(o.op)
        return when {
            o.cancelled -> if (o.done > 0) "Cancelled, $verb ${o.done}" else "Cancelled"
            o.failed > 0 && o.done > 0 -> "$verb ${o.done}, ${o.failed} failed (${why(o.reasons)})"
            o.failed > 0 -> "${o.failed} failed (${why(o.reasons)})"
            o.keptOriginals > 0 -> "Copied, but ${o.keptOriginals} ${if (o.keptOriginals == 1) "original" else "originals"} could not be removed"
            o.done == 0 && o.skipped > 0 -> "Already in that folder"
            else -> verb
        }
    }

    /** After the system delete consent of a move: [failed] originals stayed, so those videos now exist twice. */
    fun afterDelete(o: TransferOutcome, failed: Int): String {
        val base = if (o.failed > 0 || o.cancelled) summary(o) else null
        val tail = if (failed > 0) "Copied, but $failed ${if (failed == 1) "original" else "originals"} not removed" else null
        return listOfNotNull(base, tail).joinToString(". ").ifEmpty { "Moved" }
    }
}
