package com.player1.app.playback

/** The audio track a user picked for one video: its language (null when untagged) and position in the audio track list. */
data class AudioTrackPref(val language: String?, val index: Int)

private fun normalizeLanguage(language: String?): String? =
    language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "und" }

/** Stored form: `lang|index` (language empty when untagged). */
fun encodeAudioPref(pref: AudioTrackPref): String = "${normalizeLanguage(pref.language).orEmpty()}|${pref.index}"

fun decodeAudioPref(stored: String?): AudioTrackPref? {
    val text = stored ?: return null
    val cut = text.lastIndexOf('|')
    if (cut < 0) return null
    val index = text.substring(cut + 1).toIntOrNull()?.takeIf { it >= 0 } ?: return null
    return AudioTrackPref(normalizeLanguage(text.substring(0, cut)), index)
}

/**
 * Which of the video's audio tracks (given by their languages, in list order) the remembered choice
 * points at, or null to leave the default. A language match wins (the same position among tracks of
 * that language, else the first); an untagged choice falls back to its position.
 */
fun pickAudioTrack(pref: AudioTrackPref, languages: List<String?>): Int? {
    if (languages.isEmpty()) return null
    val wanted = normalizeLanguage(pref.language)
    if (wanted == null) return pref.index.takeIf { it < languages.size }
    val matches = languages.indices.filter { normalizeLanguage(languages[it]) == wanted }
    if (matches.isEmpty()) return null
    return if (pref.index in matches) pref.index else matches.first()
}
