package com.player1.app.vault

import java.io.File
import java.util.UUID

/** What the migration needs from the store (implemented by [VaultStore]; faked in JVM tests). */
interface MigrationTarget {
    val migratedLegacy: Boolean
    fun entries(): List<VaultEntry>

    /** Adds [newEntries], marks the migration done and persists; throws if the index could not be written. */
    suspend fun commitMigration(newEntries: List<VaultEntry>)
}

/** Read access plus key removal for the old `vault_prefs` file (PIN keys live there too and are never removed). */
interface LegacyVaultPrefs {
    fun getString(key: String): String?
    fun getLong(key: String, default: Long): Long
    fun getInt(key: String, default: Int): Int
    fun allKeys(): Set<String>
    fun remove(keys: Collection<String>)
}

/** Old per-video data kept in `player1_prefs` under the legacy vault file names. */
interface LegacySettingsPrefs {
    fun lastPosition(name: String): Long?
    fun subtitleConfigJson(name: String): String?

    /** Removes positions, subtitle config, the locked-ids set and a matching last-resumable id. */
    fun removeVaultData(names: Collection<String>)
}

/**
 * One-time move of the pre-index vault (file names + prefs) into the [VaultStore] index. Files are never renamed
 * or deleted; the index is written first and the old keys are removed only after that succeeded.
 */
object LegacyVaultMigration {
    private val STAMP_PREFIX = Regex("^\\.(\\d+)_\\d+_")
    private val META_PREFIXES = listOf("orig_path_", "duration_", "width_", "height_", "size_", "date_")

    /** Original file name when known, otherwise the stored name minus the `.<stamp>_<i>_` prefix. */
    fun legacyDisplayName(storedName: String): String {
        val stripped = storedName.replaceFirst(STAMP_PREFIX, "")
        val name = if (stripped.startsWith('.')) stripped.trimStart('.') else stripped
        return name.ifBlank { storedName }
    }

    fun androidMimeLookup(extension: String): String? =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)

    /**
     * Idempotent: does nothing but a name-agnostic sweep of leftover legacy keys once the store says it is migrated.
     * [mimeForExtension] maps a lower-case extension to a MIME type (MimeTypeMap on a device).
     */
    suspend fun migrate(
        dir: File,
        vaultPrefs: LegacyVaultPrefs,
        settingsPrefs: LegacySettingsPrefs,
        store: MigrationTarget,
        mimeForExtension: (String) -> String? = ::androidMimeLookup,
        newId: () -> String = { UUID.randomUUID().toString() }
    ) {
        if (store.migratedLegacy) {
            sweepVaultPrefs(vaultPrefs)
            return
        }

        // 1. Settle .part copies left by an interrupted lock: original still there -> discard, else keep the copy
        dir.listFiles { f -> f.isFile && f.name.endsWith(VaultStore.PART_SUFFIX) }?.forEach { part ->
            val name = part.name.removeSuffix(VaultStore.PART_SUFFIX)
            val orig = vaultPrefs.getString("orig_path_$name")
            if (orig != null && File(orig).exists()) {
                part.delete()
            } else {
                val target = File(dir, name)
                if (!part.renameTo(target)) {
                    runCatching { part.copyTo(target, overwrite = true); part.delete() }
                }
            }
        }

        // 2.-6. One entry per file the index does not know yet (no renames, so nothing can be lost)
        val known = store.entries().map { it.storedName }.toSet()
        val files = (dir.listFiles() ?: emptyArray())
            .filter { it.isFile && !VaultStore.isReservedName(it.name) && it.name !in known }
            .sortedBy { it.name }

        val newEntries = files.map { file ->
            val name = file.name
            val origPath = vaultPrefs.getString("orig_path_$name")?.takeIf { it.isNotBlank() }
            val displayName = origPath?.let { it.substringAfterLast('/').substringAfterLast('\\') }
                ?.takeIf { it.isNotBlank() } ?: legacyDisplayName(name)
            val size = vaultPrefs.getLong("size_$name", -1L).takeIf { it > 0 } ?: file.length()
            val modified = file.lastModified()
            VaultEntry(
                id = newId(),
                storedName = name,
                originalPath = origPath,
                relativePath = null,
                volumeName = null,
                displayName = displayName,
                mimeType = mimeForExtension(displayName.substringAfterLast('.', "").lowercase()) ?: "video/mp4",
                sizeBytes = size,
                durationMs = vaultPrefs.getLong("duration_$name", 0L),
                width = vaultPrefs.getInt("width_$name", 0),
                height = vaultPrefs.getInt("height_$name", 0),
                dateAdded = vaultPrefs.getLong("date_$name", modified),
                dateModified = modified,
                lockedAt = STAMP_PREFIX.find(name)?.groupValues?.get(1)?.toLongOrNull() ?: modified,
                mediaStoreId = null,
                positionMs = settingsPrefs.lastPosition(name) ?: 0L,
                subtitleConfigJson = settingsPrefs.subtitleConfigJson(name)
            )
        }

        // 7. Index first; if this throws the old keys stay and the next start retries
        store.commitMigration(newEntries)

        // Only now remove the old keys (best effort: a failure here leaves harmless leftovers)
        runCatching { settingsPrefs.removeVaultData(newEntries.map { it.storedName }) }
        runCatching { sweepVaultPrefs(vaultPrefs) }
    }

    /** Removes every legacy per-video key from `vault_prefs`; the PIN and security-question keys never match. */
    private fun sweepVaultPrefs(prefs: LegacyVaultPrefs) {
        val stale = prefs.allKeys().filter { key -> META_PREFIXES.any { key.startsWith(it) } }
        if (stale.isNotEmpty()) prefs.remove(stale)
    }
}
