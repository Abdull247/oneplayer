package com.player1.app.vault

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files

class VaultTransferEngineTest {

    /** Thrown by a hook to stop the engine dead: it is an Error, so no engine cleanup code catches it. */
    private class SimulatedCrash : Error()

    private class FakePlatform(private val root: File) : TransferPlatform {
        var mode = TransferMode.FILE
        var refuseDelete = false
        var deletable = true
        var sameVolume = true
        val scanned = mutableListOf<String>()
        private val msDir = File(root, "ms").also { it.mkdirs() }
        private val openOuts = mutableMapOf<String, FileOutputStream>()
        private var counter = 0

        override fun currentMode() = mode
        override fun lookupLocation(mediaStoreId: Long?): Pair<String?, String?> = "Movies/Trips/" to "external_primary"

        override fun openSource(item: TransferItem, mode: TransferMode): TransferSource? {
            val f = File(item.srcPath!!)
            if (!f.isFile) return null
            val stream = FileInputStream(f)
            return object : TransferSource {
                override val input = stream
                override val size = f.length()
                override fun close() = stream.close()
            }
        }

        override fun sourceExists(item: TransferItem, mode: TransferMode) = File(item.srcPath!!).exists()
        override fun sourceDeletable(item: TransferItem, mode: TransferMode) = deletable
        override fun deleteSource(item: TransferItem, mode: TransferMode) = !refuseDelete && File(item.srcPath!!).delete()
        var onLockedThrows = false
        override fun onLocked(entry: VaultEntry) { if (onLockedThrows) throw IllegalStateException("simulated") }
        override fun onUnlocked(entry: VaultEntry) {}
        override fun sameVolumeAsSharedVault(srcPath: String?) = sameVolume
        override fun defaultUnlockDir() = File(root, "Movies/Player1")
        override fun mediaStoreRoot() = root

        override fun createPendingTarget(entry: VaultEntry): PendingTarget {
            val n = (counter++).toString()
            val pending = File(msDir, "$n.pending")
            val out = FileOutputStream(pending)
            openOuts["ms://$n"] = out
            return object : PendingTarget {
                override val uri = "ms://$n"
                override val output = out
                override fun commit() = pending.renameTo(File(msDir, "$n.final"))
                override fun abort() { out.close(); pending.delete() }
                override fun close() = out.close()
            }
        }

        override fun queryTarget(uri: String): TargetInfo {
            val n = uri.removePrefix("ms://")
            val pending = File(msDir, "$n.pending")
            val final = File(msDir, "$n.final")
            return when {
                final.exists() -> TargetInfo(true, false, final.length())
                pending.exists() -> TargetInfo(true, true, pending.length())
                else -> TargetInfo(false, false, 0L)
            }
        }

        override fun deleteTarget(uri: String) {
            val n = uri.removePrefix("ms://")
            openOuts.remove(uri)?.close() // a dead process holds no descriptors
            File(msDir, "$n.pending").delete()
            File(msDir, "$n.final").delete()
        }

        override suspend fun scanFiles(paths: List<String>) { scanned += paths }

        fun msFinals(): List<File> = msDir.listFiles { f -> f.name.endsWith(".final") }.orEmpty().toList()
        fun msPending(): List<File> = msDir.listFiles { f -> f.name.endsWith(".pending") }.orEmpty().toList()
    }

    private class Env {
        val root: File = Files.createTempDirectory("xfer").toFile()
        val lib = File(root, "lib/Movies/Trips").also { it.mkdirs() }
        val vaultDir = File(root, "hidden_vault")
        val sharedDir = File(root, "shared/.Player1Vault")
        val platform = FakePlatform(root)
        val contents = mutableMapOf<String, ByteArray>()
        private var nextId = 100L
        val mediaIds = mutableMapOf<String, Long>()

        fun video(name: String, size: Int, seed: Int): File {
            val bytes = ByteArray(size) { (it * 31 + seed).toByte() }
            return File(lib, name).also { it.writeBytes(bytes); contents[name] = bytes; mediaIds[it.absolutePath] = nextId++ }
        }

        fun cand(f: File) = LockCandidate(
            mediaStoreId = mediaIds[f.absolutePath], srcPath = f.absolutePath, displayName = f.name, mimeType = "video/mp4",
            sizeBytes = f.length(), durationMs = 1000, width = 640, height = 360, dateAdded = 1, dateModified = 1_600_000_000_000L
        )

        fun store() = VaultStore(vaultDir).also { runBlocking { it.load() } }
        fun sharedStore(trusted: () -> Boolean = { true }) = VaultStore(vaultDir, sharedDir, trusted).also { runBlocking { it.load() } }
        fun sharedFiles(): List<File> = sharedDir.listFiles().orEmpty().filter { it.isFile && !VaultStore.isReservedName(it.name) }

        fun engine(
            store: VaultStore,
            transfers: VaultTransfers = VaultTransfers(),
            free: (File) -> Long = { Long.MAX_VALUE / 2 },
            margin: Long = 0L,
            slice: Long = 1024L,
            hook: (String) -> Unit = {}
        ) = VaultTransferEngine(store, platform, transfers, free, marginBytes = margin, sliceBytes = slice, log = {}, hook = hook)

        fun vaultFiles(): List<File> = vaultDir.listFiles().orEmpty().filter { it.isFile && !VaultStore.isReservedName(it.name) }
        fun strayTemp(): List<File> =
            (vaultDir.walkTopDown().toList() + root.walkTopDown().toList())
                .filter { it.isFile && (it.name.endsWith(".part") || it.name.endsWith(VaultTransferEngine.TEMP_SUFFIX)) }
        fun journal() = JournalFile(vaultDir).load()
        fun cleanup() { root.deleteRecursively() }
    }

    private val envs = mutableListOf<Env>()

    private fun env() = Env().also { envs += it }

    @After
    fun tearDown() {
        envs.forEach { it.cleanup() }
    }

    private fun <T> run(block: suspend () -> T): T = runBlocking { block() }

    // ── Basic lock / unlock ─────────────────────────────────────────

    @Test
    fun lockMovesFilesIntoVaultOneByOneAndRecordsLocation() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mkv", 100, 2), e.video("c.mp4", 0 + 2048, 3))
        val store = e.store()
        val transfers = VaultTransfers()
        val engine = e.engine(store, transfers)
        val result = run { engine.lock(files.map(e::cand)) }!!

        assertEquals(3, result.ok)
        assertEquals(0, result.failed)
        assertTrue(files.none { it.exists() })
        assertEquals(3, store.entries().size)
        assertEquals(3, e.vaultFiles().size)
        assertTrue(e.strayTemp().isEmpty())
        assertNull("journal is removed when everything finished", e.journal())
        assertEquals(result, transfers.state.value)
        store.entries().forEach {
            assertEquals("Movies/Trips/", it.relativePath)
            assertEquals("external_primary", it.volumeName)
            assertEquals(it.id, it.storedName)
            assertTrue(e.contents.values.any { b -> b.contentEquals(File(e.vaultDir, it.storedName).readBytes()) })
            assertEquals(File(e.vaultDir, it.storedName).length(), it.sizeBytes)
        }
        // survives a restart
        assertEquals(3, e.store().entries().size)
    }

    @Test
    fun unlockRestoresToExactOriginalPathAndEmptiesVault() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 1500, 2))
        val store = e.store()
        val engine = e.engine(store)
        run { engine.lock(files.map(e::cand)) }
        val ids = store.entries().map { it.id }

        val result = run { engine.unlock(ids) }!!
        assertEquals(2, result.ok)
        files.forEach { assertTrue(it.exists()); assertTrue(e.contents[it.name]!!.contentEquals(it.readBytes())) }
        assertTrue(e.vaultFiles().isEmpty())
        assertTrue(store.entries().isEmpty())
        assertTrue(e.strayTemp().isEmpty())
        assertEquals(files.map { it.absolutePath }.sorted(), e.platform.scanned.sorted())
        assertNull(e.journal())
    }

    @Test
    fun unlockRecreatesMissingFolderAndFallsBackToDefaultWhenNoOriginalPath() {
        val e = env()
        val f = e.video("a.mp4", 2000, 1)
        val store = e.store()
        val engine = e.engine(store)
        run { engine.lock(listOf(e.cand(f))) }
        f.parentFile!!.deleteRecursively()
        run { engine.unlock(store.entries().map { it.id }) }
        assertTrue(f.exists())

        // An entry with no known origin goes to Movies/Player1
        val orphan = VaultEntry("o1", "o1", null, null, null, "Orphan.mp4", "video/mp4", 10, 0, 0, 0, 0, 0, 0, null)
        File(e.vaultDir, "o1").writeBytes(ByteArray(10) { 7 })
        run { store.put(orphan) }
        run { engine.unlock(listOf("o1")) }
        assertTrue(File(e.platform.defaultUnlockDir(), "Orphan.mp4").exists())
    }

    @Test
    fun nameClashGetsCounterAndNeverOverwrites() {
        val e = env()
        val f = e.video("a.mp4", 2000, 1)
        val original = f.readBytes()
        val store = e.store()
        val engine = e.engine(store)
        run { engine.lock(listOf(e.cand(f))) }
        f.writeBytes(ByteArray(50) { 9 }) // a different file took the name meanwhile

        run { engine.unlock(store.entries().map { it.id }) }
        assertEquals(50, f.length().toInt())
        val renamed = File(f.parentFile, "a (1).mp4")
        assertTrue(renamed.exists())
        assertTrue(original.contentEquals(renamed.readBytes()))
        assertTrue(renamed.absolutePath in e.platform.scanned)
    }

    @Test
    fun refusedSourceDeleteRollsBackVaultCopyAndKeepsOriginal() {
        val e = env()
        val f = e.video("a.mp4", 2000, 1)
        val store = e.store()
        e.platform.refuseDelete = true
        val result = run { e.engine(store).lock(listOf(e.cand(f))) }!!
        assertEquals(1, result.failed)
        assertEquals(mapOf(FailReason.PERMISSION to 1), result.reasons)
        assertTrue(f.exists())
        assertTrue(e.vaultFiles().isEmpty())
        assertTrue(store.entries().isEmpty())
        assertEquals(listOf(e.mediaIds[f.absolutePath]!!.toString()), result.failedIds)
    }

    @Test
    fun noSpaceSkipsThatFileAndContinues() {
        val e = env()
        val a = e.video("a.mp4", 50, 1)
        val big = e.video("big.mp4", 500, 2)
        val c = e.video("c.mp4", 60, 3)
        val store = e.store()
        val result = run { e.engine(store, free = { 100L }).lock(listOf(a, big, c).map(e::cand)) }!!
        assertEquals(2, result.ok)
        assertEquals(1, result.failed)
        assertEquals(mapOf(FailReason.NO_SPACE to 1), result.reasons)
        assertEquals(listOf(e.mediaIds[big.absolutePath]!!.toString()), result.failedIds)
        assertTrue(big.exists())
        assertFalse(a.exists() || c.exists())
        assertEquals(2, store.entries().size)
        assertTrue(e.strayTemp().isEmpty())
    }

    @Test
    fun unlockNoSpaceKeepsVaultCopy() {
        val e = env()
        val f = e.video("a.mp4", 400, 1)
        val store = e.store()
        run { e.engine(store).lock(listOf(e.cand(f))) }
        val result = run { e.engine(store, free = { 100L }).unlock(store.entries().map { it.id }) }!!
        assertEquals(mapOf(FailReason.NO_SPACE to 1), result.reasons)
        assertEquals(1, store.entries().size)
        assertEquals(1, e.vaultFiles().size)
        assertFalse(f.exists())
    }

    @Test
    fun journalIsWrittenAsCopyingBeforeTheFirstByte() {
        val e = env()
        val f = e.video("a.mp4", 2000, 1)
        val store = e.store()
        var seen: TransferItem? = null
        var partExisted = true
        val engine = e.engine(store, hook = {
            if (it == "lock:copying") {
                val s = e.journal()!!.items.single(); seen = s
                partExisted = File(e.vaultDir, s.entryId + ".part").exists()
            }
        })
        run { engine.lock(listOf(e.cand(f))) }
        assertEquals(ItemState.COPYING, seen?.state)
        assertEquals(2000L, seen?.sizeBytes)
        assertNotNull(seen?.entry)
        assertFalse(partExisted)
    }

    @Test
    fun secondOperationIsRefusedWhileOneRuns() {
        val e = env()
        val f = e.video("a.mp4", 2000, 1)
        val store = e.store()
        var nested: VaultTransferState.Finished? = VaultTransferState.Finished(0, 0, emptyMap(), emptyList())
        lateinit var engine: VaultTransferEngine
        engine = e.engine(store, hook = { if (it == "lock:copying") nested = run { engine.lock(emptyList()) } })
        run { engine.lock(listOf(e.cand(f))) }
        assertNull(nested)
    }

    // ── Cancel ──────────────────────────────────────────────────────

    @Test
    fun cancelMidCopyLeavesNoPartAndKeepsCompletedFiles() {
        val e = env()
        val small = e.video("a.mp4", 500, 1)
        val big = e.video("b.mp4", 10_000, 2)
        val third = e.video("c.mp4", 500, 3)
        val store = e.store()
        var slices = 0
        lateinit var engine: VaultTransferEngine
        engine = e.engine(store, hook = { if (it == "copy:slice" && ++slices == 2) engine.cancel() })
        val result = run { engine.lock(listOf(small, big, third).map(e::cand)) }!!

        assertEquals(1, result.ok)
        assertEquals(0, result.failed)
        assertFalse(small.exists())
        assertTrue("interrupted file keeps its original", big.exists() && big.length() == 10_000L)
        assertTrue(third.exists())
        assertTrue(e.strayTemp().isEmpty())
        assertEquals(1, store.entries().size)
        assertEquals(1, e.vaultFiles().size)
        assertNull(e.journal())
    }

    @Test
    fun cancelMidUnlockLeavesNoTempAndKeepsVaultCopy() {
        val e = env()
        val files = listOf(e.video("a.mp4", 500, 1), e.video("b.mp4", 10_000, 2), e.video("c.mp4", 500, 3))
        val store = e.store()
        run { e.engine(store).lock(files.map(e::cand)) }
        val byName = store.entries().associateBy { it.displayName }
        var slices = 0
        lateinit var engine: VaultTransferEngine
        engine = e.engine(store, hook = { if (it == "copy:slice" && ++slices == 2) engine.cancel() })
        val result = run { engine.unlock(listOf("a.mp4", "b.mp4", "c.mp4").map { byName[it]!!.id }) }!!

        assertEquals(1, result.ok)
        assertTrue(files[0].exists())
        assertFalse(files[1].exists() || files[2].exists())
        assertEquals(2, store.entries().size)
        assertEquals(2, e.vaultFiles().size)
        assertTrue(e.strayTemp().isEmpty())
    }

    // ── Crash at every state, then recover ──────────────────────────

    private val lockStages = listOf(
        "lock:copying", "copy:slice", "lock:afterCopy", "lock:afterRename", "lock:afterPut", "lock:afterCopied", "lock:afterSourceDelete"
    )
    private val unlockStages = listOf(
        "unlock:copying", "copy:slice", "unlock:afterCopy", "unlock:afterRename", "unlock:afterCopied", "unlock:afterVaultFile"
    )

    private fun crashingHook(stage: String, occurrence: Int): (String) -> Unit {
        var count = 0
        return { if (it == stage && ++count == occurrence) throw SimulatedCrash() }
    }

    private fun assertRecovered(e: Env) {
        val journal = e.journal()
        if (journal != null) {
            journal.items.forEach {
                assertTrue("${it.state} must be terminal or PENDING after recover", it.state == ItemState.PENDING || TransferStateMachine.isTerminal(it.state))
            }
        }
        assertTrue("no partial file after recover", e.strayTemp().isEmpty())
        assertTrue("no pending MediaStore row after recover", e.platform.msPending().isEmpty())
    }

    private fun lockCrashScenario(mode: TransferMode, stage: String, occurrence: Int) {
        val e = env()
        e.platform.mode = mode
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        val originals = files.map { e.contents[it.name]!! }
        val store1 = e.store()
        try {
            run { e.engine(store1, hook = crashingHook(stage, occurrence)).lock(files.map(e::cand)) }
            throw AssertionError("crash was not triggered at $stage#$occurrence")
        } catch (_: SimulatedCrash) {
        }
        assertNotNull("journal survives the crash", e.journal())

        // restart: fresh store from disk, fresh engine
        val store2 = e.store()
        val engine2 = e.engine(store2)
        run { engine2.recover() }
        assertRecovered(e)
        run { engine2.resume() }

        val label = "$mode $stage#$occurrence"
        assertTrue("$label: originals gone", files.none { it.exists() })
        assertEquals("$label: one entry each", 2, store2.entries().size)
        assertEquals("$label: one vault file each", 2, e.vaultFiles().size)
        val stored = store2.entries().map { File(e.vaultDir, it.storedName).readBytes().toList() }.toSet()
        assertEquals("$label: contents intact", originals.map { it.toList() }.toSet(), stored)
        assertTrue("$label: no partial", e.strayTemp().isEmpty())
        assertNull("$label: journal cleared", e.journal())
        assertEquals("$label: persisted index matches", 2, e.store().entries().size)
    }

    private fun unlockCrashScenario(mode: TransferMode, stage: String, occurrence: Int) {
        val e = env()
        e.platform.mode = mode
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        val originals = files.map { e.contents[it.name]!!.toList() }.toSet()
        val store1 = e.store()
        run { e.engine(store1).lock(files.map(e::cand)) }
        val ids = store1.entries().map { it.id }
        try {
            run { e.engine(store1, hook = crashingHook(stage, occurrence)).unlock(ids) }
            throw AssertionError("crash was not triggered at $stage#$occurrence")
        } catch (_: SimulatedCrash) {
        }
        assertNotNull(e.journal())

        val store2 = e.store()
        val engine2 = e.engine(store2)
        run { engine2.recover() }
        assertRecovered(e)
        run { engine2.resume() }

        val label = "$mode $stage#$occurrence"
        assertTrue("$label: vault empty", e.vaultFiles().isEmpty())
        assertTrue("$label: index empty", store2.entries().isEmpty())
        if (mode == TransferMode.FILE) {
            assertTrue("$label: exact paths", files.all { it.exists() })
            assertEquals("$label: contents", originals, files.map { it.readBytes().toList() }.toSet())
            assertEquals("$label: no duplicate names", 2, e.lib.listFiles()!!.size)
        } else {
            assertEquals("$label: one row each", 2, e.platform.msFinals().size)
            assertEquals("$label: contents", originals, e.platform.msFinals().map { it.readBytes().toList() }.toSet())
        }
        assertTrue("$label: no partial", e.strayTemp().isEmpty())
        assertNull("$label: journal cleared", e.journal())
    }

    @Test
    fun lockCrashAtEveryStageRecoversWithoutLossOrDuplicates() {
        for (mode in TransferMode.entries) for (stage in lockStages) for (occurrence in 1..2) lockCrashScenario(mode, stage, occurrence)
    }

    @Test
    fun unlockCrashAtEveryStageRecoversWithoutLossOrDuplicates() {
        for (mode in TransferMode.entries) for (stage in unlockStages) for (occurrence in 1..2) unlockCrashScenario(mode, stage, occurrence)
    }

    @Test
    fun recoverPublishesRecoverableAndBlocksNewOperationsUntilResumed() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        try {
            run { e.engine(e.store(), hook = crashingHook("lock:copying", 1)).lock(files.map(e::cand)) }
        } catch (_: SimulatedCrash) {
        }
        val store = e.store()
        val transfers = VaultTransfers()
        val engine = e.engine(store, transfers)
        run { engine.recover() }
        assertEquals(VaultTransferState.Recoverable(TransferKind.LOCK, 2), transfers.state.value)
        assertNull("unfinished journal must be resolved first", run { engine.lock(listOf(e.cand(files[0]))) })
        val result = run { engine.resume() }!!
        assertEquals(2, result.ok)
    }

    @Test
    fun prepareThenResumeRunsTheJournal() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2000, 2))
        val store = e.store()
        val engine = e.engine(store)
        assertTrue(run { engine.prepareLock(files.map(e::cand)) })
        assertEquals(2, e.journal()!!.items.size)
        assertTrue(files.all { it.exists() })
        assertFalse("a second prepare is refused while a journal is unfinished", run { engine.prepareLock(listOf(e.cand(files[0]))) })
        val result = run { engine.resume() }!!
        assertEquals(2, result.ok)
        assertTrue(files.none { it.exists() })
        assertNull(e.journal())
    }

    @Test
    fun interruptKeepsRemainingItemsPendingAndPublishesRecoverable() {
        val e = env()
        val small = e.video("a.mp4", 500, 1)
        val big = e.video("b.mp4", 10_000, 2)
        val third = e.video("c.mp4", 500, 3)
        val store = e.store()
        val transfers = VaultTransfers()
        var slices = 0
        lateinit var engine: VaultTransferEngine
        engine = e.engine(store, transfers, hook = { if (it == "copy:slice" && ++slices == 2) engine.interrupt() })
        run { engine.lock(listOf(small, big, third).map(e::cand)) }

        assertEquals(VaultTransferState.Recoverable(TransferKind.LOCK, 2), transfers.state.value)
        assertEquals(listOf(ItemState.DONE, ItemState.PENDING, ItemState.PENDING), e.journal()!!.items.map { it.state })
        assertTrue(big.exists() && third.exists())
        assertTrue(e.strayTemp().isEmpty())
        // a later resume finishes the rest
        val result = run { engine.resume() }!!
        assertEquals(3, result.ok)
        assertNull(e.journal())
    }

    @Test
    fun startupSettleIsSkippedWhileATransferIsLive() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2), e.video("c.mp4", 2000, 3))
        val store = e.store()
        var settleCalls = 0
        val results = mutableListOf<Boolean>()
        lateinit var engine: VaultTransferEngine
        engine = e.engine(store, hook = {
            // The ViewModel's startup path firing in the middle of a copy and between rename and index write
            if (it == "copy:slice" || it == "lock:afterRename") {
                results += run { engine.recoverAndSettle { settleCalls++; store.settle { null } } }
            }
        })
        val result = run { engine.lock(files.map(e::cand)) }!!

        assertTrue(results.isNotEmpty())
        assertTrue("settle must be skipped while a transfer runs", results.none { it })
        assertEquals(0, settleCalls)
        assertEquals(3, result.ok)
        assertEquals(3, store.entries().size)
        assertEquals("exactly one index entry per stored file", 3, store.entries().map { it.storedName }.toSet().size)
        assertEquals(3, e.vaultFiles().size)
        // idle again: the same entry point now runs
        assertTrue(run { engine.recoverAndSettle { settleCalls++ } })
        assertEquals(1, settleCalls)
    }

    @Test
    fun resumeDecidesTheModeAgainWhenNothingIsHalfDone() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        try {
            run { e.engine(e.store(), hook = crashingHook("lock:copying", 1)).lock(files.map(e::cand)) }
        } catch (_: SimulatedCrash) {
        }
        assertEquals(TransferMode.FILE, e.journal()!!.mode)
        e.platform.mode = TransferMode.MEDIASTORE // all-files access was revoked meanwhile
        var modeDuringResume: TransferMode? = null
        val engine = e.engine(e.store(), hook = { if (it == "lock:copying") modeDuringResume = e.journal()!!.mode })
        run { engine.recover() }
        val result = run { engine.resume() }!!
        assertEquals(2, result.ok)
        assertEquals(TransferMode.MEDIASTORE, modeDuringResume)
    }

    @Test
    fun lockFailsBeforeCopyingWhenTheOriginalCannotBeRemoved() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        e.platform.deletable = false
        e.platform.mode = TransferMode.MEDIASTORE
        var copies = 0
        val engine = e.engine(e.store(), hook = { if (it == "lock:copying") copies++ })
        val result = run { engine.lock(files.map(e::cand)) }!!
        assertEquals(0, copies)
        assertEquals(mapOf(FailReason.PERMISSION to 2), result.reasons)
        assertTrue(files.all { it.exists() })
        assertTrue(e.vaultFiles().isEmpty())
        assertTrue(e.strayTemp().isEmpty())
    }

    @Test
    fun publishRecoverableReportsPendingItems() {
        val e = env()
        val f = e.video("a.mp4", 3000, 1)
        val transfers = VaultTransfers()
        val engine = e.engine(e.store(), transfers)
        assertFalse(engine.publishRecoverableIfUnfinished())
        assertTrue(run { engine.prepareLock(listOf(e.cand(f))) })
        assertTrue(engine.publishRecoverableIfUnfinished())
        val s = transfers.state.value as VaultTransferState.Recoverable
        assertEquals(TransferKind.LOCK, s.kind)
        assertEquals(1, s.remaining)
    }

    @Test
    fun discardingAnUnfinishedJournalLeavesOriginalsUntouched() {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1))
        try {
            run { e.engine(e.store(), hook = crashingHook("copy:slice", 1)).lock(files.map(e::cand)) }
        } catch (_: SimulatedCrash) {
        }
        val engine = e.engine(e.store())
        run { engine.recover() }
        run { engine.discardUnfinished() }
        assertNull(e.journal())
        assertTrue(files[0].exists())
        assertTrue(e.vaultFiles().isEmpty())
        assertTrue(e.strayTemp().isEmpty())
    }

    // ── Rename fast path ────────────────────────────────────────────

    private fun renameLockCrashScenario(stage: String) {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        val originals = files.map { e.contents[it.name]!!.toList() }.toSet()
        try {
            run { e.engine(e.sharedStore(), hook = crashingHook(stage, 1)).lock(files.map(e::cand)) }
            throw AssertionError("crash was not triggered at $stage")
        } catch (_: SimulatedCrash) {
        }
        assertNotNull(e.journal())
        val store2 = e.sharedStore()
        val engine2 = e.engine(store2)
        run { engine2.recover() }
        assertRecovered(e)
        run { engine2.resume() }

        assertTrue("$stage: originals gone", files.none { it.exists() })
        assertEquals("$stage: one entry each", 2, store2.entries().size)
        assertTrue(store2.entries().all { it.location == VaultLocation.SHARED })
        assertEquals("$stage: one shared file each", 2, e.sharedFiles().size)
        assertTrue("$stage: nothing in the private vault", e.vaultFiles().isEmpty())
        assertEquals(originals, store2.entries().map { store2.fileFor(it).readBytes().toList() }.toSet())
        assertNull("$stage: journal cleared", e.journal())
        assertEquals(2, e.sharedStore().entries().size)
    }

    private fun renameUnlockCrashScenario(stage: String) {
        val e = env()
        val files = listOf(e.video("a.mp4", 3000, 1), e.video("b.mp4", 2500, 2))
        val originals = files.map { e.contents[it.name]!!.toList() }.toSet()
        val store1 = e.sharedStore()
        run { e.engine(store1).lock(files.map(e::cand)) }
        val ids = store1.entries().map { it.id }
        try {
            run { e.engine(store1, hook = crashingHook(stage, 1)).unlock(ids) }
            throw AssertionError("crash was not triggered at $stage")
        } catch (_: SimulatedCrash) {
        }
        assertNotNull(e.journal())
        val store2 = e.sharedStore()
        val engine2 = e.engine(store2)
        run { engine2.recover() }
        assertRecovered(e)
        run { engine2.resume() }

        assertTrue("$stage: shared vault empty", e.sharedFiles().isEmpty())
        assertTrue("$stage: index empty", store2.entries().isEmpty())
        assertTrue("$stage: exact paths", files.all { it.exists() })
        assertEquals(originals, files.map { it.readBytes().toList() }.toSet())
        assertEquals("$stage: no duplicate names", 2, e.lib.listFiles()!!.size)
        assertNull("$stage: journal cleared", e.journal())
    }

    @Test
    fun renameLockMovesTheFileWithoutCopyingBytes() {
        val e = env()
        val f = e.video("a.mp4", 3000, 1)
        var slices = 0
        val store = e.sharedStore()
        val engine = e.engine(store, hook = { if (it == "copy:slice") slices++ })
        val result = run { engine.lock(listOf(e.cand(f))) }!!

        assertEquals(1, result.ok)
        assertEquals(0, slices)
        assertFalse(f.exists())
        val entry = store.entries().single()
        assertEquals(VaultLocation.SHARED, entry.location)
        assertEquals(3000L, entry.sizeBytes)
        assertTrue(File(e.sharedDir, entry.storedName).readBytes().contentEquals(e.contents["a.mp4"]))
        assertTrue(File(e.sharedDir, ".nomedia").exists())
        assertTrue(e.vaultFiles().isEmpty())
        assertEquals(listOf(f.absolutePath), e.platform.scanned)
        assertNull(e.journal())
        assertEquals(VaultLocation.SHARED, e.sharedStore().entries().single().location)
    }

    @Test
    fun renameUnlockRestoresExactPathAndNeverOverwrites() {
        val e = env()
        val a = e.video("a.mp4", 3000, 1)
        val b = e.video("b.mp4", 1000, 2)
        val store = e.sharedStore()
        run { e.engine(store).lock(listOf(a, b).map(e::cand)) }
        // A new file took over the name of a.mp4 while it was locked
        a.writeBytes(ByteArray(5) { 9 })
        e.platform.scanned.clear()
        var slices = 0
        val engine2 = e.engine(store, hook = { if (it == "copy:slice") slices++ })
        val result = run { engine2.unlock(store.entries().map { it.id }) }!!

        assertEquals(2, result.ok)
        assertEquals(0, slices)
        assertTrue(a.readBytes().contentEquals(ByteArray(5) { 9 }))
        assertTrue(b.readBytes().contentEquals(e.contents["b.mp4"]))
        val restored = e.lib.listFiles()!!.single { it.name != "a.mp4" && it.name != "b.mp4" }
        assertTrue(restored.readBytes().contentEquals(e.contents["a.mp4"]))
        assertTrue(e.sharedFiles().isEmpty())
        assertTrue(store.entries().isEmpty())
        assertEquals(setOf(b.absolutePath, restored.absolutePath), e.platform.scanned.toSet())
        assertNull(e.journal())
    }

    @Test
    fun lockFallsBackToCopyWhenTheRenameFails() {
        val e = env()
        val f = e.video("a.mp4", 3000, 1)
        val store = e.sharedStore()
        val engine = e.engine(store, hook = { if (it == "lock:renaming") e.sharedDir.deleteRecursively() })
        val result = run { engine.lock(listOf(e.cand(f))) }!!

        assertEquals(1, result.ok)
        assertFalse(f.exists())
        val entry = store.entries().single()
        assertEquals(VaultLocation.PRIVATE, entry.location)
        assertTrue(File(e.vaultDir, entry.storedName).readBytes().contentEquals(e.contents["a.mp4"]))
        assertTrue(e.strayTemp().isEmpty())
        assertNull(e.journal())
    }

    @Test
    fun lockUsesCopyWhenTheSourceIsOnAnotherVolume() {
        val e = env()
        e.platform.sameVolume = false
        val f = e.video("a.mp4", 3000, 1)
        val store = e.sharedStore()
        run { e.engine(store).lock(listOf(e.cand(f))) }
        assertEquals(VaultLocation.PRIVATE, store.entries().single().location)
        assertTrue(e.sharedFiles().isEmpty())
    }

    @Test
    fun unlockFallsBackToCopyWhenTheRenameFails() {
        val e = env()
        val f = e.video("a.mp4", 3000, 1)
        val store = e.sharedStore()
        run { e.engine(store).lock(listOf(e.cand(f))) }
        val engine = e.engine(store, hook = { if (it == "unlock:renaming") e.lib.deleteRecursively() })
        val result = run { engine.unlock(store.entries().map { it.id }) }!!

        assertEquals(1, result.ok)
        assertTrue(f.readBytes().contentEquals(e.contents["a.mp4"]))
        assertTrue(e.sharedFiles().isEmpty())
        assertTrue(store.entries().isEmpty())
        assertTrue(e.strayTemp().isEmpty())
        assertNull(e.journal())
    }

    @Test
    fun privateEntriesStillUnlockThroughTheCopyPathNextToSharedOnes() {
        val e = env()
        val oldFile = e.video("old.mp4", 2000, 1)
        val newFile = e.video("new.mp4", 1000, 2)
        e.platform.sameVolume = false
        val store = e.sharedStore()
        run { e.engine(store).lock(listOf(e.cand(oldFile))) }
        e.platform.sameVolume = true
        run { e.engine(store).lock(listOf(e.cand(newFile))) }
        assertEquals(setOf(VaultLocation.PRIVATE, VaultLocation.SHARED), store.entries().map { it.location }.toSet())

        val result = run { e.engine(store).unlock(store.entries().map { it.id }) }!!
        assertEquals(2, result.ok)
        assertTrue(oldFile.readBytes().contentEquals(e.contents["old.mp4"]))
        assertTrue(newFile.readBytes().contentEquals(e.contents["new.mp4"]))
        assertTrue(e.vaultFiles().isEmpty() && e.sharedFiles().isEmpty())
    }

    @Test
    fun settleKeepsSharedEntriesAndDropsOnesWhoseFileIsGone() {
        val e = env()
        val a = e.video("a.mp4", 2000, 1)
        val b = e.video("b.mp4", 1000, 2)
        val store = e.sharedStore()
        run { e.engine(store).lock(listOf(a, b).map(e::cand)) }
        val gone = store.entries().first()
        File(e.sharedDir, gone.storedName).delete()
        run { store.settle { null } }
        assertEquals(1, store.entries().size)
        assertTrue(store.entries().none { it.id == gone.id })
        assertEquals(1, e.sharedFiles().size)
    }

    @Test
    fun settleKeepsSharedEntriesWhenTheListingIsNotTrusted() {
        val e = env()
        val a = e.video("a.mp4", 2000, 1)
        run { e.engine(e.sharedStore()).lock(listOf(e.cand(a))) }
        val entry = e.sharedStore().entries().single()
        File(e.sharedDir, entry.storedName).delete() // looks missing, e.g. all-files access revoked
        val untrusted = e.sharedStore { false }
        run { untrusted.settle { null } }
        assertEquals(listOf(entry.id), untrusted.entries().map { it.id })
        val trusted = e.sharedStore()
        run { trusted.settle { null } }
        assertTrue(trusted.entries().isEmpty())
    }

    @Test
    fun settleAdoptsSharedFilesWithoutAnEntryOnlyWhenTrusted() {
        val e = env()
        e.sharedDir.mkdirs()
        File(e.sharedDir, ".nomedia").createNewFile()
        File(e.sharedDir, "stray.part").writeBytes(ByteArray(4))
        File(e.sharedDir, "orphan").writeBytes(ByteArray(10) { 1 })

        val untrusted = e.sharedStore { false }
        run { untrusted.settle { "video/mp4" } }
        assertTrue(untrusted.entries().isEmpty())

        val trusted = e.sharedStore()
        run { trusted.settle { "video/mp4" } }
        val adopted = trusted.entries().single()
        assertEquals("orphan", adopted.storedName)
        assertEquals(VaultLocation.SHARED, adopted.location)
        assertEquals(10L, adopted.sizeBytes)
        assertTrue(File(e.sharedDir, "orphan").exists())
        assertTrue(File(e.sharedDir, "stray.part").exists())
        // Idempotent
        run { trusted.settle { "video/mp4" } }
        assertEquals(1, trusted.entries().size)
    }

    @Test
    fun anExceptionAfterTheRenameLeavesTheItemCopyingForNextStartRecovery() {
        val e = env()
        val f = e.video("a.mp4", 3000, 1)
        val store = e.sharedStore()
        e.platform.onLockedThrows = true // fails the lock's own bookkeeping and the in-run recovery attempt too
        val result = run { e.engine(store).lock(listOf(e.cand(f))) }!!
        assertEquals(0, result.failed)
        assertEquals(1, e.sharedFiles().size)
        assertEquals(ItemState.COPYING, e.journal()!!.items.single().state)

        e.platform.onLockedThrows = false
        val store2 = e.sharedStore()
        run { e.engine(store2).recover() }
        assertEquals(1, store2.entries().size)
        assertEquals(VaultLocation.SHARED, store2.entries().single().location)
        assertNull(e.journal())
        assertEquals(1, e.sharedFiles().size)
    }

    @Test
    fun renameLockCrashAtEveryStageRecovers() {
        listOf("lock:renaming", "lock:afterRename", "lock:afterPut").forEach(::renameLockCrashScenario)
    }

    @Test
    fun renameUnlockCrashAtEveryStageRecovers() {
        listOf("unlock:renaming", "unlock:afterRename", "unlock:afterRemove").forEach(::renameUnlockCrashScenario)
    }
}
