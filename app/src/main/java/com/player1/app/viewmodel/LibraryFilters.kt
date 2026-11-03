package com.player1.app.viewmodel

import com.player1.app.model.VideoItem

/** Folder path without a trailing slash (the root stays empty, which never matches a real file). */
fun normalizeFolderPath(path: String): String = path.trim().trimEnd('/')

/** Folder that holds [filePath], or "" when it has none. */
fun parentFolderOf(filePath: String): String = filePath.substringBeforeLast('/', "")

/**
 * The excluded folder that covers [folder] (the folder itself or one of its ancestors), or null.
 * Matches whole path segments: "/a/bc" is not covered by "/a/b".
 */
fun excludingFolder(folder: String, excluded: Set<String>): String? {
    if (excluded.isEmpty()) return null
    val f = normalizeFolderPath(folder)
    return excluded.firstOrNull { e ->
        val n = normalizeFolderPath(e)
        n.isNotEmpty() && (f == n || f.startsWith("$n/"))
    }
}

fun isInExcludedFolder(filePath: String, excluded: Set<String>): Boolean =
    excludingFolder(parentFolderOf(filePath), excluded) != null

/** The library list shown to the user: dot-paths unless [showHidden], and nothing inside an excluded folder. */
fun applyLibraryFilters(videos: List<VideoItem>, showHidden: Boolean, excluded: Set<String>): List<VideoItem> =
    videos.filter { v ->
        (showHidden || !v.path.contains("/.")) && !isInExcludedFolder(v.path, excluded)
    }

/** A scanned folder for the exclusion picker. */
data class FolderEntry(val path: String, val videoCount: Int)

/** Folders that hold videos (with counts), sorted by name; excluded folders with no videos left stay listed. */
fun libraryFolders(videos: List<VideoItem>, excluded: Set<String>): List<FolderEntry> {
    val counts = videos.groupingBy { normalizeFolderPath(parentFolderOf(it.path)) }.eachCount()
    val all = counts.toMutableMap()
    excluded.forEach { all.putIfAbsent(normalizeFolderPath(it), 0) }
    return all.filterKeys { it.isNotEmpty() }
        .map { (path, count) -> FolderEntry(path, count) }
        .sortedBy { it.path.lowercase() }
}
