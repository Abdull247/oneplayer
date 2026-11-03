package com.player1.app.ui.components

import com.player1.app.model.VideoItem
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoActionsTest {
    private fun available(ctx: ActionContext, candidates: List<VideoAction> = VideoAction.entries) =
        availableActions(candidates, ctx).toSet()

    @Test fun libraryItemMenu() {
        val menu = availableActions(ItemMenuActions, ActionContext(ActionScope.Library))
        assertEquals(
            listOf(
                VideoAction.Play, VideoAction.PlayNext, VideoAction.AddToQueue, VideoAction.Share,
                VideoAction.Copy, VideoAction.Move, VideoAction.Lock, VideoAction.Rename, VideoAction.Details, VideoAction.Delete,
                VideoAction.Select
            ),
            menu
        )
    }

    @Test fun vaultItemHasNoShareRenameQueueOrLock() {
        val menu = availableActions(ItemMenuActions, ActionContext(ActionScope.Vault))
        assertEquals(
            listOf(VideoAction.Play, VideoAction.Unlock, VideoAction.Details, VideoAction.Delete, VideoAction.Select),
            menu
        )
        for (a in listOf(VideoAction.Share, VideoAction.Rename, VideoAction.PlayNext, VideoAction.AddToQueue, VideoAction.Lock, VideoAction.Copy, VideoAction.Move)) {
            assertFalse("$a must not apply to a vault item", a.isAvailable(ActionContext(ActionScope.Vault)))
            assertFalse("$a must not apply to vault selections", a.isAvailable(ActionContext(ActionScope.Vault, 5, inSelectionBar = true)))
        }
    }

    @Test fun folderMenuIsSelectLockDetails() {
        assertEquals(
            listOf(VideoAction.Select, VideoAction.Lock, VideoAction.Details),
            availableActions(FolderMenuActions, ActionContext(ActionScope.Folder, count = 12))
        )
        assertEquals(
            setOf(VideoAction.Select, VideoAction.Lock, VideoAction.Details),
            available(ActionContext(ActionScope.Folder, count = 12))
        )
    }

    @Test fun emptyTargetsOfferNothing() {
        assertTrue(available(ActionContext(ActionScope.Library, 0)).isEmpty())
        assertTrue(available(ActionContext(ActionScope.Folder, 0)).isEmpty())
    }

    @Test fun renameOnlyForASingleLibraryVideo() {
        assertTrue(VideoAction.Rename.isAvailable(ActionContext(ActionScope.Library, 1, inSelectionBar = true)))
        assertFalse(VideoAction.Rename.isAvailable(ActionContext(ActionScope.Library, 2, inSelectionBar = true)))
    }

    @Test fun selectionBarMoreSheet() {
        val single = availableActions(MoreSheetActions, ActionContext(ActionScope.Library, 1, inSelectionBar = true))
        assertEquals(
            listOf(VideoAction.Copy, VideoAction.Move, VideoAction.Details, VideoAction.Rename, VideoAction.PlayNext, VideoAction.AddToQueue),
            single
        )
        val several = availableActions(MoreSheetActions, ActionContext(ActionScope.Library, 3, inSelectionBar = true))
        assertEquals(listOf(VideoAction.Copy, VideoAction.Move, VideoAction.Details, VideoAction.PlayNext, VideoAction.AddToQueue), several)
        val vault = availableActions(MoreSheetActions, ActionContext(ActionScope.Vault, 3, inSelectionBar = true))
        assertEquals(listOf(VideoAction.Details), vault)
    }

    @Test fun barHasNoPlayOrSelect() {
        val ctx = ActionContext(ActionScope.Library, 1, inSelectionBar = true)
        assertFalse(VideoAction.Play.isAvailable(ctx))
        assertFalse(VideoAction.Select.isAvailable(ctx))
        assertTrue(VideoAction.Share.isAvailable(ctx))
        assertTrue(VideoAction.Lock.isAvailable(ctx))
        assertTrue(VideoAction.Delete.isAvailable(ctx))
    }

    @Test fun copyAndMoveAreLibraryOnlyAndPauseDuringATransfer() {
        for (a in listOf(VideoAction.Copy, VideoAction.Move)) {
            assertTrue(a.isAvailable(ActionContext(ActionScope.Library, 3, inSelectionBar = true)))
            assertFalse(a.isAvailable(ActionContext(ActionScope.Vault)))
            assertFalse(a.isAvailable(ActionContext(ActionScope.Folder, 4)))
            assertFalse(a.isAvailable(ActionContext(ActionScope.Library, 1, transferRunning = true)))
        }
        assertEquals("Copy to…", VideoAction.Copy.label(ActionScope.Library))
        assertEquals("Move to…", VideoAction.Move.label(ActionScope.Library))
    }

    @Test fun lockAndUnlockAreNeverBothOffered() {
        for (scope in ActionScope.entries) {
            val both = VideoAction.Lock.isAvailable(ActionContext(scope)) && VideoAction.Unlock.isAvailable(ActionContext(scope))
            assertFalse(both)
        }
    }

    @Test fun labels() {
        assertEquals("Add to Vault", VideoAction.Lock.label(ActionScope.Library))
        assertEquals("Lock folder", VideoAction.Lock.label(ActionScope.Folder))
        assertEquals("Unlock from Vault", VideoAction.Unlock.label(ActionScope.Vault))
        assertEquals("Play next", VideoAction.PlayNext.label(ActionScope.Library))
    }

    @Test fun dialogActions() {
        assertEquals(
            setOf(VideoAction.Copy, VideoAction.Move, VideoAction.Rename, VideoAction.Details, VideoAction.Delete),
            VideoAction.entries.filter { it.opensDialog }.toSet()
        )
    }

    // ── delete summary ───────────────────────────────────────────────

    @Test fun formatBytesUnits() {
        val us = Locale.US
        assertEquals("0 B", formatBytes(0, us))
        assertEquals("1023 B", formatBytes(1023, us))
        assertEquals("1.0 KB", formatBytes(1024, us))
        assertEquals("1.5 MB", formatBytes(1_572_864, us))
        assertEquals("350.2 MB", formatBytes((350.2 * 1024 * 1024).toLong(), us))
        assertEquals("1.2 GB", formatBytes((1.2 * 1024 * 1024 * 1024).toLong(), us))
        assertEquals("0 B", formatBytes(-5, us))
    }

    @Test fun deleteTitleStatesCountAndSize() {
        val us = Locale.US
        assertEquals("Delete 3 videos (1.2 GB)?", deleteTitle(3, (1.2 * 1024 * 1024 * 1024).toLong(), us))
        assertEquals("Delete 1 video (2.0 MB)?", deleteTitle(1, 2L * 1024 * 1024, us))
        assertEquals("Delete 2 videos (0 B)?", deleteTitle(2, 0, us))
    }

    @Test fun durationFormat() {
        assertEquals("02:03", formatDurationMs(123_000, Locale.US))
        assertEquals("1:02:03", formatDurationMs(3_723_000, Locale.US))
        assertEquals("00:00", formatDurationMs(-1, Locale.US))
    }

    // ── details ──────────────────────────────────────────────────────

    private fun video(
        id: String = "1",
        title: String = "holiday",
        path: String = "/storage/emulated/0/Movies/trip/holiday.mp4",
        ext: String = "mp4",
        locked: Boolean = false,
        size: Long = 2048,
        duration: Long = 60_000
    ) = VideoItem(id, title, path, ext, duration, size, Date(0), 1920, 1080, isLocked = locked)

    @Test fun libraryDetailsShowFolderAndFileName() {
        val rows = singleDetailRows(video()) { "DATE" }.associate { it.label to it.value }
        assertEquals("holiday.mp4", rows["Name"])
        assertEquals(java.io.File("/storage/emulated/0/Movies/trip").path, rows["Folder"])
        assertEquals("1920 x 1080", rows["Resolution"])
        assertEquals("MP4", rows["Format"])
        assertEquals("DATE", rows["Date added"])
        assertEquals("01:00", rows["Duration"])
    }

    @Test fun vaultDetailsNeverShowTheStoredPath() {
        val stored = "/data/user/0/com.player1.app/files/hidden_vault/3f2c9a-uuid"
        val rows = singleDetailRows(video(id = "vault:abc", path = stored, locked = true)) { "DATE" }
        val all = rows.joinToString("|") { it.label + "=" + it.value }
        assertFalse(all.contains("hidden_vault"))
        assertFalse(all.contains("uuid"))
        assertFalse(all.contains("/data/"))
        val byLabel = rows.associate { it.label to it.value }
        assertEquals("holiday.mp4", byLabel["Name"])
        assertEquals("Vault", byLabel["Folder"])
    }

    @Test fun missingResolutionIsUnknown() {
        val v = video().copy(width = null, height = null)
        assertEquals("Unknown", singleDetailRows(v) { "" }.first { it.label == "Resolution" }.value)
    }

    @Test fun multiDetailsTotals() {
        val rows = multiDetailRows(listOf(video(size = 1024, duration = 30_000), video(id = "2", size = 1024, duration = 90_000)), "trip")
            .associate { it.label to it.value }
        assertEquals("trip", rows["Folder"])
        assertEquals("2", rows["Videos"])
        assertEquals("2.0 KB", rows["Total size"]?.replace(',', '.'))
        assertEquals("02:00", rows["Total duration"])
    }
}

class LockFolderTitleTest {
    @Test fun statesCountAndSize() {
        assertEquals("Move 12 videos (2.0 MB) to the vault?", lockFolderTitle(12, 2L * 1024 * 1024, Locale.US))
        assertEquals("Move 1 video (0 B) to the vault?", lockFolderTitle(1, 0, Locale.US))
    }
}
