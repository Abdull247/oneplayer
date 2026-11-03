package com.player1.app.vault

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VaultTransferState {
    data object Idle : VaultTransferState

    /** [index] is the 1-based item being moved; the byte counters cover the whole operation. */
    data class Running(
        val kind: TransferKind,
        val index: Int,
        val total: Int,
        val bytesDone: Long,
        val bytesTotal: Long
    ) : VaultTransferState

    /** [failedIds] are UI video ids: MediaStore ids for LOCK, "vault-<uuid>" ids for UNLOCK. */
    data class Finished(
        val ok: Int,
        val failed: Int,
        val reasons: Map<FailReason, Int>,
        val failedIds: List<String>,
        val kind: TransferKind = TransferKind.LOCK
    ) : VaultTransferState

    /** A journal with unfinished items was found (after a crash, or the user left mid-transfer). */
    /** [seq] differs on every re-publication so the UI shows its Resume offer again after a refusal. */
    data class Recoverable(val kind: TransferKind, val remaining: Int, val seq: Int = 0) : VaultTransferState
}

/** App-scoped holder of the current vault transfer state, shared by the engine, the ViewModel and (later) the service. */
class VaultTransfers {
    private val _state = MutableStateFlow<VaultTransferState>(VaultTransferState.Idle)
    val state: StateFlow<VaultTransferState> = _state.asStateFlow()

    fun set(newState: VaultTransferState) {
        _state.value = newState
    }

    /** Dismisses a Finished or Recoverable state once the UI has handled it; a running transfer is left alone. */
    fun acknowledge() {
        if (_state.value !is VaultTransferState.Running) _state.value = VaultTransferState.Idle
    }
}
