package com.player1.app.vault

/** User-facing transfer wording. Generic on purpose: never a file name or path (notifications show on the lock screen). */
object TransferText {
    fun percent(bytesDone: Long, bytesTotal: Long): Int =
        if (bytesTotal <= 0L) 0 else ((bytesDone.coerceIn(0L, bytesTotal) * 100L) / bytesTotal).toInt()

    /** "3 of 12 · 41%" */
    fun progress(index: Int, total: Int, bytesDone: Long, bytesTotal: Long): String =
        "$index of $total · ${percent(bytesDone, bytesTotal)}%"

    fun title(kind: TransferKind): String = if (kind == TransferKind.LOCK) "Moving to vault" else "Restoring"

    /** "Moving to vault · 3 of 12 · 41%" */
    fun notificationLine(r: VaultTransferState.Running): String =
        "${title(r.kind)} · ${progress(r.index, r.total, r.bytesDone, r.bytesTotal)}"

    fun reasonText(reason: FailReason): String = when (reason) {
        FailReason.NO_SPACE -> "not enough space"
        FailReason.SOURCE_GONE -> "file missing"
        FailReason.IO -> "read or write error"
        FailReason.VERIFY -> "copy could not be verified"
        FailReason.PERMISSION -> "permission denied"
    }

    /** "2 failed (not enough space)"; null when nothing failed: success is never announced. */
    fun failureSummary(f: VaultTransferState.Finished): String? {
        if (f.failed == 0) return null
        val why = f.reasons.entries.sortedByDescending { it.value }.joinToString(", ") { reasonText(it.key) }
        return "${f.failed} failed ($why)"
    }
}
