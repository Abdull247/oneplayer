package com.player1.app.vault

import androidx.core.util.AtomicFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/**
 * App-scoped owner of `hidden_vault/index.json`. The in-memory index is the source of truth for reads
 * (synchronous, safe on the main thread); every change updates it atomically and then rewrites the file
 * (via [AtomicFile], under a Mutex, on Dispatchers.IO) with the latest snapshot.
 */
class VaultStore(
    val dir: File,
    val sharedDir: File? = null,
    /** True when listing [sharedDir] can be believed (all-files access granted / legacy storage). */
    val sharedListingTrusted: () -> Boolean = { true }
) : MigrationTarget {

    private val indexFile = AtomicFile(File(dir, INDEX_NAME))
    private val writeMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loaded = CompletableDeferred<Unit>()
    private val _index = MutableStateFlow(VaultIndex())

    /** Observable index; ViewModels map it to UI items. */
    val index: StateFlow<VaultIndex> = _index.asStateFlow()

    override val migratedLegacy: Boolean get() = _index.value.migratedLegacy

    override fun entries(): List<VaultEntry> = _index.value.entries

    fun get(id: String): VaultEntry? = _index.value.entries.firstOrNull { it.id == id }

    /** The file of [entry]: in the private vault, or in the shared vault directory for fast-path entries. */
    fun fileFor(entry: VaultEntry): File =
        File(if (entry.location == VaultLocation.SHARED) sharedDir ?: dir else dir, entry.storedName)

    fun getByStoredName(storedName: String): VaultEntry? = _index.value.entries.firstOrNull { it.storedName == storedName }

    /** Starts reading the index in the background; [awaitLoaded] completes when it is in memory. */
    fun loadAsync() {
        scope.launch { load() }
    }

    suspend fun awaitLoaded() = loaded.await()

    /** Reads the index file (idempotent). A missing file is an empty vault; a corrupt one is set aside. */
    suspend fun load() = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            if (loaded.isCompleted) return@withLock
            var index = VaultIndex()
            try {
                dir.mkdirs()
                val text = try {
                    String(indexFile.readFully(), Charsets.UTF_8)
                } catch (_: FileNotFoundException) {
                    null
                }
                if (text != null) {
                    val parsed = VaultJson.parse(text)
                    if (parsed != null) {
                        index = parsed
                    } else {
                        // Keep the unreadable file for inspection; vault files are re-adopted by the next settle()
                        File(dir, "$INDEX_NAME.corrupt").writeText(text)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Could not read vault index: ${e.javaClass.simpleName}")
            }
            _index.value = index
            loaded.complete(Unit)
            Unit
        }
    }

    suspend fun put(entry: VaultEntry) {
        awaitLoaded()
        _index.update { idx -> idx.copy(entries = idx.entries.filterNot { it.id == entry.id } + entry) }
        persist()
    }

    suspend fun remove(id: String) {
        awaitLoaded()
        var changed = false
        _index.update { idx ->
            val next = idx.entries.filterNot { it.id == id }
            changed = next.size != idx.entries.size
            idx.copy(entries = next)
        }
        if (changed) persist()
    }

    suspend fun update(id: String, block: (VaultEntry) -> VaultEntry) {
        awaitLoaded()
        if (applyUpdate(id, block)) persist()
    }

    /**
     * Non-suspending update for callers on arbitrary threads (playback position, subtitle config). The in-memory
     * change is immediate and ordered; the file write happens in the background with the latest snapshot.
     */
    fun updateAsync(id: String, block: (VaultEntry) -> VaultEntry) {
        if (!loaded.isCompleted) return
        if (applyUpdate(id, block)) scope.launch { persist() }
    }

    private fun applyUpdate(id: String, block: (VaultEntry) -> VaultEntry): Boolean {
        var changed = false
        _index.update { idx ->
            val old = idx.entries.firstOrNull { it.id == id }
            if (old == null) {
                changed = false
                idx
            } else {
                val new = block(old)
                changed = new != old
                if (changed) idx.copy(entries = idx.entries.map { if (it.id == id) new else it }) else idx
            }
        }
        return changed
    }

    override suspend fun commitMigration(newEntries: List<VaultEntry>) {
        awaitLoaded()
        _index.update { idx -> idx.copy(migratedLegacy = true, entries = idx.entries + newEntries) }
        persist() // throws on failure; the caller then leaves the legacy preferences untouched
    }

    private suspend fun persist() = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val bytes = VaultJson.serialize(_index.value).toByteArray(Charsets.UTF_8)
            dir.mkdirs()
            val out = indexFile.startWrite()
            try {
                out.write(bytes)
                indexFile.finishWrite(out)
            } catch (e: Exception) {
                indexFile.failWrite(out)
                throw e
            }
        }
    }

    /**
     * Brings the index and the vault directory back in line at startup:
     * - a `<name>.part` copy whose original still exists is discarded (with its entry); otherwise it is
     *   committed (renamed), so an interrupted lock can at worst duplicate a video, never lose it;
     * - any other unknown file is adopted as an entry (nothing in the directory is ever deleted unknown);
     * - entries whose file is gone are dropped.
     */
    suspend fun settle(mimeForExtension: (String) -> String?) = withContext(Dispatchers.IO) {
        awaitLoaded()
        val files = dir.listFiles() ?: return@withContext
        val before = _index.value

        files.filter { it.isFile && it.name.endsWith(PART_SUFFIX) }.forEach { part ->
            val storedName = part.name.removeSuffix(PART_SUFFIX)
            val entry = getByStoredName(storedName)
            val orig = entry?.originalPath
            if (entry != null && orig != null && File(orig).exists()) {
                part.delete()
                _index.update { idx -> idx.copy(entries = idx.entries.filterNot { it.id == entry.id }) }
            } else {
                val target = File(dir, storedName)
                val committed = part.renameTo(target) || runCatching { part.copyTo(target, overwrite = true); part.delete() }.getOrDefault(false)
                if (!committed) return@forEach
            }
        }

        val onDisk = (dir.listFiles() ?: return@withContext).filter { it.isFile }
        // Shared entries are judged against the shared directory only when its listing is trustworthy: without
        // all-files access (or an unmounted volume) "missing" cannot be told from "cannot look", so they are kept
        val sharedTrusted = sharedDir != null && sharedListingTrusted()
        val sharedOnDisk = if (sharedTrusted) sharedDir.listFiles()?.filter { it.isFile } else null
        val sharedFiles = sharedOnDisk?.map { it.name }?.toSet()
        val known = _index.value.entries.map { it.storedName }.toSet()
        fun adopt(f: File, location: VaultLocation): VaultEntry {
            val ext = f.extension.lowercase()
            return VaultEntry(
                id = UUID.randomUUID().toString(), storedName = f.name, originalPath = null, relativePath = null,
                volumeName = null, displayName = LegacyVaultMigration.legacyDisplayName(f.name),
                mimeType = mimeForExtension(ext) ?: "video/mp4", sizeBytes = f.length(), durationMs = 0L,
                width = 0, height = 0, dateAdded = f.lastModified(), dateModified = f.lastModified(),
                lockedAt = f.lastModified(), mediaStoreId = null, location = location
            )
        }
        // Shared files with an index entry missing (a lock whose entry write was lost) are adopted too, but only
        // from a trustworthy listing. settle() runs only under the transfer lock, never during a live transfer
        val adopted = onDisk.filter { !isReservedName(it.name) && it.name !in known }.map { adopt(it, VaultLocation.PRIVATE) } +
            sharedOnDisk.orEmpty().filter { !isReservedName(it.name) && it.name !in known }.map { adopt(it, VaultLocation.SHARED) }
        // A .part that could not be committed keeps its entry
        val present = onDisk.map { it.name.removeSuffix(PART_SUFFIX) }.toSet() + onDisk.map { it.name }
        _index.update { idx ->
            idx.copy(entries = idx.entries.filter {
                if (it.location == VaultLocation.SHARED) sharedFiles == null || it.storedName in sharedFiles else it.storedName in present
            } +adopted.filter { a -> idx.entries.none { it.storedName == a.storedName } })
        }
        if (_index.value != before) persist()
    }

    companion object {
        const val INDEX_NAME = "index.json"
        const val PART_SUFFIX = ".part"
        private const val TAG = "VaultStore"

        /** Files in the vault directory that are not videos. AtomicFile temp/backup names start with the index name. */
        fun isReservedName(name: String): Boolean =
            name == ".nomedia" || name.startsWith(INDEX_NAME) || name.startsWith("ops.json") || name.endsWith(PART_SUFFIX)
    }
}
