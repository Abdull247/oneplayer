package com.player1.app.transfer

import com.player1.app.model.VideoItem
import com.player1.app.viewmodel.FolderEntry
import com.player1.app.viewmodel.excludingFolder
import com.player1.app.viewmodel.normalizeFolderPath
import com.player1.app.viewmodel.parentFolderOf
import java.io.File

/**
 * Pure rules for moving and deleting whole folders from the library: which videos a folder holds (subfolders included),
 * where each one lands, which destinations are refused, and which emptied folders may be removed. No Android types.
 *
 * A folder stands for every video below its path, at any depth. Moving /a/Trips into /b puts those videos under
 * /b/Trips and keeps their relative subfolders: /a/Trips/2024/x.mp4 becomes /b/Trips/2024/x.mp4.
 */
object FolderTransfer {
    private val STANDARD_DIRS = setOf(
        "Movies", "DCIM", "Pictures", "Download", "Documents", "Music", "Podcasts", "Ringtones", "Notifications",
        "Alarms", "Audiobooks", "Recordings", "Android"
    )
    private val VOLUME_ROOT = Regex("^/(?:storage/emulated/[0-9]+|sdcard|storage/self/primary|storage/[^/]+|mnt/[^/]+)$")
    private val VOLUME_CHILD = Regex("^/(?:storage/emulated/[0-9]+|sdcard|storage/self/primary|storage/[^/]+|mnt/[^/]+)/([^/]+)$")

    /** True when [path] is [root] or lies below it (whole path segments: "/a/bc" is not inside "/a/b"). */
    fun isSameOrInside(path: String, root: String): Boolean {
        val p = normalizeFolderPath(path)
        val r = normalizeFolderPath(root)
        return r.isNotEmpty() && (p == r || p.startsWith("$r/"))
    }

    /** The folders that matter: duplicates and folders below another selected folder are dropped (their videos come along). */
    fun topLevel(folders: Collection<String>): List<String> {
        val paths = folders.map(::normalizeFolderPath).filter { it.isNotEmpty() }.distinct()
        return paths.filter { p -> paths.none { other -> other != p && isSameOrInside(p, other) } }
    }

    /** Every video that sits in one of [folders] or below it, once each, in the order of [videos]. */
    fun videosUnder(folders: Collection<String>, videos: List<VideoItem>): List<VideoItem> {
        val roots = topLevel(folders)
        if (roots.isEmpty()) return emptyList()
        return videos.filter { v -> roots.any { isSameOrInside(parentFolderOf(v.path), it) } }
    }

    private fun nameOf(folder: String): String = normalizeFolderPath(folder).substringAfterLast('/')

    /** The folder a video of [sourceRoot] goes to: [destFolder]/name of the source, plus the video's subfolders below the source. */
    fun targetFolder(sourceRoot: String, videoFolder: String, destFolder: String): String {
        val root = normalizeFolderPath(sourceRoot)
        val folder = normalizeFolderPath(videoFolder)
        val relative = folder.removePrefix(root).trim('/')
        val base = normalizeFolderPath(destFolder) + "/" + nameOf(root)
        return if (relative.isEmpty()) base else "$base/$relative"
    }

    /** One [TransferItem] per video, each with its own destination folder; [folders] are reduced to their top level first. */
    fun plan(folders: Collection<String>, videos: List<VideoItem>, destFolder: String): List<TransferItem> {
        val roots = topLevel(folders)
        return videos.mapNotNull { v ->
            val folder = normalizeFolderPath(parentFolderOf(v.path))
            val root = roots.firstOrNull { isSameOrInside(folder, it) } ?: return@mapNotNull null
            TransferItem(v.id, v.path, v.sizeBytes, targetFolder(root, folder, destFolder))
        }
    }

    /**
     * Why [folders] cannot be moved into [destFolder], or null. Refuses a destination that is not writable by the usual
     * rules, a folder moved into itself or one of its own subfolders, a volume root or a folder that holds a blocked
     * root (the app's own storage, the vault), and a move that would change nothing.
     */
    fun validateMove(
        folders: Collection<String>,
        videos: List<VideoItem>,
        destFolder: String,
        blockedRoots: Collection<String>
    ): String? {
        val roots = topLevel(folders)
        if (roots.isEmpty()) return "Nothing to move"
        val basic = TransferRules.checkDestination(destFolder, blockedRoots)
        if (basic is DestinationCheck.Rejected) return basic.reason
        val dest = normalizeFolderPath(destFolder)
        if (roots.any { isSameOrInside(dest, it) }) {
            return if (roots.size == 1) "Can't move a folder into itself" else "Can't move a folder into itself or its subfolders"
        }
        if (roots.any { isVolumeRoot(it) || blockedRoots.any { b -> isSameOrInside(b, it) } }) return "This folder can't be moved"
        val items = plan(roots, videos, dest)
        if (items.isEmpty()) return "Nothing to move"
        val work = items.filter { normalizeFolderPath(parentFolderOf(it.path)) != normalizeFolderPath(it.destFolder.orEmpty()) }
        if (work.isEmpty()) return if (roots.size == 1) "Already in this folder" else "All of them are already in this folder"
        return null
    }

    /**
     * Library folders offered as a destination: not excluded, not hidden, usable by the usual rules, not inside a folder
     * being moved, and (when they all share one parent) not that parent.
     */
    fun suggestedDestinations(
        folders: List<FolderEntry>,
        excluded: Set<String>,
        sources: Collection<String>,
        blockedRoots: Collection<String>
    ): List<FolderEntry> {
        val roots = topLevel(sources)
        val parents = roots.map { normalizeFolderPath(parentFolderOf(it)) }.toSet()
        val current = if (parents.size == 1) parents.first() else null
        return folders.filter { f ->
            val path = normalizeFolderPath(f.path)
            excludingFolder(path, excluded) == null && !path.contains("/.") && path != current &&
                roots.none { isSameOrInside(path, it) } &&
                TransferRules.checkDestination(path, blockedRoots) == DestinationCheck.Ok
        }
    }

    /** A storage volume's root ("/storage/emulated/0", "/storage/1A2B-3C4D"). */
    fun isVolumeRoot(path: String): Boolean = VOLUME_ROOT.matches(normalizeFolderPath(path))

    /** Folders that stay even when empty: volume roots, the standard top-level folders (Movies, DCIM ...) and anything holding them. */
    fun isProtectedFolder(path: String): Boolean {
        val p = normalizeFolderPath(path)
        if (isVolumeRoot(p)) return true
        val name = VOLUME_CHILD.matchEntire(p)?.groupValues?.get(1)
        if (name != null && name in STANDARD_DIRS) return true
        // An ancestor of a volume root ("/storage", "/storage/emulated")
        return p.isEmpty() || p == "/storage" || p == "/storage/emulated" || p == "/mnt"
    }

    /** True when [file] itself is a symbolic link (its parent may be reached through links; only the last step counts). */
    private fun isSymlink(file: File): Boolean {
        val parent = file.absoluteFile.parentFile ?: return false
        return try {
            file.canonicalFile != File(parent.canonicalFile, file.name)
        } catch (_: java.io.IOException) {
            true
        }
    }

    /**
     * Removes [root] and the folders below it that hold nothing at all, deepest first. A folder with any file left (another
     * user file, a subtitle that stayed, a hidden file) is kept, and so is everything above it; a symbolic link is never
     * entered; protected folders are never removed. Returns true when [root] itself is gone.
     */
    fun removeEmptyTree(root: File, isProtected: (String) -> Boolean = ::isProtectedFolder): Boolean {
        if (!root.isDirectory || isSymlink(root)) return false
        root.listFiles()?.forEach { child ->
            if (child.isDirectory && !isSymlink(child)) removeEmptyTree(child, isProtected)
        }
        if (isProtected(root.path)) return false
        val left = root.list() ?: return false
        return left.isEmpty() && root.delete()
    }
}
