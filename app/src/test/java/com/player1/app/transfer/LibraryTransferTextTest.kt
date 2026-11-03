package com.player1.app.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTransferTextTest {
    private fun outcome(
        op: FileOp = FileOp.MOVE, done: Int = 0, skipped: Int = 0, failed: Int = 0,
        reasons: Map<TransferFailure, Int> = emptyMap(), kept: Int = 0, cancelled: Boolean = false
    ) = TransferOutcome(op, done, skipped, failed, reasons, kept, cancelled, emptyList())

    @Test fun successIsOneWord() {
        assertEquals("Moved", LibraryTransferText.summary(outcome(done = 3)))
        assertEquals("Copied", LibraryTransferText.summary(outcome(FileOp.COPY, done = 1)))
    }

    @Test fun failuresSayWhy() {
        val r = mapOf(TransferFailure.NO_SPACE to 2)
        assertEquals("Copied 3, 2 failed (not enough space)", LibraryTransferText.summary(outcome(FileOp.COPY, done = 3, failed = 2, reasons = r)))
        assertEquals("2 failed (not enough space)", LibraryTransferText.summary(outcome(FileOp.COPY, failed = 2, reasons = r)))
    }

    @Test fun cancelAndNoOps() {
        assertEquals("Cancelled", LibraryTransferText.summary(outcome(cancelled = true)))
        assertEquals("Cancelled, Moved 2", LibraryTransferText.summary(outcome(done = 2, cancelled = true)))
        assertEquals("Already in that folder", LibraryTransferText.summary(outcome(skipped = 2)))
    }

    @Test fun keptOriginalsAreReported() {
        assertEquals("Copied, but 1 original could not be removed", LibraryTransferText.summary(outcome(done = 1, kept = 1)))
        assertEquals("Moved", LibraryTransferText.afterDelete(outcome(done = 2), 0))
        assertEquals("Copied, but 2 originals not removed", LibraryTransferText.afterDelete(outcome(done = 2), 2))
    }

    @Test fun progressAndTitles() {
        assertEquals("2 of 5 · 41%", LibraryTransferText.progress(2, 5, 41, 100))
        assertEquals("1 of 3 · 0%", LibraryTransferText.progress(0, 3, 0, 0))
        assertEquals("Copy 1 video to", LibraryTransferText.sheetTitle(FileOp.COPY, 1))
        assertEquals("Move 4 videos to", LibraryTransferText.sheetTitle(FileOp.MOVE, 4))
        assertEquals("Move here", LibraryTransferText.confirmLabel(FileOp.MOVE))
    }
}
