package com.player1.app.vault

/** Pure rules that keep vault videos from surfacing outside the unlocked vault. */
object VaultSessionRules {
    /** Resume state (last-resumable shortcut, launch prompt) is never recorded for a vault video. */
    fun shouldRecordResume(videoId: String): Boolean = !VaultIds.isVaultId(videoId)

    /** Library video ids are MediaStore ids (numeric); anything else in the resume prefs is a leftover vault name or id. */
    fun isLibraryVideoId(videoId: String): Boolean = videoId.toLongOrNull() != null

    /**
     * The vault session survives only on the vault route and the player (a vault video plays from there).
     * A null route means the navigation graph is not set up yet and must not end the session.
     */
    fun routeKeepsSession(route: String?): Boolean =
        route == null || route == "vault" || route.startsWith("player/")

    /** Cached thumbnail folders are named by MediaStore id; any other name is a leaked vault folder. */
    fun isLeakedThumbnailDirName(name: String): Boolean = name.toLongOrNull() == null
}

/** Counts holders of one shared flag so it is set by the first and cleared by the last. Main thread only. */
class FlagRefCount {
    private var count = 0

    /** Returns true when the flag must now be set (first holder). */
    fun acquire(): Boolean = (++count == 1)

    /** Returns true when the flag must now be cleared (last holder gone). */
    fun release(): Boolean {
        if (count == 0) return false
        return --count == 0
    }
}
