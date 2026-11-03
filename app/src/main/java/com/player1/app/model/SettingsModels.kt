package com.player1.app.model

enum class ThemePreset(val displayName: String, val seedColor: Long?) {
    FOLLOW_SYSTEM("System", null),
    LAVENDER("Lavender", 0xFF6750A4L),
    SAKURA("Sakura", 0xFFE91E8CL),
    OCEAN("Ocean", 0xFF006494L),
    FOREST("Forest", 0xFF2E7D32L),
    SUNSET("Sunset", 0xFFE65100L),
    ROSE("Rose", 0xFFB71C1CL),
    TEAL("Teal", 0xFF00695CL),
    CUSTOM("Custom", null);
}

enum class ThemeModeOption {
    DARK, SYSTEM, LIGHT
}

data class AppSettings(
    val themePreset: ThemePreset = ThemePreset.FOLLOW_SYSTEM,
    val customSeedColor: Long? = null,
    val themeMode: ThemeModeOption = ThemeModeOption.SYSTEM,
    val amoledBlack: Boolean = false,
    val backToList: Boolean = false,
    val hapticFeedback: Boolean = true
)

/** What opening a video with a saved position does. Declaration order is the order of the Settings selector. */
enum class ResumeMode {
    RESUME,
    START_OVER,
    ASK;

    val displayName: String
        get() = when (this) {
            RESUME -> "Resume"
            START_OVER -> "Start over"
            ASK -> "Always ask"
        }
}

/**
 * Reads the stored resume setting, migrating older values: the first versions stored a boolean (on = resume,
 * off = start over) and later ones the names ALWAYS_RESUME / ALWAYS_FROM_BEGINNING / ALWAYS_ASK. Anything
 * unreadable falls back to [ResumeMode.ASK].
 */
fun parseResumeMode(stored: Any?): ResumeMode = when (stored) {
    is Boolean -> if (stored) ResumeMode.RESUME else ResumeMode.START_OVER
    is String -> when (stored.trim().uppercase()) {
        "RESUME", "ALWAYS_RESUME", "TRUE" -> ResumeMode.RESUME
        "START_OVER", "ALWAYS_FROM_BEGINNING", "FALSE" -> ResumeMode.START_OVER
        else -> ResumeMode.ASK
    }
    else -> ResumeMode.ASK
}

/**
 * The resume setting after the in-player offer is answered. Only a ticked "Don't ask again" changes it (Resume ->
 * RESUME, Start over -> START_OVER); otherwise, and when the offer is dismissed without an answer, [current] stays.
 */
fun resumeModeAfterAnswer(dontAskAgain: Boolean, resume: Boolean, current: ResumeMode): ResumeMode = when {
    !dontAskAgain -> current
    resume -> ResumeMode.RESUME
    else -> ResumeMode.START_OVER
}

enum class ResumeDecision { START_AT_SAVED, START_AT_ZERO, ASK }

/**
 * Pure decision for opening a video. A saved position only counts when it is past [RESUME_THRESHOLD_MS] and the
 * video is not nearly finished (within the threshold of the end or past the watched fraction; [durationMs] <= 0 =
 * unknown, then only the start threshold applies). [canAsk] is false when nobody can answer (screen in the
 * background): ASK then continues from the saved position.
 */
fun decideResume(mode: ResumeMode, savedMs: Long?, durationMs: Long, canAsk: Boolean = true): ResumeDecision {
    if (savedMs == null || savedMs <= RESUME_THRESHOLD_MS) return ResumeDecision.START_AT_ZERO
    if (durationMs > 0 &&
        (durationMs - savedMs <= RESUME_THRESHOLD_MS || savedMs.toFloat() / durationMs >= com.player1.app.playback.WATCHED_FRACTION)
    ) return ResumeDecision.START_AT_ZERO
    return when (mode) {
        ResumeMode.RESUME -> ResumeDecision.START_AT_SAVED
        ResumeMode.START_OVER -> ResumeDecision.START_AT_ZERO
        ResumeMode.ASK -> if (canAsk) ResumeDecision.ASK else ResumeDecision.START_AT_SAVED
    }
}

data class PlayerSettings(
    val seekForwardSec: Int = 10,
    val seekBackSec: Int = 10,
    val defaultSpeed: Float = 1.0f,
    val visibleNavButtons: List<String> = DEFAULT_NAV_BUTTONS,
    val gesturesEnabled: Boolean = true,
    val resumeMode: ResumeMode = ResumeMode.ASK,
    val hardwareDecoding: Boolean = true,
    val bufferSizeSec: Int = 30,
    val swipeSeekSensitivity: Int = 20,
    val backgroundPlayback: Boolean = false,
    val volumeBoost: Boolean = true,
    /** Rotation lock: true follows the video's shape (or the orientation the user locked at), false follows the sensor. */
    val rotationLocked: Boolean = true,
    val hdrLook: HdrLook = HdrLook.ORIGINAL,
    /** Language code ("en"), "device" or (subtitles) "off": see playback/PreferredLanguage.kt. */
    val preferredAudioLanguage: String = "device",
    val preferredSubtitleLanguage: String = "off"
)

/** How HDR (PQ/HLG/Dolby Vision) video is shown: as the decoder delivers it plus a gentle lift, or asked as SDR from the decoder (API 33+). */
enum class HdrLook(val label: String) {
    ORIGINAL("Original"), TONE_MAPPED("Tone-mapped")
}

/** Player buttons enabled on a fresh install. */
val DEFAULT_NAV_BUTTONS: List<String> = listOf("prev", "next", "rotation_lock")

/** Player nav buttons in their fixed on-screen order; the stored list only says which are enabled. */
val NAV_BUTTON_ORDER: List<String> = listOf("prev", "skip_back", "skip_forward", "next", "rotation_lock")

/** Jump lengths offered for double-tap seek and the skip buttons. */
val SEEK_STEP_OPTIONS: List<Int> = listOf(3, 5, 10, 15, 30)

/** Nearest allowed jump length (ties go to the shorter one), so old stored values such as 60 stay valid. */
fun snapSeekStep(value: Int): Int = SEEK_STEP_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 10

/** Playback speeds offered by the default-speed slider and the player's speed dialog. */
val SPEED_PRESETS: List<Float> = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)

/** Nearest preset (ties go to the slower one), so stored 1.75 or 2.5 and free-dragged values stay valid. */
fun snapSpeedPreset(value: Float): Float = SPEED_PRESETS.minByOrNull { kotlin.math.abs(it - value) } ?: 1.0f

/** Reads the stored comma-separated button keys (a set; display order is NAV_BUTTON_ORDER). Tolerant of blanks and repeats, ignores unknown keys. */
fun parseNavButtons(stored: String?): List<String> =
    stored.orEmpty().split(",").map { it.trim() }.filter { it in NAV_BUTTON_ORDER }.distinct()

/** Legacy top/bottom choice; only read to migrate to [SubtitleSettings.positionFraction]. */
enum class SubtitlePosition {
    TOP, BOTTOM
}

/** Subtitle edge (outline / shadow) styles; mapped to Media3 edge types in ui/screens/player/SubtitleAppearance.kt. */
enum class SubtitleEdgeStyle(val label: String) {
    NONE("None"), OUTLINE("Outline"), DROP_SHADOW("Shadow"), RAISED("Raised"), DEPRESSED("Depressed")
}

/**
 * Subtitle appearance. Colours are opaque 0xFFRRGGBB ints; opacity is a separate 0-100 percentage.
 * The defaults: white text, no background box, drop shadow edge.
 */
data class SubtitleSettings(
    val fontSizeSp: Float = 24.0f,
    /** Vertical position of the subtitle line: 0 = bottom (small safe margin) .. 1 = top; negative (down to -0.5) goes lower, over the bottom edge. Global, one source of truth. */
    val positionFraction: Float = DEFAULT_SUBTITLE_POSITION,
    val textColor: Int = SUBTITLE_WHITE,
    val textOpacityPct: Int = 100,
    val backgroundColor: Int = SUBTITLE_BLACK,
    val backgroundOpacityPct: Int = 0,
    val edgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.DROP_SHADOW,
    val edgeColor: Int = SUBTITLE_BLACK,
    val bold: Boolean = false
)

data class VideoSubtitleConfig(
    val addedPaths: List<String> = emptyList(),
    val selectedTrackIds: List<String> = emptyList(),
    /** Legacy (per-video position), no longer edited or applied; kept so stored configs round-trip. */
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    /** Legacy (per-video offset), no longer edited or applied; see [migrateSubtitlePosition]. */
    val paddingDp: Int = 20,
    val syncOffsetMs: Int = 0
)

/** Minimum saved position (and distance from the end) for a video to count as resumable. */
const val RESUME_THRESHOLD_MS = 3000L
