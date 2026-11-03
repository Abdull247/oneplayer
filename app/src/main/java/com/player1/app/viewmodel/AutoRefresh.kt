package com.player1.app.viewmodel

/** Quiet period after an app resume or a MediaStore change before the automatic rescan runs. */
const val AUTO_REFRESH_DEBOUNCE_MS = 1000L

/** Not worth another scan when one finished this recently (cold start already scans). */
const val AUTO_REFRESH_MIN_GAP_MS = 3000L

/** How often a busy library (scan or transfer running) is re-checked before giving up on the request. */
const val AUTO_REFRESH_MAX_BUSY_CHECKS = 60

enum class AutoRefreshDecision { RUN, WAIT, SKIP }

/**
 * Decides an automatic (resume / MediaStore change) rescan. Never while a scan or transfer runs (WAIT: the
 * request is retried, a transfer ends with its own rescan); never without media access or right after a scan.
 */
fun decideAutoRefresh(accessGranted: Boolean, busy: Boolean, msSinceLastScan: Long): AutoRefreshDecision = when {
    !accessGranted -> AutoRefreshDecision.SKIP
    busy -> AutoRefreshDecision.WAIT
    msSinceLastScan in 0 until AUTO_REFRESH_MIN_GAP_MS -> AutoRefreshDecision.SKIP
    else -> AutoRefreshDecision.RUN
}
