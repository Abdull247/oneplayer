package com.player1.app.transfer

import com.player1.app.viewmodel.FolderEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRulesTest {
    private val blocked = listOf("/data/user/0/com.player1.app/files", "/storage/emulated/0/.Player1Vault")
    private val root = "/storage/emulated/0"

    private fun rejected(c: DestinationCheck) = c is DestinationCheck.Rejected

    @Test fun movingIntoTheSameFolderIsRejected() {
        val c = TransferRules.validate(FileOp.MOVE, "$root/Movies/a", listOf("$root/Movies/a/x.mp4"), blocked)
        assertEquals(DestinationCheck.Rejected("Already in this folder"), c)
        val many = TransferRules.validate(FileOp.MOVE, "$root/Movies/a/", listOf("$root/Movies/a/x.mp4", "$root/Movies/a/y.mp4"), blocked)
        assertEquals(DestinationCheck.Rejected("All of them are already in this folder"), many)
    }

    @Test fun copyingIntoTheSameFolderIsAllowed() {
        assertEquals(DestinationCheck.Ok, TransferRules.validate(FileOp.COPY, "$root/Movies/a", listOf("$root/Movies/a/x.mp4"), blocked))
    }

    @Test fun aMoveWithSomeFilesAlreadyThereOnlyWorksOnTheRest() {
        val src = listOf("$root/Movies/a/x.mp4", "$root/DCIM/y.mp4")
        assertEquals(DestinationCheck.Ok, TransferRules.validate(FileOp.MOVE, "$root/Movies/a", src, blocked))
        val (work, there) = TransferRules.partition(FileOp.MOVE, "$root/Movies/a", src)
        assertEquals(listOf("$root/DCIM/y.mp4"), work)
        assertEquals(listOf("$root/Movies/a/x.mp4"), there)
    }

    @Test fun folderPrefixIsNotTheSameFolder() {
        val (work, there) = TransferRules.partition(FileOp.MOVE, "$root/Movies/a", listOf("$root/Movies/ab/x.mp4"))
        assertEquals(1, work.size)
        assertTrue(there.isEmpty())
    }

    @Test fun invalidAndPrivateDestinationsAreRejected() {
        val src = listOf("$root/DCIM/x.mp4")
        val bad = listOf(
            "", "relative/dir", "$root/../etc", "$root/Android/data/com.other.app/files", "$root/Android/obb/x",
            "/data/user/0/com.player1.app/files/hidden_vault", "/storage/emulated/0/.Player1Vault"
        )
        for (dest in bad) {
            assertTrue("$dest must be rejected", rejected(TransferRules.validate(FileOp.COPY, dest, src, blocked)))
        }
        assertEquals(DestinationCheck.Ok, TransferRules.validate(FileOp.COPY, "$root/Android/media/x", src, blocked))
        assertTrue(rejected(TransferRules.validate(FileOp.COPY, "$root/Movies", emptyList(), blocked)))
    }

    @Test fun blockedRootMatchesWholeSegmentsOnly() {
        assertEquals(DestinationCheck.Ok, TransferRules.checkDestination("/storage/emulated/0/.Player1VaultBackup", blocked))
    }

    @Test fun folderNames() {
        assertNull(TransferRules.folderNameError("Holidays 2026"))
        assertNotNull(TransferRules.folderNameError("   "))
        assertNotNull(TransferRules.folderNameError("a/b"))
        assertNotNull(TransferRules.folderNameError("what?"))
        assertNotNull(TransferRules.folderNameError(".hidden"))
        assertNotNull(TransferRules.folderNameError(".."))
        assertNotNull(TransferRules.folderNameError("x".repeat(300)))
    }

    @Test fun freeSpaceKeepsAMargin() {
        val mb = 1024L * 1024
        assertTrue(TransferRules.hasSpace(100 * mb, 200 * mb))
        assertFalse(TransferRules.hasSpace(100 * mb, 150 * mb))
        assertFalse(TransferRules.hasSpace(-1, 10_000 * mb))
        assertTrue(TransferRules.hasSpace(0, TransferRules.COPY_MARGIN_BYTES))
    }

    @Test fun suggestionsDropExcludedHiddenBlockedAndTheMoveSource() {
        val folders = listOf(
            FolderEntry("$root/Movies/a", 3),
            FolderEntry("$root/Movies/b", 2),
            FolderEntry("$root/Movies/b/sub", 1),
            FolderEntry("$root/.secret", 1),
            FolderEntry("/storage/emulated/0/.Player1Vault", 1),
            FolderEntry("$root/Hidden", 4)
        )
        val excluded = setOf("$root/Hidden")
        val src = listOf("$root/Movies/a/x.mp4", "$root/Movies/a/y.mp4")
        val move = TransferRules.suggestedFolders(FileOp.MOVE, folders, excluded, src, blocked).map { it.path }
        assertEquals(listOf("$root/Movies/b", "$root/Movies/b/sub"), move)
        val copy = TransferRules.suggestedFolders(FileOp.COPY, folders, excluded, src, blocked).map { it.path }
        assertEquals(listOf("$root/Movies/a", "$root/Movies/b", "$root/Movies/b/sub"), copy)
        // Files from two folders: neither folder is "the" current one
        val mixed = TransferRules.suggestedFolders(FileOp.MOVE, folders, excluded, src + "$root/Movies/b/z.mp4", blocked).map { it.path }
        assertTrue("$root/Movies/a" in mixed && "$root/Movies/b" in mixed)
    }
}
