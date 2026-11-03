package com.player1.app.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class TransferTextTest {
    @Test
    fun progressLineIsGenericAndShowsCountAndPercent() {
        val r = VaultTransferState.Running(TransferKind.LOCK, 3, 12, 410, 1000)
        assertEquals("Moving to vault · 3 of 12 · 41%", TransferText.notificationLine(r))
        assertEquals("Restoring · 1 of 2 · 0%", TransferText.notificationLine(VaultTransferState.Running(TransferKind.UNLOCK, 1, 2, 0, 0)))
    }

    @Test
    fun percentIsClamped() {
        assertEquals(100, TransferText.percent(2_000, 1_000))
        assertEquals(0, TransferText.percent(-5, 1_000))
        assertEquals(50, TransferText.percent(2_500_000_000L, 5_000_000_000L))
    }

    @Test
    fun failureSummaryNamesCountsAndReasonsButNoFiles() {
        val f = VaultTransferState.Finished(10, 2, mapOf(FailReason.NO_SPACE to 2), listOf("1", "2"))
        assertEquals("2 failed (not enough space)", TransferText.failureSummary(f))
        assertFalse(TransferText.failureSummary(f)!!.contains("/"))
    }

    @Test
    fun successIsNeverAnnounced() {
        assertNull(TransferText.failureSummary(VaultTransferState.Finished(3, 0, emptyMap(), emptyList())))
        assertNull(TransferText.failureSummary(VaultTransferState.Finished(0, 0, emptyMap(), emptyList(), TransferKind.UNLOCK)))
    }
}
