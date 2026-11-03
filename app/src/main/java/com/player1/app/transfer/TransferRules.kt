package com.player1.app.transfer

import com.player1.app.vault.SpacePolicy
import com.player1.app.viewmodel.FolderEntry
import com.player1.app.viewmodel.excludingFolder
import com.player1.app.viewmodel.normalizeFolderPath
import com.player1.app.viewmodel.parentFolderOf

/** Copy leaves the original; move takes it away. */
enum class FileOp { COPY, MOVE }

sealed interface DestinationCheck {
    data object Ok : DestinationCheck
    data class Rejected(val reason: String) : DestinationCheck
}

/** Pure rules for library copy/move: where a destination may be, which sources need work, space and folder names. */
object TransferRules {
    /** Free space kept after a copy; smaller than the vault's, since these copies are usually small. */
    const val COPY_MARGIN_BYTES = 64L * 1024 * 1024

    private const val MAX_FOLDER_NAME_BYTES = 255
    private val RESERVED_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    /** Error text for a typed new-folder name, or null when it is usable. */
    fun folderNameError(input: String): String? {
        val name = input.trim()
        if (name.isEmpty()) return "Name cannot be empty"
        if (name == "." || name == "..") return "Invalid name"
        if (name.any { it in RESERVED_CHARS || it.code < 0x20 || it.code == 0x7f }) return "Name cannot contain / \\ : * ? \" < > |"
        // A dot folder is hidden from the library, so the copy would seem to vanish
        if (name.startsWith(".")) return "Name cannot start with a dot"
        if (name.toByteArray(Charsets.UTF_8).size > MAX_FOLDER_NAME_BYTES) return "Name is too long"
        return null
    }

    private fun isUnder(path: String, root: String): Boolean {
        val r = normalizeFolderPath(root)
        return r.isNotEmpty() && (path == r || path.startsWith("$r/"))
    }

    /**
     * Whether [destFolder] can receive files. [blockedRoots] are folders the app must never write into (its own private
     * folders, the vault); other apps' Android/data and Android/obb folders are refused by name.
     */
    fun checkDestination(destFolder: String, blockedRoots: Collection<String>): DestinationCheck {
        val dest = normalizeFolderPath(destFolder)
        if (dest.isEmpty() || !dest.startsWith("/")) return DestinationCheck.Rejected("Invalid folder")
        val segments = dest.split('/')
        if (".." in segments || "." in segments) return DestinationCheck.Rejected("Invalid folder")
        if (segments.zipWithNext().any { (a, b) -> a == "Android" && (b == "data" || b == "obb") }) {
            return DestinationCheck.Rejected("Apps' private folders can't be used")
        }
        if (blockedRoots.any { isUnder(dest, it) }) return DestinationCheck.Rejected("This folder can't be used")
        return DestinationCheck.Ok
    }

    /**
     * Splits [sourcePaths] into the files that need work and those that already sit in [destFolder] (a move there is a
     * no-op). A copy into the folder it comes from is allowed: it makes "name (1).ext".
     */
    fun partition(op: FileOp, destFolder: String, sourcePaths: List<String>): Pair<List<String>, List<String>> {
        if (op == FileOp.COPY) return sourcePaths to emptyList()
        val dest = normalizeFolderPath(destFolder)
        return sourcePaths.partition { normalizeFolderPath(parentFolderOf(it)) != dest }
    }

    /** Destination check plus the move rule: a move whose files all sit in the folder already is rejected. */
    fun validate(op: FileOp, destFolder: String, sourcePaths: List<String>, blockedRoots: Collection<String>): DestinationCheck {
        val basic = checkDestination(destFolder, blockedRoots)
        if (basic is DestinationCheck.Rejected) return basic
        if (sourcePaths.isEmpty()) return DestinationCheck.Rejected("Nothing to ${if (op == FileOp.COPY) "copy" else "move"}")
        if (partition(op, destFolder, sourcePaths).first.isEmpty()) {
            return DestinationCheck.Rejected(if (sourcePaths.size == 1) "Already in this folder" else "All of them are already in this folder")
        }
        return DestinationCheck.Ok
    }

    /**
     * Library folders offered as destinations: not excluded, not hidden (dot) folders, not a blocked root, and for a move
     * not the folder every selected file already sits in.
     */
    fun suggestedFolders(
        op: FileOp,
        folders: List<FolderEntry>,
        excluded: Set<String>,
        sourcePaths: List<String>,
        blockedRoots: Collection<String>
    ): List<FolderEntry> {
        val parents = sourcePaths.map { normalizeFolderPath(parentFolderOf(it)) }.toSet()
        val current = if (op == FileOp.MOVE && parents.size == 1) parents.first() else null
        return folders.filter { f ->
            val path = normalizeFolderPath(f.path)
            excludingFolder(path, excluded) == null && !path.contains("/.") && path != current &&
                checkDestination(path, blockedRoots) == DestinationCheck.Ok
        }
    }

    /** True when [size] bytes can be written to a volume with [free] bytes available. */
    fun hasSpace(size: Long, free: Long): Boolean = SpacePolicy.fits(size, free, COPY_MARGIN_BYTES)
}
