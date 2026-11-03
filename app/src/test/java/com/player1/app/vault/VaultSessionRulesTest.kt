package com.player1.app.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSessionRulesTest {
    @Test fun resumeIsNeverRecordedForVaultIds() {
        assertFalse(VaultSessionRules.shouldRecordResume("vault-3f2a"))
        assertTrue(VaultSessionRules.shouldRecordResume("12345"))
    }

    @Test fun onlyNumericIdsAreLibraryIds() {
        assertTrue(VaultSessionRules.isLibraryVideoId("42"))
        assertFalse(VaultSessionRules.isLibraryVideoId("vault-42"))
        assertFalse(VaultSessionRules.isLibraryVideoId(".1700_0_movie.mp4"))
    }

    @Test fun sessionSurvivesOnlyVaultAndPlayerRoutes() {
        assertTrue(VaultSessionRules.routeKeepsSession("vault"))
        assertTrue(VaultSessionRules.routeKeepsSession("player/{videoId}"))
        assertTrue(VaultSessionRules.routeKeepsSession(null))
        assertFalse(VaultSessionRules.routeKeepsSession("library"))
        assertFalse(VaultSessionRules.routeKeepsSession("settings"))
        assertFalse(VaultSessionRules.routeKeepsSession("settings/theme"))
    }

    @Test fun leakedThumbnailFolders() {
        assertTrue(VaultSessionRules.isLeakedThumbnailDirName("vault-abc"))
        assertTrue(VaultSessionRules.isLeakedThumbnailDirName(".1700_0_movie.mp4"))
        assertFalse(VaultSessionRules.isLeakedThumbnailDirName("987"))
    }

    @Test fun flagRefCountSetsOnFirstAndClearsOnLast() {
        val c = FlagRefCount()
        assertTrue(c.acquire())
        assertFalse(c.acquire())
        assertFalse(c.release())
        assertTrue(c.release())
        assertFalse(c.release())
        assertTrue(c.acquire())
    }
}
