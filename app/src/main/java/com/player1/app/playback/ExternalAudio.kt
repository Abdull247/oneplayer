package com.player1.app.playback

/**
 * An audio file the user attached to one video (picked with the system document picker). [active] is
 * whether it is the audio that plays; when false the embedded audio plays and the file stays listed.
 */
data class ExternalAudio(val uri: String, val name: String, val active: Boolean = true)

/** Extra types offered next to the audio wildcard: some providers report these containers as application/octet-stream or similar. */
val EXTERNAL_AUDIO_MIME_TYPES: Array<String> = arrayOf(
    "audio/*",
    "application/ogg",
    "video/x-matroska", // .mka is often reported as a video type
    "application/octet-stream"
)

/** Stored form: `active`, `uri` and `name` on three lines (the name never holds a line break). */
fun encodeExternalAudio(audio: ExternalAudio): String =
    "${audio.active}\n${audio.uri.replace('\n', ' ')}\n${audio.name.replace('\n', ' ').replace('\r', ' ')}"

fun decodeExternalAudio(stored: String?): ExternalAudio? {
    val parts = (stored ?: return null).split('\n', limit = 3)
    if (parts.size != 3) return null
    val active = when (parts[0]) {
        "true" -> true
        "false" -> false
        else -> return null
    }
    val uri = parts[1].takeIf { it.isNotBlank() } ?: return null
    return ExternalAudio(uri, parts[2].ifBlank { displayNameFromUri(uri) }, active)
}

/** The name shown for an audio file: the provider's display name, else the last path segment, else a plain label. */
fun externalAudioName(displayName: String?, uri: String): String =
    displayName?.trim()?.takeIf { it.isNotEmpty() } ?: displayNameFromUri(uri)

private fun displayNameFromUri(uri: String): String =
    uri.substringBefore('?').trimEnd('/').substringAfterLast('/').substringAfterLast("%2F")
        .takeIf { it.isNotBlank() } ?: "External audio"

/**
 * Whether an audio format id belongs to the attached file. The player merges [video source, audio file], and
 * MergingMediaPeriod prefixes every format id with its source index, so the file's tracks start with "1:" while
 * the video's own (embedded) tracks start with "0:" (or are unprefixed when nothing is merged).
 */
fun isExternalAudioFormatId(id: String?): Boolean = id?.startsWith("1:") == true

/** Errors that mean a media source could not be opened or parsed (as opposed to decoder or network trouble). */
fun isSourceReadError(errorCode: Int): Boolean = when (errorCode) {
    androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
    androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> true
    else -> false
}
