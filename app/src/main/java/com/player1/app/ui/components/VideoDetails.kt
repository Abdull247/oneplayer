package com.player1.app.ui.components

import com.player1.app.model.VideoItem
import java.io.File
import java.util.Date

data class DetailRow(val label: String, val value: String)

/**
 * Rows of the Details dialog for one video. A vault video shows its original file name and "Vault" as the folder:
 * the stored path (its uuid name inside app storage) is never shown.
 */
fun singleDetailRows(video: VideoItem, formatDate: (Date) -> String): List<DetailRow> {
    val isVault = video.isLocked
    val name = if (isVault) {
        video.title + if (video.extension.isNotEmpty()) "." + video.extension else ""
    } else {
        File(video.path).name.ifEmpty { video.title }
    }
    val resolution = if (video.width != null && video.height != null) "${video.width} x ${video.height}" else "Unknown"
    return listOf(
        DetailRow("Name", name),
        DetailRow("Folder", if (isVault) "Vault" else File(video.path).parent ?: "Unknown"),
        DetailRow("Size", video.formattedSize),
        DetailRow("Duration", video.formattedDuration),
        DetailRow("Resolution", resolution),
        DetailRow("Format", video.extension.uppercase().ifEmpty { "Unknown" }),
        DetailRow("Date added", formatDate(video.dateAdded))
    )
}

/** Rows for several videos (or a folder, when [title] is given): count, total size and total duration. */
fun multiDetailRows(videos: List<VideoItem>, title: String? = null): List<DetailRow> {
    val rows = mutableListOf<DetailRow>()
    if (title != null) rows += DetailRow("Folder", title)
    rows += DetailRow("Videos", videos.size.toString())
    rows += DetailRow("Total size", formatBytes(videos.sumOf { it.sizeBytes }))
    rows += DetailRow("Total duration", formatDurationMs(videos.sumOf { it.durationMs }))
    return rows
}
