package com.player1.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeDecisionTest {
    private val duration = 600_000L

    @Test fun resumeContinuesFromTheSavedPosition() {
        assertEquals(ResumeDecision.START_AT_SAVED, decideResume(ResumeMode.RESUME, 120_000L, duration))
    }

    @Test fun startOverIgnoresTheSavedPosition() {
        assertEquals(ResumeDecision.START_AT_ZERO, decideResume(ResumeMode.START_OVER, 120_000L, duration))
    }

    @Test fun askOffersTheSavedPosition() {
        assertEquals(ResumeDecision.ASK, decideResume(ResumeMode.ASK, 120_000L, duration))
    }

    @Test fun askWithNobodyToAnswerContinuesFromTheSavedPosition() {
        assertEquals(ResumeDecision.START_AT_SAVED, decideResume(ResumeMode.ASK, 120_000L, duration, canAsk = false))
    }

    @Test fun noSavedPositionStartsAtZeroInEveryMode() {
        ResumeMode.entries.forEach { assertEquals(ResumeDecision.START_AT_ZERO, decideResume(it, null, duration)) }
    }

    @Test fun aPositionAtOrBelowTheStartThresholdIsIgnored() {
        ResumeMode.entries.forEach {
            assertEquals(ResumeDecision.START_AT_ZERO, decideResume(it, RESUME_THRESHOLD_MS, duration))
            assertEquals(ResumeDecision.START_AT_ZERO, decideResume(it, 0L, duration))
        }
    }

    @Test fun justPastTheStartThresholdCounts() {
        assertEquals(ResumeDecision.ASK, decideResume(ResumeMode.ASK, RESUME_THRESHOLD_MS + 1, duration))
    }

    @Test fun aNearlyFinishedVideoStartsAtZeroInEveryMode() {
        ResumeMode.entries.forEach {
            // within the threshold of the end
            assertEquals(ResumeDecision.START_AT_ZERO, decideResume(it, duration - 2_000L, duration))
            // past the watched fraction
            assertEquals(ResumeDecision.START_AT_ZERO, decideResume(it, (duration * 0.96).toLong(), duration))
        }
    }

    @Test fun justBeforeTheWatchedFractionStillCounts() {
        assertEquals(ResumeDecision.START_AT_SAVED, decideResume(ResumeMode.RESUME, (duration * 0.9).toLong(), duration))
    }

    @Test fun unknownDurationOnlyUsesTheStartThreshold() {
        assertEquals(ResumeDecision.START_AT_SAVED, decideResume(ResumeMode.RESUME, 500_000L, 0L))
        assertEquals(ResumeDecision.ASK, decideResume(ResumeMode.ASK, 500_000L, -1L))
    }

    @Test fun migrationFromTheOldBooleanSetting() {
        assertEquals(ResumeMode.RESUME, parseResumeMode(true))
        assertEquals(ResumeMode.START_OVER, parseResumeMode(false))
        assertEquals(ResumeMode.RESUME, parseResumeMode("true"))
        assertEquals(ResumeMode.START_OVER, parseResumeMode("false"))
    }

    @Test fun migrationFromTheOldEnumNames() {
        assertEquals(ResumeMode.RESUME, parseResumeMode("ALWAYS_RESUME"))
        assertEquals(ResumeMode.START_OVER, parseResumeMode("ALWAYS_FROM_BEGINNING"))
        assertEquals(ResumeMode.ASK, parseResumeMode("ALWAYS_ASK"))
    }

    @Test fun newNamesRoundTrip() {
        ResumeMode.entries.forEach { assertEquals(it, parseResumeMode(it.name)) }
    }

    @Test fun missingOrUnreadableValuesFallBackToAsk() {
        assertEquals(ResumeMode.ASK, parseResumeMode(null))
        assertEquals(ResumeMode.ASK, parseResumeMode("garbage"))
        assertEquals(ResumeMode.ASK, parseResumeMode(42))
    }

    @Test fun selectorOrderAndLabels() {
        assertEquals(listOf("Resume", "Start over", "Always ask"), ResumeMode.entries.map { it.displayName })
    }
}
