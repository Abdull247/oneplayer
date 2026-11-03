package com.player1.app.transfer

import com.player1.app.model.VideoItem
import com.player1.app.viewmodel.FolderEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date

class FolderTransferTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root = "/storage/emulated/0"
    private val blocked = listOf("/data/user/0/com.player1.app/files", "$root/.Player1Vault")

    private fun video(id: String, path: String, size: Long = 10L) =
        VideoItem(id = id, title = id, path = path, extension = "mp4", durationMs = 1000, sizeBytes = size, dateAdded = Date(0))

    private val videos = listOf(
        video("1", "$root/Movies/Trips/a.mp4"),
        video("2", "$root/Movies/Trips/2024/b.mp4"),
        video("3", "$root/Movies/Trips/2024/Rome/c.mp4"),
        video("4", "$root/Movies/Tripsy/d.mp4"),
        video("5", "$root/Download/e.mp4")
    )

    // ── Which videos a folder holds ──

    @Test fun folderHoldsVideosAtAnyDepthButNotSiblingsWithTheSamePrefix() {
        assertEquals(listOf("1", "2", "3"), FolderTransfer.videosUnder(listOf("$root/Movies/Trips"), videos).map { it.id })
    }

    @Test fun nestedSelectionsCountEachVideoOnce() {
        val ids = FolderTransfer.videosUnder(listOf("$root/Movies/Trips/2024", "$root/Movies/Trips", "$root/Movies/Trips/"), videos).map { it.id }
        assertEquals(listOf("1", "2", "3"), ids)
    }

    @Test fun topLevelDropsDescendantsAndDuplicates() {
        val tops = FolderTransfer.topLevel(listOf("$root/Movies/Trips/2024", "$root/Movies/Trips/", "$root/Download", "$root/Download"))
        assertEquals(listOf("$root/Movies/Trips", "$root/Download"), tops)
        assertEquals(2, FolderTransfer.topLevel(listOf("$root/Movies/Trips", "$root/Movies/Tripsy")).size)
    }

    @Test fun isSameOrInsideUsesWholeSegments() {
        assertTrue(FolderTransfer.isSameOrInside("/a/b", "/a/b"))
        assertTrue(FolderTransfer.isSameOrInside("/a/b/c", "/a/b/"))
        assertFalse(FolderTransfer.isSameOrInside("/a/bc", "/a/b"))
        assertFalse(FolderTransfer.isSameOrInside("/a", "/a/b"))
        assertFalse(FolderTransfer.isSameOrInside("/a", ""))
    }

    // ── Where videos land ──

    @Test fun targetKeepsTheSourceNameAndRelativeSubfolders() {
        assertEquals("/d/Trips", FolderTransfer.targetFolder("$root/Movies/Trips", "$root/Movies/Trips", "/d"))
        assertEquals("/d/Trips/2024/Rome", FolderTransfer.targetFolder("$root/Movies/Trips", "$root/Movies/Trips/2024/Rome", "/d/"))
    }

    @Test fun planGivesEachVideoItsOwnFolder() {
        val plan = FolderTransfer.plan(listOf("$root/Movies/Trips"), FolderTransfer.videosUnder(listOf("$root/Movies/Trips"), videos), "$root/Archive")
        assertEquals(
            listOf("$root/Archive/Trips", "$root/Archive/Trips/2024", "$root/Archive/Trips/2024/Rome"),
            plan.map { it.destFolder }
        )
        assertEquals(listOf("1", "2", "3"), plan.map { it.id })
    }

    @Test fun twoSourcesWithTheSameNameMergeIntoOneFolder() {
        val vs = listOf(video("1", "/storage/A/Clips/x.mp4"), video("2", "/storage/B/Clips/y.mp4"))
        val plan = FolderTransfer.plan(listOf("/storage/A/Clips", "/storage/B/Clips"), vs, "$root/Movies")
        assertEquals(listOf("$root/Movies/Clips", "$root/Movies/Clips"), plan.map { it.destFolder })
    }

    // ── Refusals ──

    private fun check(folders: List<String>, dest: String) = FolderTransfer.validateMove(
        folders, FolderTransfer.videosUnder(folders, videos), dest, blocked
    )

    @Test fun refusesAFolderMovedIntoItselfOrADescendant() {
        assertEquals("Can't move a folder into itself", check(listOf("$root/Movies/Trips"), "$root/Movies/Trips"))
        assertEquals("Can't move a folder into itself", check(listOf("$root/Movies/Trips"), "$root/Movies/Trips/2024"))
        assertEquals("Can't move a folder into itself or its subfolders", check(listOf("$root/Movies/Trips", "$root/Download"), "$root/Movies/Trips/x"))
    }

    @Test fun aSiblingWithTheSamePrefixIsAFineDestination() {
        assertNull(check(listOf("$root/Movies/Trips"), "$root/Movies/Tripsy"))
    }

    @Test fun movingIntoTheParentChangesNothing() {
        assertEquals("Already in this folder", check(listOf("$root/Movies/Trips"), "$root/Movies"))
    }

    @Test fun onlyOneSourceAlreadyInPlaceStillMoves() {
        assertNull(check(listOf("$root/Movies/Trips", "$root/Download"), "$root/Movies"))
    }

    @Test fun refusesBlockedAndInvalidDestinations() {
        assertEquals("This folder can't be used", check(listOf("$root/Download"), "$root/.Player1Vault"))
        assertEquals("Apps' private folders can't be used", check(listOf("$root/Download"), "$root/Android/data/x"))
        assertEquals("Invalid folder", check(listOf("$root/Download"), "relative"))
    }

    @Test fun refusesVolumeRootsAndFoldersHoldingAppStorage() {
        assertEquals("This folder can't be moved", FolderTransfer.validateMove(listOf(root), videos, "/storage/ABCD-1234/x", blocked))
        val holdingVault = listOf(video("9", "$root/Movies/v.mp4"))
        assertEquals("This folder can't be moved", FolderTransfer.validateMove(listOf("$root/Movies"), holdingVault, "/storage/ABCD-1234/x", listOf("$root/Movies/.vault")))
    }

    @Test fun refusesWhenThereAreNoVideos() {
        assertEquals("Nothing to move", FolderTransfer.validateMove(listOf("$root/Empty"), videos, "$root/Movies", blocked))
        assertEquals("Nothing to move", FolderTransfer.validateMove(emptyList(), videos, "$root/Movies", blocked))
    }

    // ── Destination suggestions ──

    @Test fun suggestionsLeaveOutSourcesTheirSubfoldersExcludedAndHidden() {
        val all = listOf(
            FolderEntry("$root/Movies/Trips", 1),
            FolderEntry("$root/Movies/Trips/2024", 1),
            FolderEntry("$root/Movies/Tripsy", 1),
            FolderEntry("$root/Download", 1),
            FolderEntry("$root/.hidden", 1),
            FolderEntry("$root/Skip", 1)
        )
        val out = FolderTransfer.suggestedDestinations(all, setOf("$root/Skip"), listOf("$root/Movies/Trips"), blocked).map { it.path }
        assertEquals(listOf("$root/Movies/Tripsy", "$root/Download"), out)
    }

    @Test fun suggestionsHideTheSharedParentOnly() {
        val all = listOf(FolderEntry("$root/Movies", 1), FolderEntry("$root/Download", 1))
        val same = FolderTransfer.suggestedDestinations(all, emptySet(), listOf("$root/Movies/A", "$root/Movies/B"), blocked).map { it.path }
        assertEquals(listOf("$root/Download"), same)
        val mixed = FolderTransfer.suggestedDestinations(all, emptySet(), listOf("$root/Movies/A", "$root/Download/B"), blocked).map { it.path }
        assertEquals(listOf("$root/Movies", "$root/Download"), mixed)
    }

    // ── Emptied folders ──

    @Test fun protectedFoldersAreRootsAndStandardTopLevelFolders() {
        assertTrue(FolderTransfer.isProtectedFolder("/storage/emulated/0"))
        assertTrue(FolderTransfer.isProtectedFolder("/storage/ABCD-1234"))
        assertTrue(FolderTransfer.isProtectedFolder("/storage/emulated/0/Movies"))
        assertTrue(FolderTransfer.isProtectedFolder("/storage/ABCD-1234/DCIM/"))
        assertTrue(FolderTransfer.isProtectedFolder("/storage"))
        assertFalse(FolderTransfer.isProtectedFolder("/storage/emulated/0/Movies/Trips"))
        assertFalse(FolderTransfer.isProtectedFolder("/storage/emulated/0/Clips"))
    }

    @Test fun removesOnlyFoldersThatAreCompletelyEmpty() {
        val src = tmp.newFolder("Trips")
        File(src, "2024/Rome").mkdirs()
        File(src, "empty").mkdirs()
        File(src, "2024/notes.txt").writeText("keep me")
        val gone = FolderTransfer.removeEmptyTree(src) { false }
        assertFalse(gone)
        assertTrue(src.isDirectory)
        assertTrue(File(src, "2024/notes.txt").isFile)
        assertFalse(File(src, "2024/Rome").exists())
        assertFalse(File(src, "empty").exists())
    }

    @Test fun removesTheWholeTreeWhenNothingIsLeft() {
        val src = tmp.newFolder("Trips")
        File(src, "a/b/c").mkdirs()
        assertTrue(FolderTransfer.removeEmptyTree(src) { false })
        assertFalse(src.exists())
    }

    @Test fun aLeftoverSidecarOrHiddenFileKeepsTheFolder() {
        val src = tmp.newFolder("Trips")
        File(src, "x.srt").writeText("1")
        File(src, ".nomedia").writeText("")
        assertFalse(FolderTransfer.removeEmptyTree(src) { false })
        assertTrue(src.isDirectory)
    }

    @Test fun neverRemovesAProtectedFolder() {
        val src = tmp.newFolder("Movies")
        File(src, "sub").mkdirs()
        assertFalse(FolderTransfer.removeEmptyTree(src) { it == src.path })
        assertTrue(src.isDirectory)
        assertFalse(File(src, "sub").exists())
    }

    @Test fun aSymbolicLinkIsNeverEntered() {
        val outside = tmp.newFolder("outside")
        File(outside, "empty").mkdirs()
        val src = tmp.newFolder("Trips")
        val link = File(src, "link")
        try {
            java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
        } catch (e: Exception) {
            org.junit.Assume.assumeNoException("Symbolic links are not available here", e)
        }
        assertFalse(FolderTransfer.removeEmptyTree(src) { false })
        assertTrue(File(outside, "empty").isDirectory)
    }

    @Test fun aMissingFolderIsLeftAlone() {
        assertFalse(FolderTransfer.removeEmptyTree(File(tmp.root, "nope")) { false })
    }

    // ── Wording ──

    @Test fun deleteTitleNamesFoldersAndVideos() {
        assertEquals("Delete 3 folders with 41 videos?", LibraryTransferText.deleteFoldersTitle(3, 41))
        assertEquals("Delete 1 folder with 1 video?", LibraryTransferText.deleteFoldersTitle(1, 1))
        assertEquals("Move 2 folders to", LibraryTransferText.folderSheetTitle(2))
        assertEquals("Move 1 folder to", LibraryTransferText.folderSheetTitle(1))
    }

    @Test fun deletedMessage() {
        assertEquals("Deleted 41 videos", LibraryTransferText.foldersDeleted(41, 0, 0))
        assertEquals("Deleted 1 video, 2 folders left in place", LibraryTransferText.foldersDeleted(1, 0, 2))
        assertEquals("3 deleted, 1 not deleted", LibraryTransferText.foldersDeleted(3, 1, 0))
        assertEquals("No videos were deleted", LibraryTransferText.foldersDeleted(0, 4, 1))
    }
}
