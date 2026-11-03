package com.player1.app.vault

import androidx.core.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException

enum class TransferKind { LOCK, UNLOCK }

enum class ItemState { PENDING, COPYING, COPIED, DONE, FAILED, CANCELLED }

enum class FailReason { NO_SPACE, SOURCE_GONE, IO, VERIFY, PERMISSION }

/**
 * One video of a transfer. For LOCK, [srcPath]/[mediaStoreId] identify the library original and [entry] is the
 * vault entry to create. For UNLOCK, [entryId] is the vault entry being restored and [targetPath] (FILE mode) or
 * [targetUri] (MEDIASTORE mode) is where it is written, journaled before the first byte.
 */
data class TransferItem(
    val entryId: String,
    val mediaStoreId: Long?,
    val srcPath: String?,
    val sizeBytes: Long,
    val state: ItemState = ItemState.PENDING,
    val reason: FailReason? = null,
    val targetPath: String? = null,
    val targetUri: String? = null,
    val entry: VaultEntry? = null,
    /** True while this item is moved with a single File.renameTo (journaled before the rename). */
    val viaRename: Boolean = false
)

data class TransferJournal(
    val opId: String,
    val kind: TransferKind,
    val mode: TransferMode,
    val createdAt: Long,
    val items: List<TransferItem>
)

/**
 * Pure codec for `hidden_vault/ops.json`:
 * `{"version":1,"opId","kind","mode","createdAt","items":[{"entryId","mediaStoreId","srcPath","sizeBytes",
 * "state","reason","targetPath","targetUri","entry":{...}}]}`. Sizes are Long (multi-GB files).
 */
object TransferJournalJson {
    const val VERSION = 1

    fun serialize(j: TransferJournal): String {
        val sb = StringBuilder(256 + j.items.size * 700)
        sb.append("{\"version\":").append(VERSION)
        sb.append(",\"opId\":"); VaultJson.writeString(sb, j.opId)
        sb.append(",\"kind\":\"").append(j.kind.name).append('"')
        sb.append(",\"mode\":\"").append(j.mode.name).append('"')
        sb.append(",\"createdAt\":").append(j.createdAt)
        sb.append(",\"items\":[")
        j.items.forEachIndexed { i, it ->
            if (i > 0) sb.append(',')
            sb.append('{')
            sb.append("\"entryId\":"); VaultJson.writeString(sb, it.entryId)
            sb.append(",\"mediaStoreId\":").append(it.mediaStoreId?.toString() ?: "null")
            sb.append(",\"srcPath\":"); VaultJson.writeNullableString(sb, it.srcPath)
            sb.append(",\"sizeBytes\":").append(it.sizeBytes)
            sb.append(",\"state\":\"").append(it.state.name).append('"')
            sb.append(",\"reason\":")
            if (it.reason == null) sb.append("null") else sb.append('"').append(it.reason.name).append('"')
            sb.append(",\"targetPath\":"); VaultJson.writeNullableString(sb, it.targetPath)
            sb.append(",\"targetUri\":"); VaultJson.writeNullableString(sb, it.targetUri)
            if (it.viaRename) sb.append(",\"viaRename\":true")
            if (it.entry != null) {
                sb.append(",\"entry\":"); VaultJson.writeEntry(sb, it.entry)
            }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    /** Returns null when [text] is not a usable journal. Items with an unknown state or no entry id are dropped. */
    fun parse(text: String): TransferJournal? {
        val root = try {
            VaultJson.parseTree(text)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (root !is Map<*, *>) return null
        val opId = root["opId"] as? String ?: return null
        val kind = enumOrNull<TransferKind>(root["kind"]) ?: return null
        val mode = enumOrNull<TransferMode>(root["mode"]) ?: return null
        val items = (root["items"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::toItem) }
        return TransferJournal(opId, kind, mode, VaultJson.readLong(root, "createdAt") ?: 0L, items)
    }

    private fun toItem(m: Map<*, *>): TransferItem? {
        val entryId = (m["entryId"] as? String)?.takeIf { it.isNotEmpty() } ?: return null
        val state = enumOrNull<ItemState>(m["state"]) ?: return null
        return TransferItem(
            entryId = entryId,
            mediaStoreId = VaultJson.readLong(m, "mediaStoreId"),
            srcPath = m["srcPath"] as? String,
            sizeBytes = VaultJson.readLong(m, "sizeBytes") ?: 0L,
            state = state,
            reason = enumOrNull<FailReason>(m["reason"]),
            targetPath = m["targetPath"] as? String,
            targetUri = m["targetUri"] as? String,
            viaRename = m["viaRename"] == true,
            entry = (m["entry"] as? Map<*, *>)?.let(VaultJson::toEntry)
        )
    }

    private inline fun <reified E : Enum<E>> enumOrNull(v: Any?): E? =
        (v as? String)?.let { name -> enumValues<E>().firstOrNull { it.name == name } }
}

/** `hidden_vault/ops.json`, rewritten atomically on every state transition. */
class JournalFile(private val dir: File) {
    private val file = AtomicFile(File(dir, NAME))

    fun load(): TransferJournal? = try {
        TransferJournalJson.parse(String(file.readFully(), Charsets.UTF_8))
    } catch (_: FileNotFoundException) {
        null
    }

    fun save(journal: TransferJournal) {
        val bytes = TransferJournalJson.serialize(journal).toByteArray(Charsets.UTF_8)
        dir.mkdirs()
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun clear() = file.delete()

    companion object {
        const val NAME = "ops.json"
    }
}
