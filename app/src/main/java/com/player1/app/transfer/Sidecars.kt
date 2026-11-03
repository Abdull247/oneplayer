package com.player1.app.transfer

/** Subtitle files that travel with a video when it is copied or moved by path. */
object Sidecars {
    private val EXTENSIONS = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "smi")

    // "en", "eng", "en-US", "pt_BR", "forced": an optional language tag between the video's name and the extension
    private val LANGUAGE_TAG = Regex("[A-Za-z]{2,8}([-_][A-Za-z0-9]{2,8})?")

    /**
     * Names in [siblings] that belong to [videoFileName]: same base name plus ".srt", or ".<language>.srt" (also
     * .ass, .ssa, .vtt, .sub, .idx, .smi).
     */
    fun namesFor(videoFileName: String, siblings: Collection<String>): List<String> {
        val base = videoFileName.substringBeforeLast('.', videoFileName)
        if (base.isEmpty()) return emptyList()
        return siblings.filter { s ->
            if (s.equals(videoFileName, ignoreCase = true)) return@filter false
            val ext = s.substringAfterLast('.', "")
            if (ext.lowercase() !in EXTENSIONS) return@filter false
            val stem = s.substring(0, s.length - ext.length - 1)
            if (stem.equals(base, ignoreCase = true)) return@filter true
            stem.length > base.length + 1 && stem.startsWith("$base.", ignoreCase = true) &&
                LANGUAGE_TAG.matches(stem.substring(base.length + 1))
        }
    }

    /** The sidecar's name after its video was stored as [newVideoFileName]: the new base name plus the original suffix. */
    fun targetName(videoFileName: String, newVideoFileName: String, sidecarName: String): String {
        val oldBase = videoFileName.substringBeforeLast('.', videoFileName)
        val newBase = newVideoFileName.substringBeforeLast('.', newVideoFileName)
        return newBase + sidecarName.substring(oldBase.length)
    }
}
