package com.player1.app.vault

enum class TransferEvent { BEGIN_COPY, COPY_VERIFIED, RENAMED, COMPLETE, ROLLBACK, FAIL, CANCEL }

/**
 * Item lifecycle. PENDING -> COPYING (journal written before the first byte) -> COPIED -> DONE.
 * A rename-based move (same volume) is one atomic step, COPYING -> DONE (RENAMED), with no COPIED stage.
 * COPYING -> PENDING is the rollback used by cancel and recovery. COPIED is never cancelled: it either completes,
 * is rolled back by recovery, or fails (a refused source delete). DONE, FAILED and CANCELLED are terminal.
 */
object TransferStateMachine {
    fun isTerminal(s: ItemState): Boolean = s == ItemState.DONE || s == ItemState.FAILED || s == ItemState.CANCELLED

    /** The state after [event], or null when the event is not allowed in [state]. */
    fun next(state: ItemState, event: TransferEvent): ItemState? = when (state) {
        ItemState.PENDING -> when (event) {
            TransferEvent.BEGIN_COPY -> ItemState.COPYING
            TransferEvent.FAIL -> ItemState.FAILED
            TransferEvent.CANCEL -> ItemState.CANCELLED
            else -> null
        }
        ItemState.COPYING -> when (event) {
            TransferEvent.COPY_VERIFIED -> ItemState.COPIED
            TransferEvent.RENAMED -> ItemState.DONE
            TransferEvent.ROLLBACK -> ItemState.PENDING
            TransferEvent.FAIL -> ItemState.FAILED
            else -> null
        }
        ItemState.COPIED -> when (event) {
            TransferEvent.COMPLETE -> ItemState.DONE
            TransferEvent.ROLLBACK -> ItemState.PENDING
            TransferEvent.FAIL -> ItemState.FAILED
            else -> null
        }
        ItemState.DONE, ItemState.FAILED, ItemState.CANCELLED -> null
    }

    fun require(state: ItemState, event: TransferEvent): ItemState =
        next(state, event) ?: throw IllegalStateException("$event not allowed in $state")
}
