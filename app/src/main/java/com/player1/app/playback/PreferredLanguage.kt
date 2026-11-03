package com.player1.app.playback

import java.util.Locale

/** Stored value: follow the device's language. */
const val LANGUAGE_DEVICE = "device"
/** Stored value (subtitles only): do not pick a subtitle track automatically. */
const val LANGUAGE_OFF = "off"

/** Languages offered by the pickers, as ISO 639-1 codes (the display names come from [Locale]). */
val PREFERRED_LANGUAGE_CODES: List<String> = listOf(
    "en", "es", "fr", "de", "pt", "it", "ru", "ar", "hi", "bn", "ja", "ko", "zh", "tr",
    "nl", "pl", "uk", "id", "vi", "th", "fa", "he", "sv", "el", "cs", "ro", "hu", "ur", "ta", "te", "ms"
)

/** Name shown for a stored value; [deviceLabel]/[offLabel] stand in for the two special values. */
fun languageDisplayName(stored: String, deviceLabel: String = "Device language", offLabel: String = "Off"): String = when (stored) {
    LANGUAGE_DEVICE -> deviceLabel
    LANGUAGE_OFF -> offLabel
    else -> {
        val locale = Locale.forLanguageTag(stored)
        locale.getDisplayLanguage(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
            .ifBlank { stored }
    }
}

// Bibliographic (ISO 639-2/B) codes that differ from the terminology (/T) code Locale knows
private val BIBLIOGRAPHIC_TO_ISO1: Map<String, String> = mapOf(
    "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs", "dut" to "nl",
    "fre" to "fr", "geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is", "mac" to "mk", "mao" to "mi",
    "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk", "tib" to "bo", "wel" to "cy"
)

// 3-letter (/T) -> 2-letter, from the JDK's own tables
private val ISO3_TO_ISO1: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { runCatching { Locale.forLanguageTag(it).isO3Language }.getOrDefault("") }
}

private val UNDETERMINED = setOf("und", "zxx", "mis", "mul", "qaa")

/**
 * Canonical language of a track or preference tag: the primary subtag, lower case, as a 2-letter ISO 639-1 code
 * when one exists ("eng", "en-US", "en_GB" -> "en"; "ger"/"deu" -> "de"). Blank, "und" and other
 * non-language tags give null.
 */
fun normalizeLanguageTag(tag: String?): String? {
    val primary = tag?.trim()?.lowercase(Locale.ROOT)?.split('-', '_')?.firstOrNull().orEmpty()
    if (primary.isEmpty() || primary in UNDETERMINED) return null
    return when (primary.length) {
        2 -> primary
        3 -> BIBLIOGRAPHIC_TO_ISO1[primary] ?: ISO3_TO_ISO1[primary] ?: primary
        else -> primary
    }
}

/** The language to match for a stored setting: the device language for [LANGUAGE_DEVICE], null for off or unusable values. */
fun resolveWantedLanguage(stored: String?, deviceLanguage: String = Locale.getDefault().language): String? = when (stored) {
    null, LANGUAGE_OFF -> null
    LANGUAGE_DEVICE -> normalizeLanguageTag(deviceLanguage)
    else -> normalizeLanguageTag(stored)
}

/** What the matcher needs to know about one audio or text track. */
data class LanguageTrack(
    val language: String?,
    /** Forced-narrative-only subtitles. */
    val forced: Boolean = false,
    /** Commentary / audio-description variant. */
    val commentary: Boolean = false
)

/**
 * Index of the track to select for [wanted] (already normalised, see [resolveWantedLanguage]), or null to leave the
 * default. Untagged tracks never match. Regular tracks beat forced or commentary ones, which are used only
 * when nothing else matches; the earliest wins among equals.
 */
fun pickPreferredTrack(tracks: List<LanguageTrack>, wanted: String?): Int? {
    if (wanted == null) return null
    val matches = tracks.indices.filter { normalizeLanguageTag(tracks[it].language) == wanted }
    if (matches.isEmpty()) return null
    return matches.firstOrNull { !tracks[it].forced && !tracks[it].commentary } ?: matches.first()
}
