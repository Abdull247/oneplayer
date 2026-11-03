package com.player1.app.transfer

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.player1.app.playback.PlaybackPositionStore
import com.player1.app.vault.ConflictNames
import com.player1.app.vault.TransferMode
import com.player1.app.viewmodel.normalizeFolderPath
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Where copied or moved videos go: a folder path, or a folder picked with the system tree picker that has no usable path. */
sealed interface TransferDestination {
    val label: String

    data class Folder(val path: String) : TransferDestination {
        override val label: String get() = path.substringAfterLast('/').ifEmpty { path }
    }

    data class Tree(val uri: Uri, override val label: String) : TransferDestination
}

/**
 * A library video to copy or move: its MediaStore id (the key of its saved position), file path and size. [destFolder]
 * overrides the run's destination folder for this item (a folder move sends each video to its own subfolder).
 */
data class TransferItem(val id: String, val path: String, val sizeBytes: Long, val destFolder: String? = null)

enum class TransferFailure { NO_SPACE, SOURCE_GONE, IO, VERIFY, PERMISSION }

/** A moved video whose original still has to be deleted through the system consent flow (no file access). */
data class SourceCleanup(val id: String, val uri: Uri, val path: String, val newId: String?)

class TransferOutcome(
    val op: FileOp,
    val done: Int,
    /** Moves that were already in the folder. */
    val skipped: Int,
    val failed: Int,
    val reasons: Map<TransferFailure, Int>,
    /** Copies made by a move whose original could not be removed. */
    val keptOriginals: Int,
    val cancelled: Boolean,
    val cleanups: List<SourceCleanup>
)

/** Set from the UI (Cancel); the copy loop checks it between chunks. */
class CancelToken {
    @Volatile
    var cancelled = false
}

/**
 * Copies or moves library videos. Everything runs on Dispatchers.IO. Storage situations:
 * - File access (all-files access on API 30+, legacy storage below): java.io paths. Move tries File.renameTo (instant on
 *   one volume), else copy, verify, delete. Copy writes a hidden `.name.p1part`, syncs, checks the size, renames. Subtitle
 *   files with the same base name go along.
 * - No file access: a destination under Movies, DCIM or Pictures is written with a pending MediaStore insert
 *   (RELATIVE_PATH); any other folder has to come from the system folder picker and is written as a SAF document. A move
 *   copies, verifies, and hands the originals back as [SourceCleanup] for the system delete consent.
 * A partial file is removed on failure and cancel; [PartJournal] covers a process kill.
 */
class LibraryTransferEngine(
    private val context: Context,
    private val positions: PlaybackPositionStore,
    private val journal: PartJournal
) {
    private val resolver get() = context.contentResolver
    private val swept = AtomicBoolean(false)

    fun hasFileAccess(): Boolean {
        val sdk = Build.VERSION.SDK_INT
        val manager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else false
        val legacy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Environment.isExternalStorageLegacy() else false
        return TransferMode.choose(sdk, manager, legacy) == TransferMode.FILE
    }

    @Suppress("DEPRECATION")
    private fun primaryRoot(): String = normalizeFolderPath(Environment.getExternalStorageDirectory().absolutePath)

    /** Folders the app must not write into: its private storage and the shared vault folder. */
    fun blockedRoots(): List<String> = listOf(
        context.filesDir.absolutePath,
        context.cacheDir.absolutePath,
        File(primaryRoot(), ".Player1Vault").path
    )

    /** The primary storage's Movies folder: where "New folder" creates its folder. */
    @Suppress("DEPRECATION")
    fun moviesFolder(): String = File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_MOVIES).path

    /** Top-level folders MediaStore accepts for videos without file access. */
    private val mediaStoreTopFolders = setOf("Movies", "DCIM", "Pictures")

    /** RELATIVE_PATH ("Movies/Holidays/") for [folder] when MediaStore can write there, else null. */
    internal fun relativePathFor(folder: String): String? {
        val root = primaryRoot()
        val f = normalizeFolderPath(folder)
        if (!f.startsWith("$root/")) return null
        val rel = f.removePrefix("$root/")
        return if (rel.substringBefore('/') in mediaStoreTopFolders) "$rel/" else null
    }

    /** True when a transfer into [folder] can work without the system picker: file access, or a MediaStore folder. */
    fun canWriteFolder(folder: String): Boolean = hasFileAccess() || relativePathFor(folder) != null

    /**
     * The destination to use for a picked folder: its path when the path can be written (file access, or a MediaStore
     * folder), else the tree itself for SAF writes.
     */
    fun resolveTree(tree: Uri, label: String, path: String?): TransferDestination =
        if (path != null && canWriteFolder(path)) TransferDestination.Folder(path) else TransferDestination.Tree(tree, label)

    /** Deletes the partial files an earlier process left behind. Once per process. Blocking. */
    fun sweepLeftovers() {
        if (!swept.compareAndSet(false, true)) return
        for (entry in journal.entries()) {
            try {
                if (entry.startsWith(URI_PREFIX)) {
                    val uri = Uri.parse(entry.removePrefix(URI_PREFIX))
                    if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(resolver, uri)
                    else resolver.delete(uri, null, null)
                } else {
                    val f = File(entry)
                    if (f.name.endsWith(FileCopyCore.PART_SUFFIX)) f.delete()
                }
            } catch (e: Exception) {
                android.util.Log.w("LibraryTransfer", "Leftover cleanup failed: ${e.javaClass.simpleName}")
            }
            journal.remove(entry)
        }
    }

    private class Meter(val total: Long, val publish: (index: Int, done: Long, total: Long) -> Unit) {
        var done = 0L
        var index = 0
        private var last = 0L

        fun add(n: Long) {
            done += n
            emit(force = false)
        }

        fun emit(force: Boolean) {
            val now = SystemClock.elapsedRealtime()
            if (force || now - last >= 150L) {
                last = now
                publish(index, done, total)
            }
        }
    }

    private sealed interface ItemResult {
        class Done(
            val newPath: String?,
            val newId: String?,
            val oldPathGone: String?,
            val keptOriginal: Boolean = false,
            val cleanup: SourceCleanup? = null
        ) : ItemResult

        class Failed(val reason: TransferFailure) : ItemResult
    }

    /**
     * Runs the transfer. [onProgress] is called only while bytes are copied (a batch of instant renames reports nothing).
     * Items already finished stay finished when the run is cancelled; the cancelled file is rolled back.
     */
    suspend fun run(
        op: FileOp,
        items: List<TransferItem>,
        dest: TransferDestination,
        cancel: CancelToken,
        onProgress: (index: Int, bytesDone: Long, bytesTotal: Long) -> Unit
    ): TransferOutcome = withContext(Dispatchers.IO) {
        val fileMode = hasFileAccess()
        val (work, skipped) = when (dest) {
            is TransferDestination.Folder -> {
                // A move of a file already in its destination folder is a no-op; items may name their own folder
                val needed = items.filter { it.path in TransferRules.partition(op, it.destFolder ?: dest.path, listOf(it.path)).first }
                needed to (items.size - needed.size)
            }
            is TransferDestination.Tree -> items to 0
        }
        val meter = Meter(work.sumOf { it.sizeBytes.coerceAtLeast(0L) }, onProgress)
        val checkCancel: () -> Unit = { if (cancel.cancelled) throw UserCancelled() }
        val toScan = LinkedHashSet<String>()
        val moved = ArrayList<Pair<TransferItem, ItemResult.Done>>()
        val cleanups = ArrayList<SourceCleanup>()
        val reasons = HashMap<TransferFailure, Int>()
        var done = 0
        var failed = 0
        var kept = 0
        var cancelled = false
        var scopeCancel: CancellationException? = null

        try {
            for ((i, item) in work.withIndex()) {
                checkCancel()
                meter.index = i + 1
                val result = try {
                    transferOne(op, item, dest, fileMode, meter, checkCancel)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("LibraryTransfer", "Item failed: ${e.javaClass.simpleName}")
                    ItemResult.Failed(failureOf(e))
                }
                when (result) {
                    is ItemResult.Failed -> {
                        failed++
                        reasons.merge(result.reason, 1, Int::plus)
                    }
                    is ItemResult.Done -> {
                        done++
                        result.newPath?.let { toScan += it }
                        result.oldPathGone?.let { toScan += it }
                        if (result.keptOriginal) kept++
                        result.cleanup?.let { cleanups += it }
                        if (op == FileOp.MOVE && result.oldPathGone != null) moved += item to result
                    }
                }
            }
        } catch (e: UserCancelled) {
            cancelled = true
        } catch (e: CancellationException) {
            scopeCancel = e
        }

        // Finished work is published even after a cancel: scan, then carry the saved positions of moved videos over
        withContext(NonCancellable) {
            val scanned = scan(toScan.toList())
            moved.forEach { (item, result) ->
                val newId = result.newId ?: result.newPath?.let { scanned[it] }?.let(::mediaIdOf)
                if (newId != null && newId != item.id) positions.migrateVideoId(item.id, newId)
            }
        }
        scopeCancel?.let { throw it }
        TransferOutcome(op, done, skipped, failed, reasons, kept, cancelled, cleanups)
    }

    /**
     * After a folder move or delete: removes the folders under [roots] that are now completely empty (see
     * [FolderTransfer.removeEmptyTree]). Needs file access; without it nothing is removed. Returns how many of [roots] are
     * still there. Blocking.
     */
    fun removeEmptiedFolders(roots: Collection<String>): Int {
        if (hasFileAccess()) roots.forEach { FolderTransfer.removeEmptyTree(File(it)) }
        return roots.count { File(it).exists() }
    }

    /** Positions of videos whose originals were deleted by the consent flow follow them to the copies. */
    fun migrateAfterDelete(cleanups: List<SourceCleanup>) {
        cleanups.forEach { c ->
            val gone = try {
                resolver.query(c.uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count == 0 } ?: false
            } catch (_: Exception) {
                false
            }
            if (gone && c.newId != null && c.newId != c.id) positions.migrateVideoId(c.id, c.newId)
        }
    }

    private suspend fun transferOne(
        op: FileOp,
        item: TransferItem,
        dest: TransferDestination,
        fileMode: Boolean,
        meter: Meter,
        checkCancel: () -> Unit
    ): ItemResult = when (dest) {
        is TransferDestination.Folder -> {
            val folder = item.destFolder ?: dest.path
            if (fileMode) {
                byPath(op, item, File(folder), meter, checkCancel)
            } else {
                val rel = relativePathFor(folder)
                if (rel == null) ItemResult.Failed(TransferFailure.PERMISSION) else viaMediaStore(op, item, rel, meter, checkCancel)
            }
        }
        is TransferDestination.Tree -> viaTree(op, item, dest.uri, fileMode, meter, checkCancel)
    }

    // ── File access: java.io ─────────────────────────────────────────

    private suspend fun byPath(op: FileOp, item: TransferItem, destDir: File, meter: Meter, checkCancel: () -> Unit): ItemResult {
        val src = File(item.path)
        if (!src.isFile) return ItemResult.Failed(TransferFailure.SOURCE_GONE)
        val siblings = src.parentFile?.list()?.toList().orEmpty()
        val sidecars = Sidecars.namesFor(src.name, siblings)

        if (op == FileOp.MOVE) {
            val renamed = FileCopyCore.renameInto(src, destDir)
            if (renamed != null) {
                sidecars.forEach { name ->
                    FileCopyCore.renameInto(File(src.parentFile, name), destDir, Sidecars.targetName(src.name, renamed.name, name))
                }
                meter.add(item.sizeBytes.coerceAtLeast(0L))
                return ItemResult.Done(renamed.path, null, src.path)
            }
        }
        if (!TransferRules.hasSpace(src.length(), freeSpace(destDir))) return ItemResult.Failed(TransferFailure.NO_SPACE)
        meter.emit(force = true)
        val copy = FileCopyCore.copyInto(
            src, destDir,
            onTemp = { journal.add(it.path) },
            onTempGone = { journal.remove(it.path) },
            checkCancel = checkCancel,
            onBytes = { meter.add(it.toLong()) }
        )
        sidecars.forEach { name ->
            val target = Sidecars.targetName(src.name, copy.name, name)
            // Never overwrite; a subtitle that cannot follow is not worth failing the video for
            if (!File(destDir, target).exists()) {
                try {
                    FileCopyCore.copyInto(
                        File(src.parentFile, name), destDir, target,
                        onTemp = { journal.add(it.path) }, onTempGone = { journal.remove(it.path) }
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
        if (op == FileOp.COPY) return ItemResult.Done(copy.path, null, null)
        // Moved by copying: the original goes only now that the copy is complete and verified
        if (!src.delete()) return ItemResult.Done(copy.path, null, null, keptOriginal = true)
        sidecars.forEach { File(src.parentFile, it).delete() }
        return ItemResult.Done(copy.path, null, src.path)
    }

    // ── No file access: MediaStore insert ────────────────────────────

    private fun sourceUri(item: TransferItem): Uri? =
        item.id.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it) }

    /** Source bytes and length: the file with file access, else the content URI. -1 when the length is unknown. */
    @Suppress("Recycle") // the caller closes the stream with use{}
    private fun openSource(item: TransferItem, fileMode: Boolean): Pair<InputStream, Long>? {
        if (fileMode) {
            val f = File(item.path)
            if (f.isFile) return FileInputStream(f) to f.length()
        }
        val uri = sourceUri(item) ?: return null
        val length = try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        val stream = resolver.openInputStream(uri) ?: return null
        return stream to length
    }

    private fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "video/mp4"

    private fun existingNames(rel: String): Set<String> {
        val names = HashSet<String>()
        try {
            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(rel),
                null
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { names += it.lowercase() } }
        } catch (_: Exception) {
        }
        return names
    }

    private suspend fun viaMediaStore(op: FileOp, item: TransferItem, rel: String, meter: Meter, checkCancel: () -> Unit): ItemResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ItemResult.Failed(TransferFailure.PERMISSION)
        val srcUri = sourceUri(item) ?: return ItemResult.Failed(TransferFailure.SOURCE_GONE)
        val (input, length) = openSource(item, fileMode = false) ?: return ItemResult.Failed(TransferFailure.SOURCE_GONE)
        input.use {
            if (length >= 0 && !TransferRules.hasSpace(length, freeSpace(File(primaryRoot())))) return ItemResult.Failed(TransferFailure.NO_SPACE)
            val taken = existingNames(rel)
            val name = ConflictNames.unique(File(item.path).name) { it.lowercase() in taken }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(name))
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return ItemResult.Failed(TransferFailure.PERMISSION)
            val entry = URI_PREFIX + target
            journal.add(entry)
            try {
                meter.emit(force = true)
                val copied = resolver.openOutputStream(target, "w")?.use { out ->
                    FileCopyCore.copyStream(input, out, checkCancel) { meter.add(it.toLong()) }
                } ?: throw IOException("Cannot open the destination")
                verifyLength(target, copied, length)
                resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                try { resolver.delete(target, null, null) } catch (_: Exception) {}
                throw t
            } finally {
                journal.remove(entry)
            }
            val newId = ContentUris.parseId(target).toString()
            return if (op == FileOp.COPY) ItemResult.Done(null, newId, null)
            else ItemResult.Done(null, newId, null, cleanup = SourceCleanup(item.id, srcUri, item.path, newId))
        }
    }

    // ── System folder picker: SAF document ───────────────────────────

    private suspend fun viaTree(op: FileOp, item: TransferItem, tree: Uri, fileMode: Boolean, meter: Meter, checkCancel: () -> Unit): ItemResult {
        val (input, length) = openSource(item, fileMode) ?: return ItemResult.Failed(TransferFailure.SOURCE_GONE)
        input.use {
            val treeDocId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeDocId)
            val taken = HashSet<String>()
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeDocId),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { taken += it.lowercase() } }
            val name = ConflictNames.unique(File(item.path).name) { it.lowercase() in taken }
            val doc = DocumentsContract.createDocument(resolver, parent, mimeOf(name), name)
                ?: return ItemResult.Failed(TransferFailure.PERMISSION)
            val entry = URI_PREFIX + doc
            journal.add(entry)
            try {
                meter.emit(force = true)
                val copied = resolver.openOutputStream(doc, "w")?.use { out ->
                    FileCopyCore.copyStream(input, out, checkCancel) { meter.add(it.toLong()) }
                } ?: throw IOException("Cannot open the destination")
                verifyLength(doc, copied, length)
            } catch (t: Throwable) {
                try { DocumentsContract.deleteDocument(resolver, doc) } catch (_: Exception) {}
                throw t
            } finally {
                journal.remove(entry)
            }
        }
        if (op == FileOp.COPY) return ItemResult.Done(null, null, null)
        if (fileMode) {
            val src = File(item.path)
            if (!src.delete()) return ItemResult.Done(null, null, null, keptOriginal = true)
            return ItemResult.Done(null, null, src.path)
        }
        val uri = sourceUri(item) ?: return ItemResult.Done(null, null, null, keptOriginal = true)
        return ItemResult.Done(null, null, null, cleanup = SourceCleanup(item.id, uri, item.path, null))
    }

    /** The written document must have exactly the bytes copied, and the source's length when that is known. */
    private fun verifyLength(target: Uri, copied: Long, sourceLength: Long) {
        if (sourceLength >= 0 && copied != sourceLength) throw IOException("Size mismatch")
        val written = try {
            resolver.openAssetFileDescriptor(target, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        if (written >= 0 && written != copied) throw IOException("Size mismatch")
    }

    // ── Helpers ──────────────────────────────────────────────────────

    private fun freeSpace(dir: File): Long = try {
        StatFs(generateSequence(dir) { it.parentFile }.first { it.exists() }.path).availableBytes
    } catch (_: Exception) {
        Long.MAX_VALUE
    }

    /** Scans [paths] (new files and the vanished old ones) and returns each path's MediaStore Uri; waits for the scanner. */
    private suspend fun scan(paths: List<String>): Map<String, Uri?> {
        if (paths.isEmpty()) return emptyMap()
        return withTimeoutOrNull(SCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine<Map<String, Uri?>> { cont ->
                val result = ConcurrentHashMap<String, Uri>()
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { path, uri ->
                    result[path] = uri ?: Uri.EMPTY
                    if (left.decrementAndGet() == 0 && cont.isActive) {
                        cont.resume(result.mapValues { e -> e.value.takeIf { u -> u != Uri.EMPTY } })
                    }
                }
            }
        } ?: emptyMap()
    }

    private fun mediaIdOf(uri: Uri): String? = try {
        ContentUris.parseId(uri).takeIf { it >= 0 }?.toString()
    } catch (_: Exception) {
        null
    }

    private fun failureOf(e: Exception): TransferFailure {
        val msg = e.message.orEmpty()
        return when {
            e is SecurityException -> TransferFailure.PERMISSION
            msg.contains("ENOSPC") || msg.contains("No space left") -> TransferFailure.NO_SPACE
            msg.contains("Size mismatch") -> TransferFailure.VERIFY
            else -> TransferFailure.IO
        }
    }

    private companion object {
        const val URI_PREFIX = "uri:"
        const val SCAN_TIMEOUT_MS = 15_000L
    }
}
