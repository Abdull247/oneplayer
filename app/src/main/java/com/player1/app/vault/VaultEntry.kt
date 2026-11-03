package com.player1.app.vault

/** Where an entry's file lives: the app-private `hidden_vault` directory, or the hidden shared vault directory. */
enum class VaultLocation { PRIVATE, SHARED }

/**
 * One video held in the private vault. [storedName] is the file name inside `filesDir/hidden_vault`
 * (or inside the shared vault directory when [location] is SHARED)
 * (no extension for videos locked by this version; legacy names are kept as they were on disk).
 */
data class VaultEntry(
    val id: String,
    val storedName: String,
    val originalPath: String?,
    val relativePath: String?,
    val volumeName: String?,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val lockedAt: Long,
    val mediaStoreId: Long?,
    val positionMs: Long = 0L,
    val subtitleConfigJson: String? = null,
    val location: VaultLocation = VaultLocation.PRIVATE
)

/** Vault videos use the opaque id "vault-<uuid>" in the UI and navigation; it can never be a MediaStore id. */
object VaultIds {
    const val PREFIX = "vault-"

    fun isVaultId(videoId: String): Boolean = videoId.startsWith(PREFIX)

    fun toVideoId(entryId: String): String = PREFIX + entryId

    /** The entry id behind a vault video id, or null if [videoId] is not a vault id. */
    fun entryId(videoId: String): String? =
        if (isVaultId(videoId)) videoId.substring(PREFIX.length).takeIf { it.isNotEmpty() } else null
}
