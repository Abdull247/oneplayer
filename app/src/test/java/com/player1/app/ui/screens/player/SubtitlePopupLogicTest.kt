package com.player1.app.ui.screens.player

import com.player1.app.model.VideoSubtitleConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitlePopupLogicTest {
    @Test
    fun landscapePhoneGetsCappedRightPanel() {
        val s = subtitlePanelSpec(850f, 392f, positionFraction = 0.05f)
        assertEquals(340f, s.widthDp, 0f)
        assertEquals(PanelAnchor.CENTER_END, s.anchor)
        assertEquals(null, s.maxHeightDp)
    }

    @Test
    fun panelWidthStaysWithinThreeTwentyToThreeSixty() {
        assertEquals(360f, subtitlePanelSpec(1280f, 800f, 0.05f).widthDp, 0f)
        assertEquals(320f, subtitlePanelSpec(700f, 360f, 0.05f).widthDp, 0f)
        // Never wider than the window minus margins
        assertEquals(268f, subtitlePanelSpec(300f, 200f, 0.05f).widthDp, 0f)
    }

    @Test
    fun portraitPhoneAnchorsAwayFromTheSubtitleWithHalfHeight() {
        val bottomSubs = subtitlePanelSpec(392f, 800f, positionFraction = 0.05f)
        assertEquals(PanelAnchor.TOP_END, bottomSubs.anchor)
        assertEquals(400f, bottomSubs.maxHeightDp!!, 0f)
        assertEquals(360f, bottomSubs.widthDp, 0f)
        assertEquals(PanelAnchor.BOTTOM_END, subtitlePanelSpec(392f, 800f, positionFraction = 0.9f).anchor)
        assertEquals(328f, subtitlePanelSpec(360f, 780f, 0.05f).widthDp, 0f)
    }

    @Test
    fun portraitPanelFlipsAtTheMiddleOfTheVideo() {
        assertEquals(PanelAnchor.TOP_END, subtitlePanelSpec(392f, 800f, positionFraction = 0.5f).anchor)
        assertEquals(PanelAnchor.BOTTOM_END, subtitlePanelSpec(392f, 800f, positionFraction = 0.51f).anchor)
    }

    @Test
    fun portraitTabletUsesTheSideLikeLandscape() {
        val s = subtitlePanelSpec(800f, 1280f, positionFraction = 0.05f)
        assertEquals(PanelAnchor.CENTER_END, s.anchor)
        assertEquals(null, s.maxHeightDp)
    }

    @Test
    fun toggleAppendsUncheckedAndRemovesChecked() {
        assertEquals(listOf("a", "b"), toggleTrackId(listOf("a"), "b", wasChecked = false))
        assertEquals(listOf("a"), toggleTrackId(listOf("a", "b"), "b", wasChecked = true))
    }

    @Test
    fun sideLoadedIsAddedAndSelectedLast() {
        val base = VideoSubtitleConfig(selectedTrackIds = listOf("emb:0"))
        val c = withSideLoaded(base, "/x/a.srt")
        assertEquals(listOf("/x/a.srt"), c.addedPaths)
        assertEquals(listOf("emb:0", "custom:/x/a.srt"), c.selectedTrackIds)
    }

    @Test
    fun sideLoadedTwiceDoesNotDuplicateAndMovesToEnd() {
        val c = withSideLoaded(
            VideoSubtitleConfig(addedPaths = listOf("/x/a.srt"), selectedTrackIds = listOf("custom:/x/a.srt", "emb:1")),
            "/x/a.srt"
        )
        assertEquals(listOf("/x/a.srt"), c.addedPaths)
        assertEquals(listOf("emb:1", "custom:/x/a.srt"), c.selectedTrackIds)
    }

    @Test
    fun syncOffsetLabel() {
        assertEquals("0.0s", formatSyncOffset(0))
        assertEquals("+1.5s", formatSyncOffset(1500))
        assertEquals("-0.5s", formatSyncOffset(-500))
    }
}
