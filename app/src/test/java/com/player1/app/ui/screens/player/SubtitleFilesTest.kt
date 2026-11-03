package com.player1.app.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SubtitleFilesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val srt = listOf(
        "1",
        "00:00:01,000 --> 00:00:03,500",
        "Hello",
        "",
        "2",
        "00:01:00,250 --> 00:01:02,000",
        "World"
    )

    @Test
    fun shiftForwardMovesBothTimecodes() {
        val out = shiftSubtitleLines(srt, 1500L, isVtt = false)
        assertEquals("00:00:02,500 --> 00:00:05,000", out[1])
        assertEquals("00:01:01,750 --> 00:01:03,500", out[5])
    }

    @Test
    fun shiftBackwardMovesBothTimecodes() {
        val out = shiftSubtitleLines(srt, -500L, isVtt = false)
        assertEquals("00:00:00,500 --> 00:00:03,000", out[1])
    }

    @Test
    fun shiftClampsAtZero() {
        val out = shiftSubtitleLines(srt, -2000L, isVtt = false)
        assertEquals("00:00:00,000 --> 00:00:01,500", out[1])
    }

    @Test
    fun nonTimecodeLinesPassThrough() {
        val out = shiftSubtitleLines(srt, 1000L, isVtt = false)
        assertEquals(srt.size, out.size)
        for (i in listOf(0, 2, 3, 4, 6)) assertEquals(srt[i], out[i])
    }

    @Test
    fun zeroOffsetKeepsTimecodes() {
        assertEquals(srt, shiftSubtitleLines(srt, 0L, isVtt = false))
    }

    @Test
    fun vttUsesDotSeparatorAndShortTimecodes() {
        val vtt = listOf("WEBVTT", "", "00:01.000 --> 00:03.500", "Hi")
        val out = shiftSubtitleLines(vtt, 500L, isVtt = true)
        assertEquals("WEBVTT", out[0])
        assertEquals("00:00:01.500 --> 00:00:04.000", out[2])
        assertEquals("Hi", out[3])
    }

    @Test
    fun shiftFileRoundTripSrt() {
        val input = tmp.newFile("in.srt")
        input.writeText(srt.joinToString("\n"))
        val output = tmp.newFile("out.srt")
        shiftSubtitleTimestamps(input, output, 1000L)
        val lines = output.readLines()
        assertEquals("00:00:02,000 --> 00:00:04,500", lines[1])
        assertEquals("Hello", lines[2])
    }

    @Test
    fun shiftFileUsesVttSeparatorForVttExtension() {
        val input = tmp.newFile("in.vtt")
        input.writeText("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHi\n")
        val output = tmp.newFile("out.srt")
        shiftSubtitleTimestamps(input, output, 1000L)
        assertTrue(output.readLines().contains("00:00:02.000 --> 00:00:03.000"))
    }

    @Test
    fun missingInputWritesNothing() {
        val output = tmp.newFile("out.srt")
        shiftSubtitleTimestamps(File(tmp.root, "nope.srt"), output, 1000L)
        assertEquals(0L, output.length())
    }

    @Test
    fun parseTimecodeHandlesBothForms() {
        assertEquals(3_723_456L, parseTimecode("01:02:03,456"))
        assertEquals(3_723_456L, parseTimecode(" 01:02:03.456 "))
        assertEquals(62_500L, parseTimecode("01:02.500"))
        assertEquals(0L, parseTimecode("garbage"))
    }

    @Test
    fun formatTimecodeClampsNegativeAndPadsFields() {
        assertEquals("00:00:00,000", formatTimecode(-5L, isVtt = false))
        assertEquals("01:02:03,456", formatTimecode(3_723_456L, isVtt = false))
        assertEquals("01:02:03.456", formatTimecode(3_723_456L, isVtt = true))
    }

    @Test
    fun formatTimeMsUsesHoursOnlyWhenNeeded() {
        assertEquals("00:00", formatTimeMs(0L))
        assertEquals("00:00", formatTimeMs(-100L))
        assertEquals("01:05", formatTimeMs(65_000L))
        assertEquals("59:59", formatTimeMs(3_599_999L))
        assertEquals("1:00:00", formatTimeMs(3_600_000L))
        assertEquals("2:03:04", formatTimeMs(7_384_000L))
    }

    @Test
    fun vttCueSettingsAreKeptAndTimesShift() {
        val vtt = listOf(
            "WEBVTT",
            "",
            "00:01.000 --> 00:02.000 align:start position:10%",
            "Hi",
            "",
            "00:00:05.000 --> 00:00:06.000 line:0"
        )
        val out = shiftSubtitleLines(vtt, 500L, isVtt = true)
        assertEquals("00:00:01.500 --> 00:00:02.500 align:start position:10%", out[2])
        assertEquals("00:00:05.500 --> 00:00:06.500 line:0", out[5])
        assertEquals("Hi", out[3])
    }

    @Test
    fun unparseableArrowLinePassesThrough() {
        val lines = listOf("some --> text")
        assertEquals(lines, shiftSubtitleLines(lines, 500L, isVtt = false))
    }

    @Test
    fun formatSleepTimeIsMinutesAndSeconds() {
        assertEquals("00:00", formatSleepTime(0L))
        assertEquals("15:00", formatSleepTime(15 * 60 * 1000L))
        assertEquals("60:00", formatSleepTime(60 * 60 * 1000L))
    }
}
