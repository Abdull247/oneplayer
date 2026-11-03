package com.player1.app.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferPureLogicTest {

    private fun entry(id: String = "e1", size: Long = 5_000_000_000L) = VaultEntry(
        id = id, storedName = id, originalPath = "/storage/emulated/0/Movies/Trip \"é\" 中文.mp4", relativePath = "Movies/",
        volumeName = "external_primary", displayName = "Trip \"é\" 中文.mp4", mimeType = "video/mp4", sizeBytes = size,
        durationMs = 1234L, width = 1920, height = 1080, dateAdded = 1L, dateModified = 2L, lockedAt = 3L, mediaStoreId = 42L
    )

    // ── Journal codec ───────────────────────────────────────────────

    @Test
    fun journalRoundTripKeepsLongSizesAndAllFields() {
        val journal = TransferJournal(
            opId = "op-1", kind = TransferKind.LOCK, mode = TransferMode.MEDIASTORE, createdAt = 1_700_000_000_000L,
            items = listOf(
                TransferItem("e1", 42L, "/storage/emulated/0/Movies/a b.mp4", 5_000_000_000L, ItemState.COPYING, null, null, null, entry()),
                TransferItem("e2", null, null, 0L, ItemState.FAILED, FailReason.NO_SPACE, "/x/y.mp4", "content://media/external/video/media/9"),
                TransferItem("e3", 7L, "/p", 3_000_000_000L, ItemState.DONE)
            )
        )
        val parsed = TransferJournalJson.parse(TransferJournalJson.serialize(journal))
        assertEquals(journal, parsed)
        assertEquals(5_000_000_000L, parsed!!.items[0].sizeBytes)
        assertEquals(5_000_000_000L, parsed.items[0].entry!!.sizeBytes)
    }

    @Test
    fun journalFormatUsesDocumentedFieldNames() {
        val text = TransferJournalJson.serialize(
            TransferJournal("o", TransferKind.UNLOCK, TransferMode.FILE, 5L, listOf(TransferItem("e", 1L, "/s", 9L)))
        )
        listOf("\"version\":1", "\"opId\"", "\"kind\":\"UNLOCK\"", "\"mode\":\"FILE\"", "\"createdAt\":5", "\"items\"",
            "\"entryId\"", "\"mediaStoreId\":1", "\"srcPath\"", "\"sizeBytes\":9", "\"state\":\"PENDING\"", "\"reason\":null",
            "\"targetPath\":null", "\"targetUri\":null").forEach { assertTrue(it, text.contains(it)) }
        assertFalse("entry is LOCK only", text.contains("\"entry\":"))
    }

    @Test
    fun corruptOrUnknownJournalIsRejected() {
        assertNull(TransferJournalJson.parse("{not json"))
        assertNull(TransferJournalJson.parse("[]"))
        assertNull(TransferJournalJson.parse("{\"opId\":\"x\",\"kind\":\"BOGUS\",\"mode\":\"FILE\",\"items\":[]}"))
        val dropped = TransferJournalJson.parse(
            "{\"opId\":\"x\",\"kind\":\"LOCK\",\"mode\":\"FILE\",\"items\":[{\"entryId\":\"a\",\"state\":\"WAT\"},{\"entryId\":\"b\",\"state\":\"DONE\"}]}"
        )
        assertNotNull(dropped)
        assertEquals(listOf("b"), dropped!!.items.map { it.entryId })
    }

    // ── State machine ───────────────────────────────────────────────

    @Test
    fun stateMachineHappyPathAndRollback() {
        val m = TransferStateMachine
        assertEquals(ItemState.COPYING, m.next(ItemState.PENDING, TransferEvent.BEGIN_COPY))
        assertEquals(ItemState.COPIED, m.next(ItemState.COPYING, TransferEvent.COPY_VERIFIED))
        assertEquals(ItemState.DONE, m.next(ItemState.COPIED, TransferEvent.COMPLETE))
        assertEquals(ItemState.PENDING, m.next(ItemState.COPYING, TransferEvent.ROLLBACK))
        assertEquals(ItemState.FAILED, m.next(ItemState.COPIED, TransferEvent.FAIL))
        assertEquals(ItemState.CANCELLED, m.next(ItemState.PENDING, TransferEvent.CANCEL))
    }

    @Test
    fun copiedItemCannotBeCancelledAndTerminalStatesAreFinal() {
        assertNull(TransferStateMachine.next(ItemState.COPIED, TransferEvent.CANCEL))
        assertNull(TransferStateMachine.next(ItemState.COPYING, TransferEvent.CANCEL))
        for (s in listOf(ItemState.DONE, ItemState.FAILED, ItemState.CANCELLED)) {
            assertTrue(TransferStateMachine.isTerminal(s))
            TransferEvent.entries.forEach { assertNull(TransferStateMachine.next(s, it)) }
        }
        assertFalse(TransferStateMachine.isTerminal(ItemState.PENDING))
        assertFalse(TransferStateMachine.isTerminal(ItemState.COPIED))
    }

    // ── Names, space, mode ──────────────────────────────────────────

    @Test
    fun conflictNamesAddCounterBeforeExtension() {
        assertEquals("a.mp4", ConflictNames.unique("a.mp4") { false })
        assertEquals("a (1).mp4", ConflictNames.unique("a.mp4") { it == "a.mp4" })
        assertEquals("a (2).mp4", ConflictNames.unique("a.mp4") { it == "a.mp4" || it == "a (1).mp4" })
        assertEquals("noext (1)", ConflictNames.unique("noext") { it == "noext" })
        assertEquals("my.movie (1).mkv", ConflictNames.unique("my.movie.mkv") { it == "my.movie.mkv" })
        assertEquals(".hidden (1)", ConflictNames.unique(".hidden") { it == ".hidden" })
    }

    @Test
    fun spacePolicyKeepsMargin() {
        val mb = 1024L * 1024
        assertTrue(SpacePolicy.fits(100 * mb, 356 * mb))
        assertFalse(SpacePolicy.fits(100 * mb, 355 * mb))
        assertTrue(SpacePolicy.fits(5_000_000_000L, 6_000_000_000L))
        assertFalse(SpacePolicy.fits(5_000_000_000L, 5_000_000_000L))
        assertTrue(SpacePolicy.fits(10, 10, margin = 0))
        assertFalse(SpacePolicy.fits(-1, 10, margin = 0))
    }

    @Test
    fun transferModeChoice() {
        assertEquals(TransferMode.FILE, TransferMode.choose(24, false, false))
        assertEquals(TransferMode.FILE, TransferMode.choose(28, false, false))
        assertEquals(TransferMode.FILE, TransferMode.choose(29, false, true))
        assertEquals(TransferMode.MEDIASTORE, TransferMode.choose(29, false, false))
        assertEquals(TransferMode.MEDIASTORE, TransferMode.choose(30, false, true))
        assertEquals(TransferMode.FILE, TransferMode.choose(30, true, false))
        assertEquals(TransferMode.MEDIASTORE, TransferMode.choose(36, false, false))
        assertEquals(TransferMode.FILE, TransferMode.choose(36, true, false))
    }

    // ── Recovery planner ────────────────────────────────────────────

    private fun input(
        kind: TransferKind, state: ItemState, part: Boolean = false, final: Boolean = false, finalSize: Long = 10,
        src: Boolean = true, srcSize: Long = 10, inIndex: Boolean = false, expected: Long = 10
    ) = RecoveryInput(kind, state, expected, part, final, finalSize, src, srcSize, inIndex)

    @Test
    fun lockCopyingTable() {
        val L = TransferKind.LOCK
        val S = ItemState.COPYING
        // committed copy in the index, size ok -> COPIED
        assertEquals(ItemState.COPIED, RecoveryPlanner.plan(input(L, S, final = true, inIndex = true)).next)
        // committed but not indexed, source still there -> drop final and part, retry
        RecoveryPlanner.plan(input(L, S, part = true, final = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertTrue(RecoveryAction.DELETE_FINAL in it.actions && RecoveryAction.DELETE_PART in it.actions)
        }
        // committed, source gone, size ok -> adopt the entry from the journal, done
        RecoveryPlanner.plan(input(L, S, final = true, src = false)).let {
            assertEquals(ItemState.DONE, it.next)
            assertTrue(RecoveryAction.PUT_ENTRY in it.actions)
        }
        // only a part, source there -> delete part, pending
        RecoveryPlanner.plan(input(L, S, part = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertEquals(listOf(RecoveryAction.DELETE_PART), it.actions)
        }
        // only a part, source gone -> failed
        RecoveryPlanner.plan(input(L, S, part = true, src = false)).let {
            assertEquals(ItemState.FAILED, it.next)
            assertEquals(FailReason.SOURCE_GONE, it.reason)
        }
        // committed with the wrong size, source there -> never kept
        RecoveryPlanner.plan(input(L, S, final = true, finalSize = 3, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertTrue(RecoveryAction.DELETE_FINAL in it.actions && RecoveryAction.REMOVE_ENTRY in it.actions)
        }
    }

    @Test
    fun lockCopiedTable() {
        val L = TransferKind.LOCK
        val S = ItemState.COPIED
        RecoveryPlanner.plan(input(L, S, final = true, inIndex = true)).let {
            assertEquals(ItemState.DONE, it.next)
            assertEquals(listOf(RecoveryAction.DELETE_SOURCE), it.actions)
        }
        RecoveryPlanner.plan(input(L, S, final = true, inIndex = true, src = false)).let {
            assertEquals(ItemState.DONE, it.next)
            assertTrue(it.actions.isEmpty())
        }
        // Safety: the original is never deleted when the vault copy is missing or wrong
        RecoveryPlanner.plan(input(L, S, final = false, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertFalse(RecoveryAction.DELETE_SOURCE in it.actions)
        }
        RecoveryPlanner.plan(input(L, S, final = true, finalSize = 1, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertFalse(RecoveryAction.DELETE_SOURCE in it.actions)
        }
    }

    @Test
    fun unlockTable() {
        val U = TransferKind.UNLOCK
        // target complete, temp gone, same size as the vault file -> COPIED
        assertEquals(ItemState.COPIED, RecoveryPlanner.plan(input(U, ItemState.COPYING, final = true, inIndex = true)).next)
        // temp still there -> clear and retry
        RecoveryPlanner.plan(input(U, ItemState.COPYING, part = true, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertTrue(RecoveryAction.DELETE_PART in it.actions)
        }
        // target present with a different size than the vault file -> cleared
        RecoveryPlanner.plan(input(U, ItemState.COPYING, final = true, finalSize = 4, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertTrue(RecoveryAction.DELETE_FINAL in it.actions)
        }
        // COPIED with the vault file present -> remove vault copy, entry, caches
        RecoveryPlanner.plan(input(U, ItemState.COPIED, final = true, inIndex = true)).let {
            assertEquals(ItemState.DONE, it.next)
            assertEquals(listOf(RecoveryAction.DELETE_VAULT_COPY), it.actions)
        }
        // COPIED but the target is missing: the vault copy is kept
        RecoveryPlanner.plan(input(U, ItemState.COPIED, final = false, inIndex = true)).let {
            assertEquals(ItemState.PENDING, it.next)
            assertFalse(RecoveryAction.DELETE_VAULT_COPY in it.actions)
        }
    }

    @Test
    fun everyInputPlansToAResolvableStateAndNeverDeletesTheLastCopy() {
        val bools = listOf(false, true)
        val sizes = listOf(3L, 10L)
        for (kind in TransferKind.entries) for (state in listOf(ItemState.COPYING, ItemState.COPIED))
            for (part in bools) for (final in bools) for (fs in sizes) for (src in bools) for (inIndex in bools) {
                val plan = RecoveryPlanner.plan(input(kind, state, part, final, fs, src, 10, inIndex))
                assertTrue("$kind $state -> ${plan.next}", plan.next in setOf(ItemState.PENDING, ItemState.COPIED, ItemState.DONE, ItemState.FAILED))
                if (state == ItemState.COPIED) assertFalse(plan.next == ItemState.COPIED)
                if (plan.next == ItemState.FAILED) assertNotNull(plan.reason)
                val completeDest = final && fs == 10L
                if (RecoveryAction.DELETE_SOURCE in plan.actions) assertTrue(completeDest && inIndex)
                if (RecoveryAction.DELETE_VAULT_COPY in plan.actions && kind == TransferKind.UNLOCK && src) assertTrue(completeDest)
            }
        for (state in listOf(ItemState.PENDING, ItemState.DONE, ItemState.FAILED, ItemState.CANCELLED)) {
            val plan = RecoveryPlanner.plan(input(TransferKind.LOCK, state, part = true, final = true))
            assertEquals(state, plan.next)
            assertTrue(plan.actions.isEmpty())
        }
    }

    // ── Rename fast path ────────────────────────────────────────────

    private fun rn(
        kind: TransferKind, state: ItemState = ItemState.COPYING, final: Boolean, src: Boolean, inIndex: Boolean = false
    ) = RecoveryInput(kind, state, 10, false, final, 10, src, 10, inIndex, rename = true)

    @Test
    fun renameEventCompletesACopyingItemInOneStep() {
        assertEquals(ItemState.DONE, TransferStateMachine.next(ItemState.COPYING, TransferEvent.RENAMED))
        assertNull(TransferStateMachine.next(ItemState.PENDING, TransferEvent.RENAMED))
        assertNull(TransferStateMachine.next(ItemState.COPIED, TransferEvent.RENAMED))
    }

    @Test
    fun renameLockWithTargetPresentNeverRemovesTheEntry() {
        for (state in listOf(ItemState.COPYING, ItemState.COPIED)) for (src in listOf(true, false)) for (inIndex in listOf(true, false)) {
            val plan = RecoveryPlanner.plan(rn(TransferKind.LOCK, state, final = true, src = src, inIndex = inIndex))
            assertEquals(ItemState.DONE, plan.next)
            assertEquals(listOf(RecoveryAction.PUT_ENTRY), plan.actions)
        }
    }

    @Test
    fun renameRecoveryTable() {
        for (kind in TransferKind.entries) for (state in listOf(ItemState.COPYING, ItemState.COPIED)) {
            // before the rename: file still at the source -> retry, nothing deleted
            RecoveryPlanner.plan(rn(kind, state, final = false, src = true)).let {
                assertEquals(ItemState.PENDING, it.next)
                assertFalse(RecoveryAction.DELETE_FINAL in it.actions || RecoveryAction.DELETE_SOURCE in it.actions || RecoveryAction.DELETE_VAULT_COPY in it.actions)
            }
            // after the rename: file only at the target -> done
            RecoveryPlanner.plan(rn(kind, state, final = true, src = false)).let { assertEquals(ItemState.DONE, it.next) }
            // both present: UNLOCK keeps everything and retries; LOCK never strands the target without an entry
            RecoveryPlanner.plan(rn(kind, state, final = true, src = true)).let {
                if (kind == TransferKind.LOCK) {
                    assertEquals(ItemState.DONE, it.next)
                    assertEquals(listOf(RecoveryAction.PUT_ENTRY), it.actions)
                } else {
                    assertEquals(ItemState.PENDING, it.next)
                    assertFalse(RecoveryAction.DELETE_FINAL in it.actions || RecoveryAction.DELETE_SOURCE in it.actions || RecoveryAction.DELETE_VAULT_COPY in it.actions)
                }
            }
            RecoveryPlanner.plan(rn(kind, state, final = false, src = false)).let {
                assertEquals(ItemState.FAILED, it.next)
                assertEquals(FailReason.SOURCE_GONE, it.reason)
            }
        }
        assertEquals(listOf(RecoveryAction.PUT_ENTRY), RecoveryPlanner.plan(rn(TransferKind.LOCK, final = true, src = false)).actions)
        assertEquals(listOf(RecoveryAction.DELETE_VAULT_COPY), RecoveryPlanner.plan(rn(TransferKind.UNLOCK, final = true, src = false)).actions)
        assertEquals(listOf(RecoveryAction.REMOVE_ENTRY), RecoveryPlanner.plan(rn(TransferKind.LOCK, final = false, src = true, inIndex = true)).actions)
    }

    @Test
    fun locationAndRenameFlagSurviveJsonRoundTrip() {
        val shared = entry("s1").copy(location = VaultLocation.SHARED)
        val journal = TransferJournal(
            "op", TransferKind.LOCK, TransferMode.FILE, 1L,
            listOf(TransferItem("s1", 5L, "/x/a.mp4", 10, ItemState.COPYING, entry = shared, viaRename = true))
        )
        val back = TransferJournalJson.parse(TransferJournalJson.serialize(journal))!!
        assertEquals(journal, back)
        assertEquals(VaultLocation.PRIVATE, entry("p1").let { VaultJson.parse(VaultJson.serialize(VaultIndex(false, listOf(it))))!!.entries.single().location })
    }
}
