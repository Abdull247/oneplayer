package com.player1.app.ui.screens.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

private val TIMECODE_REGEX = """(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""".toRegex()
private val SHORT_TIMECODE_REGEX = """(\d{2}):(\d{2})[,.](\d{3})""".toRegex()

/** Copies a picked subtitle Uri into the app cache for this video. Blocking: call on Dispatchers.IO. */
internal fun copyUriToLocalSubtitles(context: Context, uri: Uri, videoId: String): File? {
    try {
        val resolver = context.contentResolver
        val cursor = resolver.query(uri, null, null, null, null)
        var fileName = "subtitle_${System.currentTimeMillis()}.srt"
        cursor?.use {
            if (it.moveToFirst()) {
                val nameIdx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    val name = it.getString(nameIdx)
                    if (!name.isNullOrEmpty()) {
                        fileName = name
                    }
                }
            }
        }
        val subDir = File(context.cacheDir, "video_subtitles/$videoId")
        if (!subDir.exists()) subDir.mkdirs()
        val destFile = File(subDir, fileName)

        resolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destFile
    } catch (e: Exception) {
        android.util.Log.w("SubtitleFiles", "Subtitle file operation failed: ${e.javaClass.simpleName}")
        return null
    }
}

/**
 * Writes a copy of [inputFile] with every cue timecode moved by [offsetMs] (clamped at 0).
 * Blocking file I/O: call on Dispatchers.IO.
 */
internal fun shiftSubtitleTimestamps(inputFile: File, outputFile: File, offsetMs: Long) {
    if (!inputFile.exists()) return
    try {
        val lines = inputFile.readLines()
        val isVtt = inputFile.extension.lowercase() == "vtt"
        val shifted = shiftSubtitleLines(lines, offsetMs, isVtt)
        val writer = outputFile.bufferedWriter()
        for (line in shifted) {
            writer.write(line)
            writer.newLine()
        }
        writer.close()
    } catch (e: Exception) {
        android.util.Log.w("SubtitleFiles", "Subtitle file operation failed: ${e.javaClass.simpleName}")
    }
}

/**
 * Pure part of the shift: moves the timecodes on every `start --> end` line, passes other lines through.
 * Text after the end timecode (WebVTT cue settings such as `align:start`) is kept as it is.
 */
internal fun shiftSubtitleLines(lines: List<String>, offsetMs: Long, isVtt: Boolean): List<String> {
    return lines.map { line ->
        val arrow = line.indexOf("-->")
        if (arrow < 0 || line.indexOf("-->", arrow + 3) >= 0) return@map line
        val startText = line.substring(0, arrow).trim()
        val rest = line.substring(arrow + 3).trim()
        val endText = rest.split(' ', '\t').first()
        val settings = rest.substring(endText.length).trim()
        val startMs = parseTimecodeOrNull(startText) ?: return@map line
        val endMs = parseTimecodeOrNull(endText) ?: return@map line
        val shifted = "${formatTimecode(startMs + offsetMs, isVtt)} --> ${formatTimecode(endMs + offsetMs, isVtt)}"
        if (settings.isEmpty()) shifted else "$shifted $settings"
    }
}

/** Parses `HH:MM:SS,mmm` / `HH:MM:SS.mmm` / `MM:SS.mmm` to milliseconds. Unrecognised input gives 0. */
internal fun parseTimecode(text: String): Long = parseTimecodeOrNull(text) ?: 0L

/** Like [parseTimecode], but null when the text is not a timecode. */
internal fun parseTimecodeOrNull(text: String): Long? {
    TIMECODE_REGEX.matchEntire(text.trim())?.let { match ->
        val h = match.groupValues[1].toLong()
        val m = match.groupValues[2].toLong()
        val s = match.groupValues[3].toLong()
        val ms = match.groupValues[4].toLong()
        return h * 3600000L + m * 60000L + s * 1000L + ms
    }
    SHORT_TIMECODE_REGEX.matchEntire(text.trim())?.let { match ->
        val m = match.groupValues[1].toLong()
        val s = match.groupValues[2].toLong()
        val ms = match.groupValues[3].toLong()
        return m * 60000L + s * 1000L + ms
    }
    return null
}

/** Formats milliseconds as an SRT (`,`) or VTT (`.`) timecode. Negative values clamp to 0. */
internal fun formatTimecode(msVal: Long, isVtt: Boolean): String {
    val totalMs = Math.max(0L, msVal)
    val h = totalMs / 3600000L
    val m = (totalMs % 3600000L) / 60000L
    val s = (totalMs % 60000L) / 1000L
    val ms = totalMs % 1000L
    val sep = if (isVtt) "." else ","
    return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d%s%03d", h, m, s, sep, ms)
}

/** Position / duration label: `mm:ss`, or `h:mm:ss` from one hour up. */
internal fun formatTimeMs(ms: Long): String {
    val totalSec = Math.max(0L, ms) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.ROOT, "%02d:%02d", m, s)
    }
}

/** Sleep-timer countdown label `mm:ss`. */
internal fun formatSleepTime(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(java.util.Locale.ROOT, "%02d:%02d", min, sec)
}
