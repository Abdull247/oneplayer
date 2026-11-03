package com.player1.app.viewmodel

const val PRIMARY_STORAGE_ROOT = "/storage/emulated/0"

/**
 * Filesystem path of a folder picked with the system tree picker, from its tree document id
 * ("primary:Movies/X", "1A2B-3C4D:DCIM", "raw:/storage/..."). [volumeRoot] resolves a non-primary volume uuid to its
 * mount path (null when unknown). Returns the normalised path (no trailing slash), or null when it cannot be mapped.
 */
fun treeDocumentIdToPath(
    docId: String?,
    primaryRoot: String = PRIMARY_STORAGE_ROOT,
    volumeRoot: (String) -> String?
): String? {
    if (docId.isNullOrBlank()) return null
    val colon = docId.indexOf(':')
    if (colon <= 0) return null
    val volume = docId.substring(0, colon)
    val rel = docId.substring(colon + 1).trim('/')
    val path = when (volume) {
        "primary" -> {
            val root = normalizeFolderPath(primaryRoot).takeIf { it.isNotEmpty() } ?: return null
            if (rel.isEmpty()) root else "$root/$rel"
        }
        "raw" -> if (docId.substring(colon + 1).startsWith("/")) docId.substring(colon + 1) else return null
        "home", "downloads", "msf", "image", "video", "audio", "document" -> return null
        else -> {
            val root = volumeRoot(volume)?.let { normalizeFolderPath(it) }?.takeIf { it.isNotEmpty() } ?: return null
            if (rel.isEmpty()) root else "$root/$rel"
        }
    }
    return normalizeFolderPath(path).takeIf { it.isNotEmpty() }
}
