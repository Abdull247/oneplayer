package com.player1.app.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks

internal const val CUSTOM_PREFIX = "custom:"
private const val EMBEDDED_KEY_PREFIX = "emb:"
private const val LEGACY_EMBEDDED_PREFIX = "embedded:"

// MergingMediaPeriod prefixes side-loaded formats with "<periodIndex>:", e.g. "1:custom:/path/x.srt"; an attached
// audio file merges the subtitle-merged source once more, which adds a second prefix ("0:1:custom:/path/x.srt")
private val PERIOD_PREFIX = Regex("^(\\d+:)+")

/** Format id without the period prefix Media3 adds to side-loaded tracks. */
internal fun normalizedFormatId(id: String?): String = id.orEmpty().replaceFirst(PERIOD_PREFIX, "")

internal fun isCustomFormat(format: Format): Boolean = normalizedFormatId(format.id).startsWith(CUSTOM_PREFIX)

/** One selectable text track of the current media, with the id the subtitle config stores for it. */
internal class TextTrackRef(
    /** `custom:<path>` for side-loaded files, `emb:lang|label|ordinal` for embedded tracks. */
    val configId: String,
    val label: String,
    val isCustom: Boolean,
    val group: Tracks.Group,
    val trackIndex: Int,
    val groupIndex: Int
)

/** Lists every text track in [tracks]. Embedded ones get a stable key that survives re-prepare. */
internal fun listTextTracks(tracks: Tracks): List<TextTrackRef> {
    val result = mutableListOf<TextTrackRef>()
    var embeddedOrdinal = 0
    tracks.groups.forEachIndexed { groupIndex, group ->
        if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
        for (trackIndex in 0 until group.length) {
            val format = group.getTrackFormat(trackIndex)
            if (isCustomFormat(format)) {
                result.add(
                    TextTrackRef(
                        configId = normalizedFormatId(format.id),
                        label = format.label ?: normalizedFormatId(format.id).substringAfterLast('/'),
                        isCustom = true,
                        group = group,
                        trackIndex = trackIndex,
                        groupIndex = groupIndex
                    )
                )
            } else {
                val key = "$EMBEDDED_KEY_PREFIX${format.language.orEmpty()}|${format.label.orEmpty()}|$embeddedOrdinal"
                result.add(
                    TextTrackRef(
                        configId = key,
                        label = format.label ?: format.language ?: "Embedded Track #${embeddedOrdinal + 1}",
                        isCustom = false,
                        group = group,
                        trackIndex = trackIndex,
                        groupIndex = groupIndex
                    )
                )
                embeddedOrdinal++
            }
        }
    }
    return result
}

internal class SubtitleResolution(
    val override: TrackSelectionOverride?,
    /** Selected ids with legacy `embedded:g_t` entries rewritten; null when nothing was migrated. */
    val migratedIds: List<String>?
)

/**
 * Maps the saved selection to one override ("last checked wins": the newest id that resolves to a
 * track of the current media). Legacy `embedded:g_t` ids are matched by group/track index and
 * reported back rewritten to the stable key.
 */
internal fun resolveSubtitleSelection(tracks: Tracks, selectedIds: List<String>): SubtitleResolution {
    val refs = listTextTracks(tracks)
    var migrated: MutableList<String>? = null
    val resolvedRefs = selectedIds.mapIndexed { index, id ->
        val ref: TextTrackRef? = when {
            id.startsWith(CUSTOM_PREFIX) ->
                refs.firstOrNull { it.isCustom && it.configId == id }
            id.startsWith(EMBEDDED_KEY_PREFIX) ->
                refs.firstOrNull { !it.isCustom && it.configId == id }
            id.startsWith(LEGACY_EMBEDDED_PREFIX) -> {
                val coords = id.substringAfter(LEGACY_EMBEDDED_PREFIX).split("_")
                val g = coords.getOrNull(0)?.toIntOrNull()
                val t = coords.getOrNull(1)?.toIntOrNull()
                val found = refs.firstOrNull { !it.isCustom && it.groupIndex == g && it.trackIndex == t }
                if (found != null) {
                    val list = migrated ?: selectedIds.toMutableList().also { migrated = it }
                    list[index] = found.configId
                }
                found
            }
            else -> null
        }
        ref
    }
    val chosen = resolvedRefs.lastOrNull { it != null }
    return SubtitleResolution(
        override = chosen?.let { TrackSelectionOverride(it.group.mediaTrackGroup, it.trackIndex) },
        migratedIds = migrated
    )
}
