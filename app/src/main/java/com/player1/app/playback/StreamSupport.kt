package com.player1.app.playback

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import java.security.MessageDigest

/** Ids of transient items opened from a link or another app. They never reach the library, resume data or the vault. */
object NetworkIds {
    private const val PREFIX = "net-"

    fun isNetworkId(id: String): Boolean = id.startsWith(PREFIX)

    /** Stable and route-safe: the same link always gets the same id. */
    fun idFor(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
        return PREFIX + digest.take(8).joinToString("") { "%02x".format(it) }
    }
}

/** Where a [com.player1.app.model.VideoItem.path] points to; decides how it becomes a Uri. */
enum class SourceKind { HTTP, RTSP, CONTENT, FILE_URI, LOCAL_PATH, OTHER }

fun sourceKindOf(path: String): SourceKind {
    val schemeEnd = path.indexOf("://")
    if (path.startsWith("/") || schemeEnd <= 0) return SourceKind.LOCAL_PATH
    return when (path.substring(0, schemeEnd).lowercase()) {
        "http", "https" -> SourceKind.HTTP
        "rtsp" -> SourceKind.RTSP
        "content" -> SourceKind.CONTENT
        "file" -> SourceKind.FILE_URI
        else -> SourceKind.OTHER
    }
}

/** MIME hint for extension-less detection of adaptive manifests; null when the extension says nothing. */
fun mimeHintFor(path: String): String? {
    val clean = path.substringBefore('#').substringBefore('?').lowercase()
    return when {
        clean.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        clean.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
        else -> null
    }
}

sealed interface UrlCheck {
    data class Valid(val url: String) : UrlCheck
    data class Invalid(val reason: String) : UrlCheck
}

private val URL_SHAPE = Regex("^(https?|rtsp)://([^/?#\\s]+)([/?#]\\S*)?$", RegexOption.IGNORE_CASE)

/** Accepts only http, https and rtsp links with a host. The input is trimmed. */
fun validateStreamUrl(input: String): UrlCheck {
    val url = input.trim()
    if (url.isEmpty()) return UrlCheck.Invalid("Enter a link")
    if (!url.contains("://")) return UrlCheck.Invalid("Start the link with http://, https:// or rtsp://")
    val match = URL_SHAPE.matchEntire(url)
        ?: return UrlCheck.Invalid("Only http, https and rtsp links are supported")
    val authority = match.groupValues[2]
    val host = authority.substringAfterLast('@').substringBeforeLast(':', authority.substringAfterLast('@'))
    if (host.isBlank()) return UrlCheck.Invalid("The link has no host")
    return UrlCheck.Valid(url)
}

/** What is safe to remember: no credentials, no query string, no fragment (they often carry tokens). */
fun sanitizeForRecents(url: String): String {
    val noQuery = url.trim().substringBefore('#').substringBefore('?')
    val schemeEnd = noQuery.indexOf("://")
    if (schemeEnd < 0) return noQuery
    val rest = noQuery.substring(schemeEnd + 3)
    val authorityEnd = rest.indexOf('/').let { if (it < 0) rest.length else it }
    val authority = rest.substring(0, authorityEnd).substringAfterLast('@')
    return noQuery.substring(0, schemeEnd + 3) + authority + rest.substring(authorityEnd)
}

const val MAX_RECENT_LINKS = 10

/** Puts [url] (sanitised) first, drops its earlier copy and keeps at most [max] entries. */
fun addRecentLink(recents: List<String>, url: String, max: Int = MAX_RECENT_LINKS): List<String> {
    val clean = sanitizeForRecents(url)
    if (clean.isEmpty()) return recents
    return (listOf(clean) + recents.filter { it != clean }).take(max)
}

/** A readable title for a link or Uri string: the last path segment, else the host. */
fun titleForStream(uri: String): String {
    val clean = sanitizeForRecents(uri)
    val afterScheme = clean.substringAfter("://", clean)
    val segment = afterScheme.substringAfter('/', "").trimEnd('/').substringAfterLast('/')
    val decoded = try {
        java.net.URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        segment
    }
    return decoded.ifBlank { afterScheme.substringBefore('/').ifBlank { uri } }
}

/** Short, user-facing text for a playback failure. [httpStatus] is the response code when the server sent one. */
fun streamErrorMessage(errorCode: Int, httpStatus: Int?, kind: SourceKind): String = when {
    kind != SourceKind.HTTP && kind != SourceKind.RTSP -> localErrorMessage(errorCode)
    httpStatus == 404 || httpStatus == 410 -> "Stream not found (HTTP $httpStatus)."
    httpStatus == 401 || httpStatus == 403 -> "The server refused access (HTTP $httpStatus)."
    httpStatus != null && httpStatus >= 500 -> "The server had a problem (HTTP $httpStatus)."
    httpStatus != null -> "The server rejected the request (HTTP $httpStatus)."
    errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The video was not found."
    errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "No permission to open this video."
    errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
        "Network problem. Check your connection."
    errorCode == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Unencrypted links are blocked."
    errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "Fell behind the live stream."
    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
        "This format is not supported."
    errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "Network problem. Check your connection."
    else -> "Playback failed."
}

/** Wording for files and content Uris: no network talk, no HTTP status. */
private fun localErrorMessage(errorCode: Int): String = when (errorCode) {
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "This format is not supported."
    PlaybackException.ERROR_CODE_UNSPECIFIED,
    PlaybackException.ERROR_CODE_DECODING_FAILED -> "Playback failed."
    else -> "Could not read the video."
}

/** MIME hint for an incoming intent type (lower-cased by the caller); null for types that say nothing about the container. */
fun mimeForIntentType(type: String?): String? = when (type?.lowercase()) {
    "application/x-mpegurl", "application/vnd.apple.mpegurl" -> MimeTypes.APPLICATION_M3U8
    "application/dash+xml" -> MimeTypes.APPLICATION_MPD
    else -> null
}
