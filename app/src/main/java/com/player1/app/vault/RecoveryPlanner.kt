package com.player1.app.vault

/**
 * What exists on disk for one journaled item. For LOCK: part = `<uuid>.part` in the vault, final = the vault file,
 * src = the library original. For UNLOCK: part = temp file or pending MediaStore row, final = the restored target,
 * src = the vault file.
 */
data class RecoveryInput(
    val kind: TransferKind,
    val state: ItemState,
    val expectedSize: Long,
    val partExists: Boolean,
    val finalExists: Boolean,
    val finalSize: Long,
    val srcExists: Boolean,
    val srcSize: Long,
    val inIndex: Boolean,
    /** The item is moved with a single rename (no .part, no copy): the file is at exactly one of src and final. */
    val rename: Boolean = false
)

enum class RecoveryAction {
    /** LOCK: delete the .part. UNLOCK: delete the temp file / pending row. */
    DELETE_PART,
    /** LOCK: delete the vault file. UNLOCK: delete the restored target. */
    DELETE_FINAL,
    /** Drop the vault index entry. */
    REMOVE_ENTRY,
    /** Write the journaled vault entry to the index. */
    PUT_ENTRY,
    /** LOCK: delete the library original. If refused the engine rolls the vault copy back and the item stays PENDING. */
    DELETE_SOURCE,
    /** UNLOCK: delete the vault file, its index entry and its caches. */
    DELETE_VAULT_COPY
}

data class RecoveryPlan(val next: ItemState, val reason: FailReason? = null, val actions: List<RecoveryAction> = emptyList())

/**
 * Pure decision table for resuming after a crash. The engine applies the plan, re-reads the disk and plans again
 * until the item is PENDING or terminal, so after recovery no partial file is left behind.
 * Safety rule beyond the basic table: the library original / vault copy is only deleted when the other copy is
 * confirmed complete.
 */
object RecoveryPlanner {
    fun plan(i: RecoveryInput): RecoveryPlan = when {
        i.rename && (i.state == ItemState.COPYING || i.state == ItemState.COPIED) -> planRename(i)
        i.kind == TransferKind.LOCK -> planLock(i)
        else -> planUnlock(i)
    }

    private fun keep(i: RecoveryInput) = RecoveryPlan(i.state)

    /**
     * A rename is atomic, so the file is at exactly one of src (not yet renamed) and final (renamed). Nothing is ever
     * deleted: with both present the final is not provably ours, so it is left alone.
     * LOCK: renamed -> DONE with the entry written idempotently. UNLOCK: renamed -> DONE with the vault entry dropped.
     */
    private fun planRename(i: RecoveryInput): RecoveryPlan = when {
        // A file at the shared target is never left without an index entry, whatever the source says
        i.kind == TransferKind.LOCK && i.finalExists ->
            RecoveryPlan(ItemState.DONE, actions = listOf(RecoveryAction.PUT_ENTRY))
        i.finalExists && !i.srcExists -> RecoveryPlan(
            ItemState.DONE,
            actions = listOf(if (i.kind == TransferKind.LOCK) RecoveryAction.PUT_ENTRY else RecoveryAction.DELETE_VAULT_COPY)
        )
        i.srcExists -> RecoveryPlan(
            ItemState.PENDING,
            actions = if (i.kind == TransferKind.LOCK && i.inIndex) listOf(RecoveryAction.REMOVE_ENTRY) else emptyList()
        )
        else -> RecoveryPlan(ItemState.FAILED, FailReason.SOURCE_GONE)
    }

    private fun planLock(i: RecoveryInput): RecoveryPlan {
        val sizeOk = i.finalExists && i.finalSize == i.expectedSize
        return when (i.state) {
            ItemState.COPYING -> when {
                i.finalExists && i.inIndex && sizeOk -> RecoveryPlan(ItemState.COPIED, actions = deletePart(i))
                i.finalExists && !i.inIndex && i.srcExists ->
                    RecoveryPlan(ItemState.PENDING, actions = listOf(RecoveryAction.DELETE_FINAL, RecoveryAction.DELETE_PART))
                i.finalExists && !i.srcExists && sizeOk ->
                    RecoveryPlan(ItemState.DONE, actions = deletePart(i) + RecoveryAction.PUT_ENTRY)
                i.srcExists -> RecoveryPlan(
                    ItemState.PENDING,
                    actions = listOfNotNull(
                        RecoveryAction.DELETE_PART,
                        RecoveryAction.DELETE_FINAL.takeIf { i.finalExists },
                        RecoveryAction.REMOVE_ENTRY.takeIf { i.inIndex }
                    )
                )
                else -> RecoveryPlan(ItemState.FAILED, FailReason.SOURCE_GONE, listOf(RecoveryAction.DELETE_PART))
            }
            ItemState.COPIED -> {
                val intact = sizeOk && i.inIndex
                when {
                    intact && i.srcExists -> RecoveryPlan(ItemState.DONE, actions = listOf(RecoveryAction.DELETE_SOURCE))
                    intact -> RecoveryPlan(ItemState.DONE)
                    i.srcExists -> RecoveryPlan(
                        ItemState.PENDING,
                        actions = listOfNotNull(
                            RecoveryAction.DELETE_PART,
                            RecoveryAction.DELETE_FINAL.takeIf { i.finalExists },
                            RecoveryAction.REMOVE_ENTRY.takeIf { i.inIndex }
                        )
                    )
                    sizeOk -> RecoveryPlan(ItemState.DONE, actions = listOf(RecoveryAction.PUT_ENTRY))
                    else -> RecoveryPlan(ItemState.FAILED, FailReason.SOURCE_GONE)
                }
            }
            else -> keep(i)
        }
    }

    private fun planUnlock(i: RecoveryInput): RecoveryPlan {
        val sizeOk = i.finalExists && i.finalSize == i.expectedSize
        return when (i.state) {
            ItemState.COPYING -> when {
                !i.srcExists ->
                    if (sizeOk) RecoveryPlan(ItemState.DONE, actions = deletePart(i) + RecoveryAction.DELETE_VAULT_COPY)
                    else RecoveryPlan(ItemState.FAILED, FailReason.SOURCE_GONE, deletePart(i))
                i.finalExists && !i.partExists && i.finalSize == i.srcSize -> RecoveryPlan(ItemState.COPIED)
                else -> RecoveryPlan(
                    ItemState.PENDING,
                    actions = listOfNotNull(RecoveryAction.DELETE_PART, RecoveryAction.DELETE_FINAL.takeIf { i.finalExists })
                )
            }
            ItemState.COPIED -> when {
                sizeOk -> RecoveryPlan(ItemState.DONE, actions = listOf(RecoveryAction.DELETE_VAULT_COPY))
                i.srcExists -> RecoveryPlan(
                    ItemState.PENDING,
                    actions = listOfNotNull(RecoveryAction.DELETE_PART, RecoveryAction.DELETE_FINAL.takeIf { i.finalExists })
                )
                else -> RecoveryPlan(ItemState.FAILED, FailReason.SOURCE_GONE)
            }
            else -> keep(i)
        }
    }

    private fun deletePart(i: RecoveryInput): List<RecoveryAction> =
        if (i.partExists) listOf(RecoveryAction.DELETE_PART) else emptyList()
}
