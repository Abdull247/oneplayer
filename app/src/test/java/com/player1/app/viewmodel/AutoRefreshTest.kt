package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoRefreshTest {
    @Test fun runsWhenIdleAndStale() {
        assertEquals(AutoRefreshDecision.RUN, decideAutoRefresh(true, busy = false, msSinceLastScan = 60_000L))
        assertEquals(AutoRefreshDecision.RUN, decideAutoRefresh(true, busy = false, msSinceLastScan = Long.MAX_VALUE))
    }

    @Test fun skipsWithoutAccess() {
        assertEquals(AutoRefreshDecision.SKIP, decideAutoRefresh(false, busy = false, msSinceLastScan = 60_000L))
    }

    @Test fun waitsWhileBusy() {
        assertEquals(AutoRefreshDecision.WAIT, decideAutoRefresh(true, busy = true, msSinceLastScan = 60_000L))
    }

    @Test fun skipsRightAfterAScan() {
        assertEquals(AutoRefreshDecision.SKIP, decideAutoRefresh(true, busy = false, msSinceLastScan = 500L))
        assertEquals(AutoRefreshDecision.RUN, decideAutoRefresh(true, busy = false, msSinceLastScan = AUTO_REFRESH_MIN_GAP_MS))
    }
}
