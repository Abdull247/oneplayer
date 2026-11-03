package com.player1.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeModeAfterAnswerTest {
    @Test fun unticked_keepsTheCurrentModeForEitherChoice() {
        ResumeMode.entries.forEach { mode ->
            assertEquals(mode, resumeModeAfterAnswer(false, resume = true, current = mode))
            assertEquals(mode, resumeModeAfterAnswer(false, resume = false, current = mode))
        }
    }

    @Test fun tickedResume_becomesResume() {
        ResumeMode.entries.forEach { assertEquals(ResumeMode.RESUME, resumeModeAfterAnswer(true, resume = true, current = it)) }
    }

    @Test fun tickedStartOver_becomesStartOver() {
        ResumeMode.entries.forEach { assertEquals(ResumeMode.START_OVER, resumeModeAfterAnswer(true, resume = false, current = it)) }
    }
}
