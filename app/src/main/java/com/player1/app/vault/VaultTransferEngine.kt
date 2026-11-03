package com.player1.app.vault

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID

/** A library video to move into the vault. [sizeBytes] is only a hint for progress; the copy re-reads the real size. */
data class LockCandidate(
    val mediaStoreId: Long?,
    val srcPath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val dateModified: Long
)

/**
 * Moves videos between the library and the vault, one file at a time (copy, verify, delete the original, next),
 * so peak extra space is one file. Every state change is journaled to `ops.json` first, so [recover] can finish or
 * undo whatever a crash interrupted. Logs carry only the op id, error classes and counts, never paths or names.
 *
 * Not wired into the UI yet: the ViewModel's own lock/unlock stays in place until the service step.
 */
class VaultTransferEngine(
    private val store: VaultStore,
    private val platform: TransferPlatform,
    private val transfers: VaultTransfers,
    private val freeSpace: (File) -> Long,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val marginBytes: Long = SpacePolicy.DEFAULT_MARGIN_BYTES,
    private val sliceBytes: Long = SLICE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.w(TAG, it) },
    /** Test seam: called at named points of the item pipeline. A hook may throw to simulate a process death. */
    private val hook: (String) -> Unit = {}
) {
    private val dir: File = store.dir
    private val journalFile = JournalFile(dir)
    private val runLock = Mutex()
    private var recoverableSeq = 0

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var interruptRequested = false

    /** Set by the ViewModel: asks the library to rescan after files appeared or disappeared. */
    @Volatile
    var onLibraryChanged: () -> Unit = {}

    /** Set by the service: called when bytes are about to be copied (never for the rename fast path). */
    @Volatile
    var onCopyStart: () -> Unit = {}

    val isRunning: Boolean get() = runLock.isLocked

    /** Stops after the item currently being copied is rolled back; an item already COPIED is completed first. */
    fun cancel() {
        cancelRequested = true
    }

    /** Like [cancel] but leaves the remaining items PENDING and the journal in place (service timeout or shutdown). */
    fun interrupt() {
        interruptRequested = true
    }

    fun currentMode(): TransferMode = platform.currentMode()

    /** The journal if it still has unfinished items (blocking file read; call off the main thread). */
    fun unfinishedJournal(): TransferJournal? = journalFile.load()?.takeIf { j -> j.items.any { !TransferStateMachine.isTerminal(it.state) } }

    // ── Entry points ────────────────────────────────────────────────

    /** Locks [candidates]. Returns null when another transfer is running or an unfinished journal must be resumed first. */
    suspend fun lock(candidates: List<LockCandidate>): VaultTransferState.Finished? = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext null
        try {
            if (hasUnfinishedJournal()) return@withContext null
            execute(buildLockJournal(candidates))
        } finally {
            runLock.unlock()
        }
    }

    /** Restores the vault entries [entryIds]. Returns null when another transfer is running or a journal is unfinished. */
    suspend fun unlock(entryIds: List<String>): VaultTransferState.Finished? = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext null
        try {
            if (hasUnfinishedJournal()) return@withContext null
            execute(buildUnlockJournal(entryIds))
        } finally {
            runLock.unlock()
        }
    }

    /**
     * Writes the journal for a lock without running it; the foreground service then calls [resume]. False when a
     * transfer is running or an unfinished journal exists.
     */
    suspend fun prepareLock(candidates: List<LockCandidate>): Boolean = withContext(ioDispatcher) {
        prepare { buildLockJournal(candidates) }
    }

    suspend fun prepareUnlock(entryIds: List<String>): Boolean = withContext(ioDispatcher) {
        prepare { buildUnlockJournal(entryIds) }
    }

    private suspend fun prepare(build: suspend () -> TransferJournal): Boolean {
        if (!runLock.tryLock()) return false
        try {
            if (hasUnfinishedJournal()) return false
            val journal = build()
            if (journal.items.isEmpty()) return false
            journalFile.save(journal)
            return true
        } finally {
            runLock.unlock()
        }
    }

    private suspend fun buildLockJournal(candidates: List<LockCandidate>): TransferJournal {
        store.awaitLoaded()
        val mode = platform.currentMode()
        val items = candidates.map { c ->
            val (relativePath, volumeName) = platform.lookupLocation(c.mediaStoreId)
            val id = UUID.randomUUID().toString()
            TransferItem(
                entryId = id, mediaStoreId = c.mediaStoreId, srcPath = c.srcPath, sizeBytes = c.sizeBytes,
                entry = VaultEntry(
                    id = id, storedName = id, originalPath = c.srcPath, relativePath = relativePath,
                    volumeName = volumeName, displayName = c.displayName, mimeType = c.mimeType,
                    sizeBytes = c.sizeBytes, durationMs = c.durationMs, width = c.width, height = c.height,
                    dateAdded = c.dateAdded, dateModified = c.dateModified, lockedAt = clock(),
                    mediaStoreId = c.mediaStoreId
                )
            )
        }
        return TransferJournal(newOpId(), TransferKind.LOCK, mode, clock(), items)
    }

    private suspend fun buildUnlockJournal(entryIds: List<String>): TransferJournal {
        store.awaitLoaded()
        val items = entryIds.map { id ->
            val size = store.get(id)?.let { store.fileFor(it).length() } ?: 0L
            TransferItem(entryId = id, mediaStoreId = null, srcPath = null, sizeBytes = size)
        }
        return TransferJournal(newOpId(), TransferKind.UNLOCK, platform.currentMode(), clock(), items)
    }

    /** Continues the PENDING items of a journal found by [recover]. */
    suspend fun resume(): VaultTransferState.Finished? = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext null
        try {
            val journal = journalFile.load() ?: return@withContext null
            if (journal.items.none { it.state == ItemState.PENDING }) {
                journalFile.clear()
                return@withContext null
            }
            store.awaitLoaded()
            execute(rebase(journal))
        } finally {
            runLock.unlock()
        }
    }

    /** Gives up on the PENDING items of an unfinished journal and removes it. */
    suspend fun discardUnfinished() = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext
        try {
            journalFile.clear()
            transfers.acknowledge()
        } finally {
            runLock.unlock()
        }
    }

    /**
     * Resolves what a crash left behind, using the journal and the files on disk. Afterwards every item is
     * terminal or PENDING and no partial file remains. Leftover PENDING items publish [VaultTransferState.Recoverable].
     * Must run before [VaultStore.settle]. Does nothing while a transfer is running.
     */
    suspend fun recover() = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext
        try {
            recoverLocked()
        } finally {
            runLock.unlock()
        }
    }

    /**
     * Startup entry point: recovers a crashed transfer, then runs [settle] (legacy migration, [VaultStore.settle]),
     * all under the transfer lock. When a transfer is live both are skipped, because settle would adopt the files of
     * the running transfer (renamed but not yet indexed) as orphans. Returns false when skipped.
     */
    suspend fun recoverAndSettle(settle: suspend () -> Unit): Boolean = withContext(ioDispatcher) {
        if (!runLock.tryLock()) return@withContext false
        try {
            recoverLocked()
            settle()
            true
        } finally {
            runLock.unlock()
        }
    }

    /** Publishes [VaultTransferState.Recoverable] when a journal has PENDING items. Blocking file read. */
    fun publishRecoverableIfUnfinished(): Boolean {
        val journal = unfinishedJournal() ?: return false
        val pending = journal.items.count { it.state == ItemState.PENDING }
        if (pending == 0) return false
        transfers.set(VaultTransferState.Recoverable(journal.kind, pending, ++recoverableSeq))
        return true
    }

    /** True after [cancel] or [interrupt] until the next run starts. */
    val stopRequested: Boolean get() = cancelRequested || interruptRequested

    /**
     * Before a resume: when nothing is half-done, the journal's mode and targets are stale (the permission or the
     * target folder may have changed since it was written), so they are decided again now.
     */
    private fun rebase(journal: TransferJournal): TransferJournal {
        if (journal.items.any { !TransferStateMachine.isTerminal(it.state) && it.state != ItemState.PENDING }) return journal
        return journal.copy(
            mode = platform.currentMode(),
            items = journal.items.map { if (it.state == ItemState.PENDING) it.copy(targetPath = null, targetUri = null) else it }
        )
    }

    private suspend fun recoverLocked() {
        store.awaitLoaded()
        val journal = journalFile.load() ?: return
        val op = Op(journal)
        for (i in journal.items.indices) recoverItem(op, i)
        journal.items.indices.forEach { i ->
            val it = op.journal.items[i]
            if (op.journal.kind == TransferKind.UNLOCK && op.journal.mode == TransferMode.FILE &&
                it.state == ItemState.DONE && it.targetPath != null
            ) op.scanPaths += it.targetPath
            // A renamed lock leaves a stale library row at the old path
            if (op.journal.kind == TransferKind.LOCK && it.viaRename && it.state == ItemState.DONE && it.srcPath != null) op.scanPaths += it.srcPath
        }
        val remaining = op.journal.items.count { it.state == ItemState.PENDING }
        log("op=${journal.opId} recovered, items=${journal.items.size} pending=$remaining")
        if (op.scanPaths.isNotEmpty()) {
            try { platform.scanFiles(op.scanPaths) } catch (e: Exception) { log("op=${journal.opId} scan failed: ${e.javaClass.simpleName}") }
        }
        runCatching { onLibraryChanged() }
        if (remaining == 0) {
            journalFile.clear()
        } else {
            transfers.set(VaultTransferState.Recoverable(journal.kind, remaining))
        }
    }

    private fun hasUnfinishedJournal(): Boolean =
        journalFile.load()?.items?.any { !TransferStateMachine.isTerminal(it.state) } == true

    private fun newOpId() = UUID.randomUUID().toString()

    // ── Running an operation ────────────────────────────────────────

    private inner class Op(var journal: TransferJournal) {
        val mode: TransferMode get() = journal.mode
        val scanPaths = mutableListOf<String>()
        var index = 0
        var bytesDone = 0L
        var bytesTotal = journal.items.filter { it.state == ItemState.PENDING }.sumOf { it.sizeBytes }
        private var baseDone = 0L
        private var lastEmit = 0L

        fun set(i: Int, item: TransferItem) {
            journal = journal.copy(items = journal.items.toMutableList().also { it[i] = item })
            journalFile.save(journal)
        }

        fun fail(i: Int, item: TransferItem, reason: FailReason) = set(i, item.on(TransferEvent.FAIL, reason))

        fun beginItem(i: Int) {
            index = i + 1
            baseDone = bytesDone
            emit()
        }

        fun adjustTotal(hint: Long, actual: Long) {
            bytesTotal += actual - hint
        }

        fun itemCopied(size: Long) {
            bytesDone = baseDone + size
            emit()
        }

        /** Throttled to one update per 250 ms. */
        fun onBytes(pos: Long) {
            val now = clock()
            if (now - lastEmit < PROGRESS_INTERVAL_MS) return
            lastEmit = now
            bytesDone = baseDone + pos
            emit()
        }

        private fun emit() {
            transfers.set(VaultTransferState.Running(journal.kind, index, journal.items.size, bytesDone, bytesTotal))
        }
    }

    private suspend fun execute(initial: TransferJournal): VaultTransferState.Finished {
        cancelRequested = false
        interruptRequested = false
        val job = currentCoroutineContext()[Job]
        val stop = { cancelRequested || interruptRequested || job?.isActive == false }
        val op = Op(initial)
        op.journal.let { journalFile.save(it) }
        for (i in initial.items.indices) {
            val item = op.journal.items[i]
            if (item.state != ItemState.PENDING) continue
            if (stop()) {
                // A user cancel ends the remaining items; an interruption keeps them PENDING for a later resume
                if (cancelRequested) op.set(i, item.on(TransferEvent.CANCEL))
                continue
            }
            op.beginItem(i)
            try {
                when (initial.kind) {
                    TransferKind.LOCK -> lockOne(op, i, stop)
                    TransferKind.UNLOCK -> unlockOne(op, i, stop)
                }
            } catch (e: Exception) {
                log("op=${initial.opId} item failed unexpectedly: ${e.javaClass.simpleName}")
                withContext(NonCancellable) {
                    runCatching { recoverItem(op, i) }
                    val after = op.journal.items[i]
                    // A renamed file sitting at the shared target stays COPYING: the next start's recovery indexes it
                    val atTarget = after.viaRename && after.state == ItemState.COPYING &&
                        after.entry?.let { store.fileFor(it).isFile } == true
                    if (!TransferStateMachine.isTerminal(after.state) && !atTarget) {
                        runCatching { op.set(i, after.copy(state = ItemState.FAILED, reason = FailReason.IO)) }
                    }
                }
            }
        }
        return withContext(NonCancellable) { finish(op, cancelRequested) }
    }

    private suspend fun finish(op: Op, cancelled: Boolean): VaultTransferState.Finished {
        if (cancelled) {
            op.journal.items.forEachIndexed { i, item ->
                if (item.state == ItemState.PENDING) op.set(i, item.on(TransferEvent.CANCEL))
            }
        }
        val journal = op.journal
        if (journal.mode == TransferMode.FILE && op.scanPaths.isNotEmpty()) {
            try { platform.scanFiles(op.scanPaths) } catch (e: Exception) { log("op=${journal.opId} scan failed: ${e.javaClass.simpleName}") }
        }
        runCatching { onLibraryChanged() }
        if (journal.items.all { TransferStateMachine.isTerminal(it.state) }) journalFile.clear()

        val failedItems = journal.items.filter { it.state == ItemState.FAILED }
        val result = VaultTransferState.Finished(
            ok = journal.items.count { it.state == ItemState.DONE },
            failed = failedItems.size,
            reasons = failedItems.groupingBy { it.reason ?: FailReason.IO }.eachCount(),
            failedIds = failedItems.map { if (journal.kind == TransferKind.LOCK) (it.mediaStoreId?.toString() ?: it.entryId) else VaultIds.toVideoId(it.entryId) },
            kind = journal.kind
        )
        log("op=${journal.opId} finished ok=${result.ok} failed=${result.failed} reasons=${result.reasons}")
        val remaining = journal.items.count { it.state == ItemState.PENDING }
        transfers.set(if (remaining > 0) VaultTransferState.Recoverable(journal.kind, remaining) else result)
        return result
    }

    // ── Lock ────────────────────────────────────────────────────────

    private suspend fun lockOne(op: Op, i: Int, stop: () -> Boolean) {
        var item = op.journal.items[i]
        val entry = item.entry
        if (entry == null) { op.fail(i, item, FailReason.IO); return }
        // Nothing is copied for a file whose original could not be removed afterwards
        if (!platform.sourceDeletable(item, op.mode)) { op.fail(i, item, FailReason.PERMISSION); return }
        if (op.mode == TransferMode.FILE && store.sharedDir != null && platform.sameVolumeAsSharedVault(item.srcPath)) {
            if (renameLock(op, i, item, entry)) return
            item = op.journal.items[i] // back to PENDING: the copy path takes over
        }
        val part =File(dir, item.entryId + VaultStore.PART_SUFFIX)

        val source = try {
            platform.openSource(item, op.mode)
        } catch (e: Exception) {
            log("op=${op.journal.opId} open failed: ${e.javaClass.simpleName}")
            op.fail(i, item, reasonFor(e)); return
        }
        if (source == null) { op.fail(i, item, FailReason.SOURCE_GONE); return }

        val written: Long
        try {
            written = source.use { src ->
                val size = src.size
                if (!SpacePolicy.fits(size, freeSpace(dir), marginBytes)) {
                    op.fail(i, item, FailReason.NO_SPACE); return
                }
                op.adjustTotal(item.sizeBytes, size)
                // Journal first: from here a crash leaves a COPYING item that recovery knows how to undo
                item = item.copy(sizeBytes = size, entry = entry.copy(sizeBytes = size)).on(TransferEvent.BEGIN_COPY)
                op.set(i, item)
                hook("lock:copying")
                FileOutputStream(part).use { out -> copyAndSync(src.input, out, size, op, stop) }
            }
        } catch (e: Exception) {
            part.delete()
            log("op=${op.journal.opId} copy failed: ${e.javaClass.simpleName}")
            op.fail(i, item, reasonFor(e)); return
        }
        if (written < 0) { // cancelled
            part.delete()
            op.set(i, item.on(TransferEvent.ROLLBACK)); return
        }
        if (written != item.sizeBytes || part.length() != item.sizeBytes) {
            part.delete()
            op.fail(i, item, FailReason.VERIFY); return
        }
        withContext(NonCancellable) { finishLock(op, i, item, part) }
    }

    /**
     * Fast path: moves the original into the shared vault directory with one File.renameTo (atomic, instant, no bytes
     * copied). Returns true when the item was handled (DONE or failed); false when the copy path should run, with the
     * item back in PENDING. The intent is journaled first, so a crash at any point leaves the file at exactly one end.
     */
    private suspend fun renameLock(op: Op, i: Int, item: TransferItem, entry: VaultEntry): Boolean {
        val shared = store.sharedDir ?: return false
        val src = File(item.srcPath ?: return false)
        if (!src.isFile) return false // the copy path reports SOURCE_GONE
        if (!(shared.isDirectory || shared.mkdirs())) return false
        runCatching { File(shared, ".nomedia").createNewFile() }
        val size = src.length()
        val sharedEntry = entry.copy(location = VaultLocation.SHARED, sizeBytes = size)
        val target = store.fileFor(sharedEntry)
        if (target.exists()) return false // renameTo would overwrite it
        op.adjustTotal(item.sizeBytes, size)
        val begun = item.copy(sizeBytes = size, entry = sharedEntry, viaRename = true).on(TransferEvent.BEGIN_COPY)
        op.set(i, begun)
        hook("lock:renaming")
        val renamed = try { src.renameTo(target) } catch (_: SecurityException) { false }
        if (!renamed) {
            // A failed rename leaves the original untouched (other volume, no permission)
            op.set(i, begun.on(TransferEvent.ROLLBACK).copy(entry = entry, viaRename = false))
            return false
        }
        withContext(NonCancellable) {
            hook("lock:afterRename")
            store.put(sharedEntry)
            hook("lock:afterPut")
            platform.onLocked(sharedEntry)
            op.scanPaths += src.absolutePath
            op.itemCopied(size)
            op.set(i, begun.on(TransferEvent.RENAMED))
        }
        return true
    }

    /** From a verified .part to DONE. Not cancellable: a COPIED item is always completed or rolled back. */
    private suspend fun finishLock(op: Op, i: Int, copying: TransferItem, part: File) {
        val entry = copying.entry!!
        hook("lock:afterCopy")
        val finalFile = File(dir, entry.storedName)
        if (!part.renameTo(finalFile)) {
            part.delete()
            op.fail(i, copying, FailReason.IO); return
        }
        hook("lock:afterRename")
        store.put(entry)
        hook("lock:afterPut")
        val copied = copying.on(TransferEvent.COPY_VERIFIED)
        op.set(i, copied)
        hook("lock:afterCopied")
        if (platform.deleteSource(copied, op.mode)) {
            hook("lock:afterSourceDelete")
            platform.onLocked(entry)
            op.itemCopied(copied.sizeBytes)
            op.set(i, copied.on(TransferEvent.COMPLETE))
        } else {
            // The original could not be removed (no write grant): undo the vault copy, nothing is lost or duplicated
            finalFile.delete()
            store.remove(entry.id)
            op.fail(i, copied, FailReason.PERMISSION)
        }
    }

    // ── Unlock ──────────────────────────────────────────────────────

    private suspend fun unlockOne(op: Op, i: Int, stop: () -> Boolean) {
        var item = op.journal.items[i]
        val entry = store.get(item.entryId)
        val vaultFile = entry?.let { store.fileFor(it) }
        if (entry == null || vaultFile == null || !vaultFile.isFile) { op.fail(i, item, FailReason.SOURCE_GONE); return }
        val size = vaultFile.length()
        op.adjustTotal(item.sizeBytes, size)
        item = item.copy(sizeBytes = size)
        if (op.mode == TransferMode.FILE && entry.location == VaultLocation.SHARED && renameUnlock(op, i, item, entry, vaultFile)) return
        if (op.mode == TransferMode.FILE) unlockToFile(op, i, item, entry, vaultFile, stop)
        else unlockToMediaStore(op, i, item, entry, vaultFile, stop)
    }

    /**
     * Fast path: renames a shared-vault file back to its original folder (same naming and conflict rules as the copy
     * path). Returns true when handled; false when the rename failed (other volume, permission) and the copy path
     * should run, with the item back in PENDING.
     */
    private suspend fun renameUnlock(op: Op, i: Int, item: TransferItem, entry: VaultEntry, vaultFile: File): Boolean {
        val targetDir = pickTargetDir(entry) ?: return false
        val baseName = entry.originalPath?.let { File(it).name }?.takeIf { it.isNotBlank() } ?: entry.displayName
        val target = File(targetDir, ConflictNames.unique(baseName) { File(targetDir, it).exists() })
        val begun = item.copy(targetPath = target.absolutePath, viaRename = true).on(TransferEvent.BEGIN_COPY)
        op.set(i, begun) // target journaled before the rename
        hook("unlock:renaming")
        val renamed = try { vaultFile.renameTo(target) } catch (_: SecurityException) { false }
        if (!renamed) {
            op.set(i, begun.on(TransferEvent.ROLLBACK).copy(targetPath = null, viaRename = false))
            return false
        }
        withContext(NonCancellable) {
            hook("unlock:afterRename")
            op.scanPaths += target.absolutePath
            store.remove(entry.id)
            hook("unlock:afterRemove")
            platform.onUnlocked(entry)
            op.itemCopied(item.sizeBytes)
            op.set(i, begun.on(TransferEvent.RENAMED))
        }
        return true
    }

    private suspend fun unlockToFile(op: Op, i: Int, start: TransferItem, entry: VaultEntry, vaultFile: File, stop: () -> Boolean) {
        var item = start
        val size = item.sizeBytes
        val targetDir = pickTargetDir(entry)
        if (targetDir == null) { op.fail(i, item, FailReason.IO); return }
        if (!SpacePolicy.fits(size, freeSpace(targetDir), marginBytes)) { op.fail(i, item, FailReason.NO_SPACE); return }
        val baseName = entry.originalPath?.let { File(it).name }?.takeIf { it.isNotBlank() } ?: entry.displayName
        val target = File(targetDir, ConflictNames.unique(baseName) { File(targetDir, it).exists() })
        val tmp = File(targetDir, tempName(entry.id))

        item = item.copy(targetPath = target.absolutePath).on(TransferEvent.BEGIN_COPY)
        op.set(i, item) // target journaled before the first byte
        hook("unlock:copying")
        val written = try {
            FileInputStream(vaultFile).use { input -> FileOutputStream(tmp).use { out -> copyAndSync(input, out, size, op, stop) } }
        } catch (e: Exception) {
            tmp.delete()
            log("op=${op.journal.opId} copy failed: ${e.javaClass.simpleName}")
            op.fail(i, item, reasonFor(e)); return
        }
        if (written < 0) {
            tmp.delete()
            op.set(i, item.on(TransferEvent.ROLLBACK)); return
        }
        if (written != size || tmp.length() != size) {
            tmp.delete()
            op.fail(i, item, FailReason.VERIFY); return
        }
        withContext(NonCancellable) {
            hook("unlock:afterCopy")
            if (target.exists() || !tmp.renameTo(target)) {
                tmp.delete()
                op.fail(i, item, FailReason.IO); return@withContext
            }
            hook("unlock:afterRename")
            if (entry.dateModified > 0) runCatching { target.setLastModified(entry.dateModified) }
            op.scanPaths += target.absolutePath
            completeUnlock(op, i, item.on(TransferEvent.COPY_VERIFIED), entry, vaultFile)
        }
    }

    private suspend fun unlockToMediaStore(op: Op, i: Int, start: TransferItem, entry: VaultEntry, vaultFile: File, stop: () -> Boolean) {
        var item = start
        val size = item.sizeBytes
        if (!SpacePolicy.fits(size, freeSpace(platform.mediaStoreRoot()), marginBytes)) { op.fail(i, item, FailReason.NO_SPACE); return }
        val target = try {
            platform.createPendingTarget(entry)
        } catch (e: Exception) {
            log("op=${op.journal.opId} insert failed: ${e.javaClass.simpleName}")
            null
        }
        if (target == null) { op.fail(i, item, FailReason.PERMISSION); return }
        item = item.copy(targetUri = target.uri).on(TransferEvent.BEGIN_COPY)
        try {
            op.set(i, item) // target journaled right after the insert, before the first byte
            hook("unlock:copying")
        } catch (e: Exception) {
            target.abort()
            throw e
        }
        val written = try {
            target.use { t -> FileInputStream(vaultFile).use { input -> copyAndSync(input, t.output, size, op, stop) } }
        } catch (e: Exception) {
            target.abort()
            log("op=${op.journal.opId} copy failed: ${e.javaClass.simpleName}")
            op.fail(i, item, reasonFor(e)); return
        }
        if (written < 0) {
            target.abort()
            op.set(i, item.on(TransferEvent.ROLLBACK)); return
        }
        if (written != size) {
            target.abort()
            op.fail(i, item, FailReason.VERIFY); return
        }
        withContext(NonCancellable) {
            hook("unlock:afterCopy")
            if (!target.commit()) {
                target.abort()
                op.fail(i, item, FailReason.IO); return@withContext
            }
            hook("unlock:afterRename")
            completeUnlock(op, i, item.on(TransferEvent.COPY_VERIFIED), entry, vaultFile)
        }
    }

    private suspend fun completeUnlock(op: Op, i: Int, copying: TransferItem, entry: VaultEntry, vaultFile: File) {
        op.set(i, copying)
        hook("unlock:afterCopied")
        if (vaultFile.exists() && !vaultFile.delete()) {
            op.fail(i, copying, FailReason.IO); return
        }
        hook("unlock:afterVaultFile")
        store.remove(entry.id)
        platform.onUnlocked(entry)
        op.itemCopied(copying.sizeBytes)
        op.set(i, copying.on(TransferEvent.COMPLETE))
    }

    private fun pickTargetDir(entry: VaultEntry): File? {
        val parent = entry.originalPath?.takeIf { it.isNotBlank() }?.let { File(it).parentFile }
        if (parent != null && (parent.isDirectory || parent.mkdirs()) && parent.canWrite()) return parent
        val fallback = platform.defaultUnlockDir()
        return if ((fallback.isDirectory || fallback.mkdirs()) && fallback.canWrite()) fallback else null
    }

    // ── Copying ─────────────────────────────────────────────────────

    /**
     * Copies [size] bytes in slices (FileChannel.transferTo, looping on partial counts; a buffered copy takes over
     * if the channel copy is unsupported), checking [stop] and reporting progress between slices, then fsyncs.
     * Returns the byte count written, or -1 when stopped.
     */
    private fun copyAndSync(input: FileInputStream, out: FileOutputStream, size: Long, op: Op, stop: () -> Boolean): Long {
        runCatching { onCopyStart() }
        val inCh = input.channel
        val outCh = out.channel
        var pos = 0L
        var buffered = false
        var buf: ByteBuffer? = null
        while (pos < size) {
            if (stop()) return -1
            var n = 0L
            if (!buffered) {
                n = try {
                    inCh.transferTo(pos, minOf(sliceBytes, size - pos), outCh)
                } catch (_: IOException) {
                    0L
                }
                if (n <= 0L) buffered = true
            }
            if (buffered) {
                val b = buf ?: ByteBuffer.allocate(BUFFER_BYTES).also { buf = it }
                inCh.position(pos)
                outCh.position(pos)
                val limit = minOf(maxOf(sliceBytes, 1L), size - pos, BUFFERED_SLICE_BYTES)
                var left = limit
                n = 0L
                while (left > 0) {
                    b.clear()
                    if (left < b.capacity()) b.limit(left.toInt())
                    val r = inCh.read(b)
                    if (r < 0) break
                    b.flip()
                    while (b.hasRemaining()) outCh.write(b)
                    n += r
                    left -= r
                }
                if (n == 0L) throw IOException("Source shorter than expected")
            }
            pos += n
            op.onBytes(pos)
            hook("copy:slice")
        }
        out.fd.sync()
        return outCh.size()
    }

    // ── Recovery ────────────────────────────────────────────────────

    private suspend fun recoverItem(op: Op, i: Int) {
        repeat(4) {
            val item = op.journal.items[i]
            if (item.state == ItemState.PENDING || TransferStateMachine.isTerminal(item.state)) return
            val plan = RecoveryPlanner.plan(gatherInput(op, item))
            var refused = false
            for (action in plan.actions) {
                when (action) {
                    RecoveryAction.DELETE_PART -> deletePart(op, item)
                    RecoveryAction.DELETE_FINAL -> deleteFinal(op, item)
                    RecoveryAction.REMOVE_ENTRY -> store.remove(item.entryId)
                    RecoveryAction.PUT_ENTRY -> item.entry?.let { store.put(it) }
                    RecoveryAction.DELETE_SOURCE -> if (!platform.deleteSource(item, op.mode)) refused = true
                    RecoveryAction.DELETE_VAULT_COPY -> deleteVaultCopy(item)
                }
            }
            if (refused) {
                deleteFinal(op, item)
                store.remove(item.entryId)
                op.set(i, item.on(TransferEvent.ROLLBACK))
                return
            }
            if (plan.next == ItemState.DONE && op.journal.kind == TransferKind.LOCK) item.entry?.let { platform.onLocked(it) }
            op.set(i, advance(item, plan))
        }
    }

    private fun advance(item: TransferItem, plan: RecoveryPlan): TransferItem = when (plan.next) {
        ItemState.PENDING -> item.on(TransferEvent.ROLLBACK).copy(
            targetPath = null, targetUri = null, viaRename = false,
            entry = item.entry?.copy(location = VaultLocation.PRIVATE)
        )
        ItemState.COPIED -> item.on(TransferEvent.COPY_VERIFIED)
        ItemState.DONE ->
            if (item.state == ItemState.COPYING && item.viaRename) item.on(TransferEvent.RENAMED)
            else if (item.state == ItemState.COPIED && item.viaRename) item.on(TransferEvent.COMPLETE)
            else if (item.state == ItemState.COPYING) item.on(TransferEvent.COPY_VERIFIED).on(TransferEvent.COMPLETE)
            else item.on(TransferEvent.COMPLETE)
        ItemState.FAILED -> item.on(TransferEvent.FAIL, plan.reason)
        else -> item
    }

    private fun gatherInput(op: Op, item: TransferItem): RecoveryInput {
        val inIndex = store.get(item.entryId) != null
        if (op.journal.kind == TransferKind.LOCK) {
            val part = File(dir, item.entryId + VaultStore.PART_SUFFIX)
            val final = item.entry?.let { store.fileFor(it) } ?: File(dir, item.entryId)
            val srcPath = item.srcPath?.let(::File)
            return RecoveryInput(
                TransferKind.LOCK, item.state, item.sizeBytes, part.exists(), final.isFile, final.length(),
                platform.sourceExists(item, op.mode), if (op.mode == TransferMode.FILE) srcPath?.length() ?: 0L else 0L, inIndex, item.viaRename
            )
        }
        val vault = store.get(item.entryId)?.let { store.fileFor(it) }
        val vaultExists = vault?.isFile == true
        val vaultSize = if (vaultExists) vault.length() else 0L
        if (op.mode == TransferMode.FILE) {
            val target = item.targetPath?.let(::File)
            val tmp = target?.parentFile?.let { File(it, tempName(item.entryId)) }
            return RecoveryInput(
                TransferKind.UNLOCK, item.state, item.sizeBytes, tmp?.exists() == true, target?.isFile == true,
                target?.length() ?: 0L, vaultExists, vaultSize, inIndex, item.viaRename
            )
        }
        val info = item.targetUri?.let { platform.queryTarget(it) } ?: TargetInfo(false, false, 0L)
        return RecoveryInput(
            TransferKind.UNLOCK, item.state, item.sizeBytes, info.pending, info.exists && !info.pending, info.size,
            vaultExists, vaultSize, inIndex
        )
    }

    private fun deletePart(op: Op, item: TransferItem) {
        if (op.journal.kind == TransferKind.LOCK) {
            File(dir, item.entryId + VaultStore.PART_SUFFIX).delete()
        } else if (op.mode == TransferMode.FILE) {
            item.targetPath?.let(::File)?.parentFile?.let { File(it, tempName(item.entryId)).delete() }
        } else {
            item.targetUri?.let { platform.deleteTarget(it) }
        }
    }

    private fun deleteFinal(op: Op, item: TransferItem) {
        if (op.journal.kind == TransferKind.LOCK) {
            (item.entry?.let { store.fileFor(it) } ?: File(dir, item.entryId)).delete()
        } else if (op.mode == TransferMode.FILE) {
            item.targetPath?.let { File(it).delete() }
        } else {
            item.targetUri?.let { platform.deleteTarget(it) }
        }
    }

    private suspend fun deleteVaultCopy(item: TransferItem) {
        val entry = store.get(item.entryId) ?: return
        val file = store.fileFor(entry)
        if (file.exists() && !file.delete()) return // keep the entry so the file is not orphaned
        store.remove(entry.id)
        platform.onUnlocked(entry)
    }

    // ── Helpers ─────────────────────────────────────────────────────

    private fun tempName(entryId: String) = ".$entryId$TEMP_SUFFIX"

    private fun reasonFor(e: Exception): FailReason = when {
        e is SecurityException -> FailReason.PERMISSION
        generateSequence<Throwable>(e) { it.cause }.any { t ->
            t.message?.let { it.contains("ENOSPC") || it.contains("No space left", ignoreCase = true) } == true
        } -> FailReason.NO_SPACE
        else -> FailReason.IO
    }

    private fun TransferItem.on(event: TransferEvent, reason: FailReason? = null): TransferItem =
        copy(state = TransferStateMachine.require(state, event), reason = if (event == TransferEvent.FAIL) reason else null)

    companion object {
        const val TEMP_SUFFIX = ".p1tmp"
        const val SLICE_BYTES = 64L * 1024 * 1024
        private const val BUFFER_BYTES = 1024 * 1024
        private const val BUFFERED_SLICE_BYTES = 8L * 1024 * 1024
        private const val PROGRESS_INTERVAL_MS = 250L
        private const val TAG = "VaultTransfer"
    }
}
