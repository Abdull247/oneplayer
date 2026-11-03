package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class TabReselectTest {
    @Test fun libraryClosesOpenFolderFirst() {
        assertEquals(ReselectAction.CloseFolder, decideReselect("library", atTop = false, folderOpen = true))
        assertEquals(ReselectAction.CloseFolder, decideReselect("library", atTop = true, folderOpen = true))
    }

    @Test fun libraryScrollsThenRefreshes() {
        assertEquals(ReselectAction.ScrollToTop, decideReselect("library", atTop = false, folderOpen = false))
        assertEquals(ReselectAction.Refresh, decideReselect("library", atTop = true, folderOpen = false))
    }

    @Test fun settingsOnlyScrolls() {
        assertEquals(ReselectAction.ScrollToTop, decideReselect("settings", atTop = false, folderOpen = false))
        assertEquals(ReselectAction.None, decideReselect("settings", atTop = true, folderOpen = false))
    }

    @Test fun vaultScrollsOnlyWhenUnlocked() {
        assertEquals(ReselectAction.ScrollToTop, decideReselect("vault", atTop = false, folderOpen = false, vaultAuthenticated = true))
        assertEquals(ReselectAction.None, decideReselect("vault", atTop = true, folderOpen = false, vaultAuthenticated = true))
        assertEquals(ReselectAction.None, decideReselect("vault", atTop = false, folderOpen = false, vaultAuthenticated = false))
    }

    @Test fun otherRoutesDoNothing() {
        assertEquals(ReselectAction.None, decideReselect("search", atTop = false, folderOpen = false))
        assertEquals(ReselectAction.None, decideReselect("player/1", atTop = true, folderOpen = true))
    }
}

class LibraryTabTest {
    @Test fun savedNamesRoundTripAndUnknownFallsBack() {
        for (tab in LibraryTab.entries) assertEquals(tab, libraryTabFromName(tab.name))
        assertEquals(LibraryTab.ALL_VIDEOS, libraryTabFromName("SOMETHING_NEWER"))
        assertEquals(LibraryTab.ALL_VIDEOS, libraryTabFromName(null))
    }

    @Test fun oldSavedValuesKeepTheirMeaning() {
        assertEquals(LibraryTab.FOLDERS, libraryTabFromName("FOLDERS"))
        assertEquals(LibraryTab.ALL_VIDEOS, libraryTabFromName("ALL_VIDEOS"))
    }

    @Test fun bothFolderTabsOpenAFolderThatReselectCloses() {
        assertEquals(true, folderOpenIn(LibraryTab.FOLDERS, "/a"))
        assertEquals(true, folderOpenIn(LibraryTab.ALL_FOLDERS, "/a"))
        assertEquals(false, folderOpenIn(LibraryTab.ALL_FOLDERS, null))
        assertEquals(false, folderOpenIn(LibraryTab.ALL_VIDEOS, "/a"))
        assertEquals(ReselectAction.CloseFolder, decideReselect("library", atTop = true, folderOpen = folderOpenIn(LibraryTab.ALL_FOLDERS, "/a")))
    }
}

class SavedLibraryEnumsTest {
    @Test fun knownNamesParse() {
        assertEquals(LibrarySortMode.SIZE, enumOrDefault("SIZE", LibrarySortMode.DATE))
        assertEquals(LibraryViewMode.LIST, enumOrDefault("LIST", LibraryViewMode.GRID))
    }

    @Test fun unknownOrMissingNamesFallBack() {
        assertEquals(LibrarySortMode.NAME, enumOrDefault("DURATION", LibrarySortMode.NAME))
        assertEquals(SortDirection.ASCENDING, enumOrDefault(null, SortDirection.ASCENDING))
    }
}
