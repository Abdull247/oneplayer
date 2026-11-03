package com.player1.app.viewmodel

import com.player1.app.transfer.FileOp

/** A dialog shown by the shared action dialogs; ids are looked up at display time, so a vanished video closes it. */
sealed interface ActionDialog {
    /** Details of one or more videos; [title] names the folder when the ids are a folder's videos. */
    data class Details(val ids: List<String>, val title: String? = null) : ActionDialog
    data class Delete(val ids: List<String>, val fromVault: Boolean) : ActionDialog
    data class Rename(val id: String) : ActionDialog
    /** Confirmation before locking a whole folder into the vault. */
    data class LockFolder(val ids: List<String>, val folderName: String) : ActionDialog
    /** The destination picker for Copy to / Move to. */
    data class CopyMove(val op: FileOp, val ids: List<String>) : ActionDialog
    /** The destination picker for moving whole folders (with their subfolders). */
    data class MoveFolders(val paths: List<String>) : ActionDialog
    /** Confirmation before deleting every video in the folders. */
    data class DeleteFolders(val paths: List<String>) : ActionDialog
}

enum class LibraryViewMode { GRID, LIST }
enum class LibrarySortMode { DATE, NAME, SIZE, TYPE }
enum class LibraryTab { ALL_VIDEOS, FOLDERS, ALL_FOLDERS }
enum class SortDirection { ASCENDING, DESCENDING }

// New installs: by name, low to high (natural order); a stored choice always wins
val DEFAULT_SORT_MODE = LibrarySortMode.NAME
val DEFAULT_SORT_DIRECTION = SortDirection.ASCENDING
