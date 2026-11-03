package com.player1.app.viewmodel

/** What re-tapping the already-active bottom tab does on the current screen. */
enum class ReselectAction { None, CloseFolder, ScrollToTop, Refresh }

/**
 * First re-tap closes an open folder, then scrolls back to the top; only the library refreshes once already at the
 * top. The other tabs do nothing more than the nav pulse, and so does a locked vault (PIN screens).
 */
fun decideReselect(route: String, atTop: Boolean, folderOpen: Boolean, vaultAuthenticated: Boolean = true): ReselectAction =
    when (route) {
        "library" -> when {
            folderOpen -> ReselectAction.CloseFolder
            !atTop -> ReselectAction.ScrollToTop
            else -> ReselectAction.Refresh
        }
        "vault" -> if (vaultAuthenticated && !atTop) ReselectAction.ScrollToTop else ReselectAction.None
        "settings" -> if (!atTop) ReselectAction.ScrollToTop else ReselectAction.None
        else -> ReselectAction.None
    }

/** The saved library tab; a missing or unknown name (older or newer build) falls back to All videos instead of crashing. */
fun libraryTabFromName(name: String?): LibraryTab = LibraryTab.entries.firstOrNull { it.name == name } ?: LibraryTab.ALL_VIDEOS

/** Tabs that list folders first and open one to show its videos (Folders and All folders). */
val LibraryTab.hasFolders: Boolean get() = this != LibraryTab.ALL_VIDEOS

/** True while a folder is open in a folder-based tab: what a re-tap of the Library tab closes first. */
fun folderOpenIn(tab: LibraryTab, folder: String?): Boolean = tab.hasFolders && folder != null

/** Saved library view mode / sort mode / direction: an unknown name (older or newer build) falls back instead of crashing the ViewModel. */
inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T = enumValues<T>().firstOrNull { it.name == name } ?: default
