package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TreeDocumentPathsTest {
    private val sd = { uuid: String -> if (uuid == "1A2B-3C4D") "/storage/1A2B-3C4D/" else null }

    private fun path(docId: String?, primaryRoot: String = PRIMARY_STORAGE_ROOT) =
        treeDocumentIdToPath(docId, primaryRoot, sd)

    @Test
    fun primaryRoot() {
        assertEquals("/storage/emulated/0", path("primary:"))
    }

    @Test
    fun primaryNested() {
        assertEquals("/storage/emulated/0/Movies/X", path("primary:Movies/X"))
    }

    @Test
    fun trailingSlashIsRemoved() {
        assertEquals("/storage/emulated/0/Movies/X", path("primary:Movies/X/"))
    }

    @Test
    fun secondaryUserPrimaryRoot() {
        assertEquals("/storage/emulated/10/Movies/X", path("primary:Movies/X", "/storage/emulated/10/"))
        assertEquals("/storage/emulated/10", path("primary:", "/storage/emulated/10"))
    }

    @Test
    fun knownSecondaryVolume() {
        assertEquals("/storage/1A2B-3C4D/DCIM", path("1A2B-3C4D:DCIM"))
        assertEquals("/storage/1A2B-3C4D", path("1A2B-3C4D:"))
    }

    @Test
    fun unknownVolumeIsNull() {
        assertNull(path("FFFF-0000:DCIM"))
    }

    @Test
    fun malformedOrVirtualIdsAreNull() {
        assertNull(path(null))
        assertNull(path(""))
        assertNull(path("nocolon"))
        assertNull(path("home:Documents"))
        assertNull(path("raw:relative"))
    }

    @Test
    fun rawAbsolutePathIsKept() {
        assertEquals("/storage/emulated/0/Download/a", path("raw:/storage/emulated/0/Download/a/"))
    }

    @Test
    fun primaryRootIsDetectedForRejection() {
        val root = "/storage/emulated/10"
        assertEquals(root, path("primary:", root))
        assertEquals(true, path("primary:", root) == normalizeFolderPath(root))
        assertEquals(false, path("primary:Movies", root) == normalizeFolderPath(root))
    }
}
