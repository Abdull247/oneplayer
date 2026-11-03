package com.player1.app.repository

import android.content.Context
import android.content.SharedPreferences
import com.player1.app.model.*
import com.player1.app.vault.LegacySettingsPrefs
import com.player1.app.vault.VaultIds
import com.player1.app.vault.VaultStore
import org.json.JSONArray
import org.json.JSONObject

class SettingsRepository(context: Context, private val vaultStore: VaultStore) : LegacySettingsPrefs {
    private val prefs: SharedPreferences = context.getSharedPreferences("player1_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_CUSTOM_SEED_COLOR = "custom_seed_color"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AMOLED_BLACK = "amoled_black"

        private const val KEY_SEEK_FORWARD_SEC = "seek_forward_sec"
        private const val KEY_SEEK_BACK_SEC = "seek_back_sec"
        private const val KEY_DEFAULT_SPEED = "default_speed"
        private const val KEY_VISIBLE_NAV_BUTTONS = "visible_nav_buttons"
        private const val KEY_GESTURES_ENABLED = "gestures_enabled"
        private const val KEY_BACKGROUND_PLAYBACK = "background_playback"
        private const val KEY_VOLUME_BOOST = "volume_boost"
        private const val KEY_ROTATION_LOCKED = "rotation_locked"
        private const val KEY_RESUME_MODE = "resume_mode"
        private const val KEY_HARDWARE_DECODING = "hardware_decoding"
        private const val KEY_BUFFER_SIZE_SEC = "buffer_size_sec"
        private const val KEY_HDR_LOOK = "hdr_look"
        private const val KEY_PREF_AUDIO_LANGUAGE = "preferred_audio_language"
        private const val KEY_PREF_SUBTITLE_LANGUAGE = "preferred_subtitle_language"

        private const val KEY_SUBTITLE_FONT_SIZE = "subtitle_font_size"
        private const val KEY_SUBTITLE_POSITION = "subtitle_position" // legacy Top/Bottom, read for migration only
        private const val KEY_SUBTITLE_POSITION_FRACTION = "subtitle_position_fraction"
        private const val KEY_SUBTITLE_TEXT_COLOR = "subtitle_text_color"
        private const val KEY_SUBTITLE_TEXT_OPACITY = "subtitle_text_opacity"
        private const val KEY_SUBTITLE_BG_COLOR = "subtitle_bg_color"
        private const val KEY_SUBTITLE_BG_OPACITY = "subtitle_bg_opacity"
        private const val KEY_SUBTITLE_EDGE_STYLE = "subtitle_edge_style"
        private const val KEY_SUBTITLE_EDGE_COLOR = "subtitle_edge_color"
        private const val KEY_SUBTITLE_BOLD = "subtitle_bold"

        private const val KEY_LAST_POSITIONS = "last_positions"
        private const val KEY_WATCHED_IDS = "watched_ids"
        private const val KEY_LOCKED_IDS = "locked_ids" // legacy, only removed by the vault migration

        private const val KEY_LIBRARY_TAB = "library_tab"
        private const val KEY_SORT_DIRECTION = "sort_direction"
        private const val KEY_VIEW_MODE = "view_mode"
        private const val KEY_SORT_MODE = "sort_mode"
        private const val KEY_SHOW_HIDDEN = "show_hidden"
        private const val KEY_BACK_TO_LIST = "back_to_list"
        private const val KEY_GESTURE_HINT_SHOWN = "gesture_hint_shown"
        private const val KEY_THUMBNAIL_EPOCH = "thumbnail_epoch"
        private const val KEY_ANIMATED_BACKGROUND_LEGACY = "animated_background" // setting removed; key cleared on save
        private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"

        private const val KEY_SWIPE_SEEK_SENSITIVITY = "swipe_seek_sensitivity"
        private const val KEY_LAST_RESUMABLE_VIDEO_ID = "last_resumable_video_id"
        private const val KEY_RECENT_LINKS = "recent_links"
        private const val KEY_EXCLUDED_FOLDERS = "excluded_folders"
    }

    // ── App Settings ─────────────────────────────────────────────────

    fun loadAppSettings(): AppSettings {
        val themePresetName = prefs.getString(KEY_THEME_PRESET, ThemePreset.FOLLOW_SYSTEM.name)
        val themePreset = try { ThemePreset.valueOf(themePresetName!!) } catch (_: Exception) { ThemePreset.FOLLOW_SYSTEM }

        val customSeedColor = if (prefs.contains(KEY_CUSTOM_SEED_COLOR)) prefs.getLong(KEY_CUSTOM_SEED_COLOR, 0L) else null

        val themeModeName = prefs.getString(KEY_THEME_MODE, ThemeModeOption.SYSTEM.name)
        val themeMode = try { ThemeModeOption.valueOf(themeModeName!!) } catch (_: Exception) { ThemeModeOption.SYSTEM }

        val amoledBlack = prefs.getBoolean(KEY_AMOLED_BLACK, false)


        val backToList = prefs.getBoolean(KEY_BACK_TO_LIST, false)

        return AppSettings(
            themePreset, customSeedColor, themeMode, amoledBlack, backToList,
            prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
        )
    }

    fun saveAppSettings(settings: AppSettings) {
        val editor = prefs.edit()
        editor.putString(KEY_THEME_PRESET, settings.themePreset.name)
        if (settings.customSeedColor != null) {
            editor.putLong(KEY_CUSTOM_SEED_COLOR, settings.customSeedColor)
        } else {
            editor.remove(KEY_CUSTOM_SEED_COLOR)
        }
        editor.putString(KEY_THEME_MODE, settings.themeMode.name)
        editor.putBoolean(KEY_AMOLED_BLACK, settings.amoledBlack)
        editor.putBoolean(KEY_BACK_TO_LIST, settings.backToList)
        editor.remove(KEY_ANIMATED_BACKGROUND_LEGACY)
        editor.putBoolean(KEY_HAPTIC_FEEDBACK, settings.hapticFeedback)
        
        editor.apply()
    }

    // ── Player Settings ──────────────────────────────────────────────

    fun loadPlayerSettings(): PlayerSettings {
        val seekForwardSec = snapSeekStep(prefs.getInt(KEY_SEEK_FORWARD_SEC, 10))
        val seekBackSec = snapSeekStep(prefs.getInt(KEY_SEEK_BACK_SEC, 10))
        val defaultSpeed = snapSpeedPreset(prefs.getFloat(KEY_DEFAULT_SPEED, 1.0f))

        val visibleButtonsStr = prefs.getString(KEY_VISIBLE_NAV_BUTTONS, DEFAULT_NAV_BUTTONS.joinToString(",")) ?: ""
        val visibleButtons = parseNavButtons(visibleButtonsStr)

        val gesturesEnabled = prefs.getBoolean(KEY_GESTURES_ENABLED, true)

        val resumeMode = parseResumeMode(prefs.all[KEY_RESUME_MODE])

        val hardwareDecoding = prefs.getBoolean(KEY_HARDWARE_DECODING, true)
        val bufferSizeSec = prefs.getInt(KEY_BUFFER_SIZE_SEC, 30)
        val swipeSeekSensitivity = prefs.getInt(KEY_SWIPE_SEEK_SENSITIVITY, 20)

        return PlayerSettings(
            seekForwardSec, seekBackSec, defaultSpeed, visibleButtons,
            gesturesEnabled, resumeMode, hardwareDecoding, bufferSizeSec, swipeSeekSensitivity,
            prefs.getBoolean(KEY_BACKGROUND_PLAYBACK, false),
            prefs.getBoolean(KEY_VOLUME_BOOST, true),
            prefs.getBoolean(KEY_ROTATION_LOCKED, true),
            HdrLook.entries.firstOrNull { it.name == prefs.getString(KEY_HDR_LOOK, null) } ?: HdrLook.ORIGINAL,
            prefs.getString(KEY_PREF_AUDIO_LANGUAGE, null)?.takeIf { it.isNotBlank() } ?: "device",
            prefs.getString(KEY_PREF_SUBTITLE_LANGUAGE, null)?.takeIf { it.isNotBlank() } ?: "off"
        )
    }

    fun savePlayerSettings(settings: PlayerSettings) {
        prefs.edit()
            .putInt(KEY_SEEK_FORWARD_SEC, settings.seekForwardSec)
            .putInt(KEY_SEEK_BACK_SEC, settings.seekBackSec)
            .putFloat(KEY_DEFAULT_SPEED, settings.defaultSpeed)
            .putString(KEY_VISIBLE_NAV_BUTTONS, settings.visibleNavButtons.joinToString(","))
            .putBoolean(KEY_GESTURES_ENABLED, settings.gesturesEnabled)
            .putString(KEY_RESUME_MODE, settings.resumeMode.name)
            .putBoolean(KEY_HARDWARE_DECODING, settings.hardwareDecoding)
            .putInt(KEY_BUFFER_SIZE_SEC, settings.bufferSizeSec)
            .putInt(KEY_SWIPE_SEEK_SENSITIVITY, settings.swipeSeekSensitivity)
            .putBoolean(KEY_BACKGROUND_PLAYBACK, settings.backgroundPlayback)
            .putBoolean(KEY_VOLUME_BOOST, settings.volumeBoost)
            .putBoolean(KEY_ROTATION_LOCKED, settings.rotationLocked)
            .putString(KEY_HDR_LOOK, settings.hdrLook.name)
            .putString(KEY_PREF_AUDIO_LANGUAGE, settings.preferredAudioLanguage)
            .putString(KEY_PREF_SUBTITLE_LANGUAGE, settings.preferredSubtitleLanguage)
            .apply()
    }

    // ── Subtitle Settings ────────────────────────────────────────────

    fun loadSubtitleSettings(): SubtitleSettings {
        val fontSizeSp = prefs.getFloat(KEY_SUBTITLE_FONT_SIZE, 24.0f)
        
        // Legacy Top/Bottom key is only read when the fraction was never saved
        val position = resolveStoredSubtitlePosition(
            if (prefs.contains(KEY_SUBTITLE_POSITION_FRACTION)) prefs.getFloat(KEY_SUBTITLE_POSITION_FRACTION, 0f) else null,
            prefs.getString(KEY_SUBTITLE_POSITION, null)
        )

        val defaults = SubtitleSettings()
        val edgeName = prefs.getString(KEY_SUBTITLE_EDGE_STYLE, defaults.edgeStyle.name)
        val edgeStyle = SubtitleEdgeStyle.entries.firstOrNull { it.name == edgeName } ?: defaults.edgeStyle

        // Keys never saved (new install, or style never edited) fall back to the defaults
        return SubtitleSettings(
            fontSizeSp = fontSizeSp,
            positionFraction = position,
            textColor = prefs.getInt(KEY_SUBTITLE_TEXT_COLOR, SUBTITLE_WHITE),
            textOpacityPct = prefs.getInt(KEY_SUBTITLE_TEXT_OPACITY, 100),
            backgroundColor = prefs.getInt(KEY_SUBTITLE_BG_COLOR, SUBTITLE_BLACK),
            backgroundOpacityPct = prefs.getInt(KEY_SUBTITLE_BG_OPACITY, defaults.backgroundOpacityPct),
            edgeStyle = edgeStyle,
            edgeColor = prefs.getInt(KEY_SUBTITLE_EDGE_COLOR, SUBTITLE_BLACK),
            bold = prefs.getBoolean(KEY_SUBTITLE_BOLD, false)
        ).sanitized()
    }

    fun saveSubtitleSettings(settings: SubtitleSettings) {
        prefs.edit()
            .putFloat(KEY_SUBTITLE_FONT_SIZE, settings.fontSizeSp)
            .putFloat(KEY_SUBTITLE_POSITION_FRACTION, settings.positionFraction)
            .putInt(KEY_SUBTITLE_TEXT_COLOR, settings.textColor)
            .putInt(KEY_SUBTITLE_TEXT_OPACITY, settings.textOpacityPct)
            .putInt(KEY_SUBTITLE_BG_COLOR, settings.backgroundColor)
            .putInt(KEY_SUBTITLE_BG_OPACITY, settings.backgroundOpacityPct)
            .putString(KEY_SUBTITLE_EDGE_STYLE, settings.edgeStyle.name)
            .putInt(KEY_SUBTITLE_EDGE_COLOR, settings.edgeColor)
            .putBoolean(KEY_SUBTITLE_BOLD, settings.bold)
            .apply()
    }

    // ── Last Playback Positions ──────────────────────────────────────

    // In-memory copy of the positions JSON, parsed once. Guarded by positionsLock.
    private val positionsLock = Any()
    private var positionsCache: MutableMap<String, Long>? = null

    private fun positionsLocked(): MutableMap<String, Long> {
        positionsCache?.let { return it }
        val json = prefs.getString(KEY_LAST_POSITIONS, "{}") ?: "{}"
        val map = mutableMapOf<String, Long>()
        try {
            val obj = JSONObject(json)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = obj.getLong(key)
            }
        } catch (_: Exception) {}
        positionsCache = map
        return map
    }

    private fun persistPositionsLocked(map: Map<String, Long>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_LAST_POSITIONS, obj.toString()).apply()
    }

    fun loadLastPositions(): Map<String, Long> = synchronized(positionsLock) {
        HashMap(positionsLocked())
    }

    // Vault videos ("vault-<uuid>") keep their position in the vault index, never in these prefs.
    fun saveLastPosition(videoId: String, positionMs: Long) {
        VaultIds.entryId(videoId)?.let { id ->
            vaultStore.updateAsync(id) { it.copy(positionMs = positionMs) }
            return
        }
        synchronized(positionsLock) {
            val map = positionsLocked()
            map[videoId] = positionMs
            persistPositionsLocked(map)
        }
    }

    fun getLastPosition(videoId: String): Long? {
        if (VaultIds.isVaultId(videoId)) {
            val pos = VaultIds.entryId(videoId)?.let { vaultStore.get(it)?.positionMs }
            return if (pos == null || pos <= 0L) null else pos
        }
        return synchronized(positionsLock) {
            val pos = positionsLocked()[videoId]
            if (pos == null || pos <= 0L) null else pos
        }
    }

    fun clearLastPosition(videoId: String) {
        if (VaultIds.isVaultId(videoId)) {
            VaultIds.entryId(videoId)?.let { id -> vaultStore.updateAsync(id) { it.copy(positionMs = 0L) } }
            return
        }
        synchronized(positionsLock) {
            val map = positionsLocked()
            if (map.remove(videoId) != null) persistPositionsLocked(map)
        }
    }

    // ── Watched videos ─

    private val watchedLock = Any()
    private var watchedCache: MutableSet<String>? = null

    private fun watchedLocked(): MutableSet<String> =
        watchedCache ?: HashSet(prefs.getStringSet(KEY_WATCHED_IDS, emptySet()) ?: emptySet<String>()).also { watchedCache = it }

    fun loadWatchedIds(): Set<String> = synchronized(watchedLock) { HashSet(watchedLocked()) }

    fun isWatched(videoId: String): Boolean = synchronized(watchedLock) { videoId in watchedLocked() }

    fun setWatched(videoId: String, watched: Boolean) {
        synchronized(watchedLock) {
            val set = watchedLocked()
            val changed = if (watched) set.add(videoId) else set.remove(videoId)
            // putStringSet needs a fresh set: the stored instance must not be mutated afterwards
            if (changed) prefs.edit().putStringSet(KEY_WATCHED_IDS, HashSet(set)).apply()
        }
    }

    // ── Legacy vault data (read and removed once by LegacyVaultMigration) ─

    override fun lastPosition(name: String): Long? = synchronized(positionsLock) { positionsLocked()[name] }

    override fun subtitleConfigJson(name: String): String? = prefs.getString("sub_config_$name", null)

    override fun removeVaultData(names: Collection<String>) {
        synchronized(positionsLock) {
            val map = positionsLocked()
            var changed = false
            names.forEach { if (map.remove(it) != null) changed = true }
            if (changed) persistPositionsLocked(map)
        }
        val editor = prefs.edit()
        names.forEach { editor.remove("sub_config_$it") }
        editor.remove(KEY_LOCKED_IDS)
        if (getLastResumableVideoId() in names) editor.remove(KEY_LAST_RESUMABLE_VIDEO_ID)
        editor.apply()
    }

    // ── Library UI Settings ──────────────────────────────────────────

    // The one-time gesture tutorial in the player: set when the user dismisses it
    fun isGestureHintShown(): Boolean = prefs.getBoolean(KEY_GESTURE_HINT_SHOWN, false)
    fun setGestureHintShown() = prefs.edit().putBoolean(KEY_GESTURE_HINT_SHOWN, true).apply()

    /** Counts "Clear thumbnail cache" runs; picks which frame the library thumbnails show (0 = the original 1 s frame). */
    fun getThumbnailEpoch(): Int = prefs.getInt(KEY_THUMBNAIL_EPOCH, 0)
    fun bumpThumbnailEpoch(): Int = (getThumbnailEpoch() + 1).also { prefs.edit().putInt(KEY_THUMBNAIL_EPOCH, it).apply() }

    fun getLibraryTab(default: String): String = prefs.getString(KEY_LIBRARY_TAB, default) ?: default
    fun saveLibraryTab(value: String) = prefs.edit().putString(KEY_LIBRARY_TAB, value).apply()

    fun getSortDirection(default: String): String = prefs.getString(KEY_SORT_DIRECTION, default) ?: default
    fun saveSortDirection(value: String) = prefs.edit().putString(KEY_SORT_DIRECTION, value).apply()

    fun getViewMode(default: String): String = prefs.getString(KEY_VIEW_MODE, default) ?: default
    fun saveViewMode(value: String) = prefs.edit().putString(KEY_VIEW_MODE, value).apply()

    fun getSortMode(default: String): String = prefs.getString(KEY_SORT_MODE, default) ?: default
    fun saveSortMode(value: String) = prefs.edit().putString(KEY_SORT_MODE, value).apply()

    fun getShowHidden(default: Boolean): Boolean = prefs.getBoolean(KEY_SHOW_HIDDEN, default)
    fun saveShowHidden(value: Boolean) = prefs.edit().putBoolean(KEY_SHOW_HIDDEN, value).apply()

    // Folders hidden from the library (normalised absolute paths, sub-folders follow); the files are never touched
    fun getExcludedFolders(): Set<String> = HashSet(prefs.getStringSet(KEY_EXCLUDED_FOLDERS, emptySet()) ?: emptySet())
    fun saveExcludedFolders(folders: Set<String>) {
        if (folders.isEmpty()) prefs.edit().remove(KEY_EXCLUDED_FOLDERS).apply()
        else prefs.edit().putStringSet(KEY_EXCLUDED_FOLDERS, HashSet(folders)).apply()
    }

    fun getLastResumableVideoId(): String? = prefs.getString(KEY_LAST_RESUMABLE_VIDEO_ID, null)
    fun saveLastResumableVideoId(id: String?) = prefs.edit().putString(KEY_LAST_RESUMABLE_VIDEO_ID, id).apply()

    // Recently opened links, newest first, already sanitised by the caller (no query string or fragment)
    fun getRecentLinks(): List<String> {
        val json = prefs.getString(KEY_RECENT_LINKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRecentLinks(links: List<String>) {
        if (links.isEmpty()) {
            prefs.edit().remove(KEY_RECENT_LINKS).apply()
            return
        }
        val arr = JSONArray()
        links.forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT_LINKS, arr.toString()).apply()
    }

    // Remembered audio track per library video ("lang|index"). Vault and network items are never stored.
    fun getAudioPref(videoId: String): String? = prefs.getString("audio_pref_$videoId", null)
    fun saveAudioPref(videoId: String, encoded: String) = prefs.edit().putString("audio_pref_$videoId", encoded).apply()
    fun clearAudioPref(videoId: String) = prefs.edit().remove("audio_pref_$videoId").apply()

    // Audio file attached to a library video ("active\nuri\nname"). Vault and network items are never stored.
    fun getExternalAudio(videoId: String): String? = prefs.getString("ext_audio_$videoId", null)
    fun saveExternalAudio(videoId: String, encoded: String) = prefs.edit().putString("ext_audio_$videoId", encoded).apply()
    fun clearExternalAudio(videoId: String) = prefs.edit().remove("ext_audio_$videoId").apply()

    // The all-files access explanation is shown once, before the first lock on API 30+

    // Vault videos keep their subtitle config in the vault index, never in these prefs.
    fun getVideoSubtitleConfig(videoId: String): VideoSubtitleConfig {
        val stored: String? = if (VaultIds.isVaultId(videoId)) {
            VaultIds.entryId(videoId)?.let { vaultStore.get(it)?.subtitleConfigJson }
        } else {
            prefs.getString("sub_config_$videoId", null)
        }
        val jsonStr = stored ?: return VideoSubtitleConfig()
        return try {
            val obj = JSONObject(jsonStr)
            val addedPaths = mutableListOf<String>()
            val addedArr = obj.optJSONArray("addedPaths")
            if (addedArr != null) {
                for (i in 0 until addedArr.length()) {
                    addedPaths.add(addedArr.getString(i))
                }
            }

            val selectedTrackIds = mutableListOf<String>()
            val selArr = obj.optJSONArray("selectedTrackIds")
            if (selArr != null) {
                for (i in 0 until selArr.length()) {
                    selectedTrackIds.add(selArr.getString(i))
                }
            }

            val positionName = obj.optString("position", SubtitlePosition.BOTTOM.name)
            val position = try { SubtitlePosition.valueOf(positionName) } catch (_: Exception) { SubtitlePosition.BOTTOM }

            val paddingDp = obj.optInt("paddingDp", 16)
            val syncOffsetMs = obj.optInt("syncOffsetMs", 0)

            VideoSubtitleConfig(addedPaths, selectedTrackIds, position, paddingDp, syncOffsetMs)
        } catch (e: Exception) {
            android.util.Log.w("SettingsRepository", "Settings parse failed: ${e.javaClass.simpleName}")
            VideoSubtitleConfig()
        }
    }

    /** True once a config was ever saved for the video (the user, or the auto pick, has touched its subtitles). */
    fun hasVideoSubtitleConfig(videoId: String): Boolean =
        if (VaultIds.isVaultId(videoId)) {
            VaultIds.entryId(videoId)?.let { vaultStore.get(it)?.subtitleConfigJson } != null
        } else {
            prefs.contains("sub_config_$videoId")
        }

    fun saveVideoSubtitleConfig(videoId: String, config: VideoSubtitleConfig) {
        try {
            val obj = JSONObject()
            val addedArr = JSONArray()
            config.addedPaths.forEach { addedArr.put(it) }
            obj.put("addedPaths", addedArr)

            val selArr = JSONArray()
            config.selectedTrackIds.forEach { selArr.put(it) }
            obj.put("selectedTrackIds", selArr)

            obj.put("position", config.position.name)
            obj.put("paddingDp", config.paddingDp)
            obj.put("syncOffsetMs", config.syncOffsetMs)

            val json = obj.toString()
            if (VaultIds.isVaultId(videoId)) {
                VaultIds.entryId(videoId)?.let { id -> vaultStore.updateAsync(id) { it.copy(subtitleConfigJson = json) } }
            } else {
                prefs.edit().putString("sub_config_$videoId", json).apply()
            }
        } catch (e: Exception) {
            android.util.Log.w("SettingsRepository", "Settings parse failed: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Re-keys everything stored for library video [oldId] to [newId] (a moved video gets a new MediaStore id): saved
     * position, watched flag, remembered audio track, subtitle config and the resume shortcut. Library ids only.
     */
    fun migrateVideoData(oldId: String, newId: String) {
        if (oldId == newId || VaultIds.isVaultId(oldId) || VaultIds.isVaultId(newId)) return
        synchronized(positionsLock) {
            val map = positionsLocked()
            map.remove(oldId)?.let { map[newId] = it; persistPositionsLocked(map) }
        }
        synchronized(watchedLock) {
            val set = watchedLocked()
            if (set.remove(oldId)) {
                set.add(newId)
                prefs.edit().putStringSet(KEY_WATCHED_IDS, HashSet(set)).apply()
            }
        }
        val editor = prefs.edit()
        prefs.getString("audio_pref_$oldId", null)?.let { editor.putString("audio_pref_$newId", it).remove("audio_pref_$oldId") }
        prefs.getString("ext_audio_$oldId", null)?.let { editor.putString("ext_audio_$newId", it).remove("ext_audio_$oldId") }
        prefs.getString("sub_config_$oldId", null)?.let { editor.putString("sub_config_$newId", it).remove("sub_config_$oldId") }
        if (getLastResumableVideoId() == oldId) editor.putString(KEY_LAST_RESUMABLE_VIDEO_ID, newId)
        editor.apply()
    }
}
