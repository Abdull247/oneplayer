package com.player1.app.ui.components

import com.player1.app.ui.icons.P1Logo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandIntroTimelineTest {
    private val tl = BrandIntroTimeline

    @Test fun totalIsAboutTwoPointFourSeconds() {
        assertTrue(tl.TotalMs in 2300..2800)
        // without the background phase (splash and theme backgrounds equal) the lockup part is still about 1.5 s
        assertTrue(tl.LandStartMs - tl.startMs(false) in 1400..1600)
        // the shrink-and-land part is 600-850 ms
        assertTrue(tl.TotalMs - tl.LandStartMs in 600..850)
        assertEquals(0, tl.startMs(true))
    }

    @Test fun backgroundSettlesBeforeTheLogoAppears() {
        assertEquals(0f, tl.background(0f), 0f)
        assertEquals(1f, tl.background(tl.BgMs.toFloat()), 0f)
        assertEquals(0f, tl.markAlpha(0f), 0f)
        assertEquals(0f, tl.markAlpha(tl.BgMs.toFloat()), 0f)
        assertEquals(1f, tl.markAlpha(tl.HoldMs.toFloat()), 0f)
        assertEquals(tl.MarkStartScale, tl.markScale(0f), 0f)
        assertEquals(1f, tl.markScale(tl.HoldMs.toFloat()), 1e-6f)
        // letters and stem wait for the mark
        assertEquals(0f, tl.letters(tl.HoldMs.toFloat()), 1e-6f)
        assertTrue(tl.LettersStartMs >= tl.MarkInStartMs + tl.MarkInMs)
        // a small overshoot at most
        var peak = 0f
        for (ms in 0..tl.HoldMs step 5) peak = maxOf(peak, tl.markScale(ms.toFloat()))
        assertTrue(peak in 1f..1.03f)
    }

    @Test fun nothingMovesDuringTheSplashHold() {
        assertEquals(0f, tl.letters(0f), 1e-6f)
        assertEquals(0f, tl.letters(tl.HoldMs.toFloat()), 1e-6f)
        assertEquals(0f, tl.stem(tl.StemStartMs.toFloat()), 0f)
        assertEquals(0f, tl.camera(0f), 0f)
        assertEquals(1f, tl.backgroundAlpha(0f), 0f)
    }

    @Test fun everythingArrivesBeforeTheLanding() {
        val t = tl.LandStartMs.toFloat()
        assertEquals(1f, tl.letters(t), 1e-6f)
        assertEquals(1f, tl.stem(t), 0f)
        assertEquals(1f, tl.camera(t), 0f)
        assertEquals(1f, tl.backgroundAlpha(t), 0f)
        assertTrue(tl.LandStartMs - (tl.StemStartMs + tl.StemMs) >= 300)
    }

    @Test fun landingPhasesAreOrderedAndEndTheIntro() {
        assertTrue(tl.TravelStartMs in tl.LandStartMs..tl.RevealStartMs)
        assertEquals(tl.RevealStartMs, tl.TravelStartMs + tl.TravelMs)
        assertEquals(tl.TotalMs, tl.RevealStartMs + tl.RevealMs)
        // letters and stem are back in the mark before the mark is half way
        assertTrue(tl.LandStartMs + tl.RetractLettersMs <= tl.TravelStartMs + tl.TravelMs / 2)
        assertTrue(tl.LandStartMs + tl.RetractStemMs <= tl.TravelStartMs + tl.TravelMs / 2)
        // the background is gone before the mark lands; the real button is fully shown at the end
        assertEquals(0f, tl.backgroundAlpha(tl.TotalMs.toFloat()), 0f)
        assertTrue(tl.BgFadeStartMs + tl.BgFadeMs <= tl.RevealStartMs)
        assertEquals(0f, tl.reveal(tl.RevealStartMs.toFloat()), 0f)
        assertEquals(1f, tl.reveal(tl.TotalMs.toFloat()), 0f)
    }

    @Test fun lettersAndStemRetractToNothing() {
        val end = (tl.LandStartMs + maxOf(tl.RetractLettersMs, tl.RetractStemMs)).toFloat()
        assertEquals(0f, tl.letters(end), 1e-6f)
        assertEquals(0f, tl.stem(end), 1e-6f)
        var last = 2f
        for (ms in tl.LandStartMs..tl.TotalMs step 10) {
            val v = tl.letters(ms.toFloat())
            assertTrue(v <= last)
            last = v
        }
        // the clip at the mark edge is back while they retract
        assertTrue(!tl.lettersOut(tl.LandStartMs.toFloat() + 1f))
    }

    @Test fun flightEndsExactlyOnTheButton() {
        val to = LandingBounds(centreX = 100f, centreY = 900f, markSize = 32f, circleRadius = 32f)
        val start = tl.landingFrame(tl.TravelStartMs.toFloat(), 500f, 300f, 0.5f, 125f, to, 1f)
        assertEquals(500f, start.centreX, 1e-3f)
        assertEquals(300f, start.centreY, 1e-3f)
        assertEquals(0.5f, start.unit, 1e-6f)
        assertEquals(125f, start.radius, 1e-3f)
        assertEquals(1f, start.circleAlpha, 0f)
        val end = tl.landingFrame(tl.TotalMs.toFloat(), 500f, 300f, 0.5f, 125f, to, 1f)
        assertEquals(100f, end.centreX, 1e-3f)
        assertEquals(900f, end.centreY, 1e-3f)
        assertEquals(32f / P1Logo.VIEWPORT, end.unit, 1e-6f)
        assertEquals(32f, end.radius, 1e-3f)
        assertEquals(0f, end.circleAlpha, 0f)
        var last = Float.MAX_VALUE
        for (ms in tl.TravelStartMs..tl.TotalMs step 10) {
            val u = tl.landingFrame(ms.toFloat(), 500f, 300f, 0.5f, 125f, to, 1f).unit
            assertTrue(u <= last + 1e-6f)
            last = u
        }
    }

    @Test fun flightFollowsAnArcNotALine() {
        val mid = tl.arc(500f, 300f, 100f, 900f, 0.5f)
        // the straight line would pass through (300, 600)
        val off = kotlin.math.hypot(mid.first - 300f, mid.second - 600f)
        assertTrue(off > 0.05f * kotlin.math.hypot(400f, 600f))
        val a = tl.arc(500f, 300f, 100f, 900f, 0f)
        val b = tl.arc(500f, 300f, 100f, 900f, 1f)
        assertEquals(500f, a.first, 1e-3f)
        assertEquals(300f, a.second, 1e-3f)
        assertEquals(100f, b.first, 1e-3f)
        assertEquals(900f, b.second, 1e-3f)
    }

    @Test fun railLandingDropsTheCircleOnTheWay() {
        val to = LandingBounds(46f, 100f, 48f, null)
        val end = tl.landingFrame(tl.TotalMs.toFloat(), 500f, 300f, 0.4f, 100f, to, 0.38f)
        assertEquals(0f, end.circleAlpha, 0f)
        assertEquals(48f / P1Logo.VIEWPORT, end.unit, 1e-6f)
        val early = tl.landingFrame(tl.TravelStartMs.toFloat() + 1f, 500f, 300f, 0.4f, 100f, to, 1f)
        assertTrue(early.circleAlpha > 0.99f)
    }

    @Test fun handOverFadesTheMarkToTheButtonsOwnAlpha() {
        // enabled button: the mark stays opaque, the real one fades in beneath it
        assertEquals(1f, tl.glyphAlpha(0.5f, 1f), 0f)
        // dimmed button (0.38): the combined opacity 1 - (1 - a)(1 - 0.38 r) goes linearly from 1 to 0.38, the mark itself ends at 0
        assertEquals(1f, tl.glyphAlpha(0f, 0.38f), 1e-6f)
        assertEquals(0f, tl.glyphAlpha(1f, 0.38f), 1e-6f)
        for (r in listOf(0.25f, 0.5f, 0.75f)) {
            val a = tl.glyphAlpha(r, 0.38f)
            val total = 1f - (1f - a) * (1f - 0.38f * r)
            assertEquals(1f - r * (1f - 0.38f), total, 1e-5f)
        }
    }

    @Test fun stemGrowsThenRetracts() {
        var last = -1f
        for (ms in 0..tl.LandStartMs step 20) {
            val v = tl.stem(ms.toFloat())
            assertTrue(v >= last)
            last = v
        }
        for (ms in tl.LandStartMs..tl.TotalMs step 20) {
            val v = tl.stem(ms.toFloat())
            assertTrue(v <= last)
            last = v
        }
    }

    @Test fun lettersOvershootOnlyALittle() {
        var peak = 0f
        for (ms in 0..tl.TotalMs step 10) peak = maxOf(peak, tl.letters(ms.toFloat()))
        assertTrue(peak in 1f..1.05f)
    }

    @Test fun cameraNeverOvershoots() {
        for (ms in 0..tl.TotalMs step 10) assertTrue(tl.camera(ms.toFloat()) in 0f..1f)
    }

    @Test fun stemRunsFromThePoleEndToTheLockupStem() {
        assertEquals(P1Logo.STEM_START_Y, tl.stemEndY(0f), 0f)
        assertEquals(P1Logo.STEM_END_Y, tl.stemEndY(1f), 0f)
        assertTrue(tl.stemEndY(0.5f) > P1Logo.STEM_START_Y && tl.stemEndY(0.5f) < P1Logo.STEM_END_Y)
        // the pole of the mark ends where the stem starts (play frame 324.631 plus the wordmark shift)
        assertEquals(324.631f + P1Logo.WORD_DY, P1Logo.STEM_START_Y, 0.001f)
    }

    @Test fun startScaleMatchesTheSplashIcon() {
        // 192 dp circle and the mark at CIRCLE_MARK_SCALE of a 420 frame
        assertEquals(0.8027f * 192f / 420f, tl.startUnit(), 0.0001f)
    }

    @Test fun narrowWindowsShrinkTheLockup() {
        assertEquals(tl.MaxUnit, tl.lockupUnit(1200f), 0f)
        val phone = tl.lockupUnit(360f)
        assertTrue(phone < tl.MaxUnit)
        assertTrue(phone * P1Logo.WORDMARK_WIDTH <= 360f)
    }

    @Test fun markStartsAtTheCentreAndTheLockupEndsThere() {
        val u = 0.4f
        // camera 0: the mark's optical centre is at the window centre
        assertEquals(500f, tl.originX(0f, u, 500f) + u * P1Logo.MARK_CENTRE_X, 0.001f)
        assertEquals(300f, tl.originY(0f, u, 300f) + u * P1Logo.MARK_CENTRE_Y, 0.001f)
        // camera 1: the middle of the wordmark viewport is
        assertEquals(500f, tl.originX(1f, u, 500f) + u * (P1Logo.WORD_X0 + P1Logo.WORDMARK_WIDTH / 2f), 0.001f)
        assertEquals(300f, tl.originY(1f, u, 300f) + u * (P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT / 2f), 0.001f)
    }

    @Test fun lettersStartBehindTheMarkAndFinishInPlace() {
        // "one" ends ONE_GAP units left of the mark in the finished lockup, so it is clipped away at the mark edge until it moves
        assertTrue(P1Logo.MARK_LEFT > 0f && P1Logo.MARK_RIGHT > P1Logo.MARK_LEFT)
        assertEquals(1f, tl.letterScale(1f), 0f)
        assertEquals(tl.LetterStartScale, tl.letterScale(0f), 0f)
        assertEquals(0f, tl.letterAlpha(0f), 0f)
        assertEquals(1f, tl.letterAlpha(1f), 0f)
    }

    @Test fun lockupInkStaysInsideTheWindowAndCentred() {
        // (width dp, height dp, density): phone portrait/landscape, tablets at 1200x1920 and 1920x1200 px, a short split window
        val windows = listOf(
            Triple(360f, 800f, 3f), Triple(800f, 360f, 3f),
            Triple(1200f / 2f, 1920f / 2f, 2f), Triple(1920f / 2f, 1200f / 2f, 2f),
            Triple(1200f / 1.25f, 1920f / 1.25f, 1.25f), Triple(1920f / 1.25f, 1200f / 1.25f, 1.25f),
            Triple(1920f / 3f, 1200f / 3f, 3f), Triple(600f, 240f, 2f)
        )
        for ((wDp, hDp, d) in windows) {
            val unit = tl.lockupUnit(wDp, hDp) * d
            val b = tl.lockupInkBounds(unit, wDp * d, hDp * d)
            val msg = "window ${wDp}x${hDp} dp at $d"
            assertTrue("$msg left ${b[0]}", b[0] >= 0f)
            assertTrue("$msg top ${b[1]}", b[1] >= 0f)
            assertTrue("$msg right ${b[2]}", b[2] <= wDp * d)
            assertTrue("$msg bottom ${b[3]}", b[3] <= hDp * d)
            // the wordmark viewport (letters, descender, stem cap) is centred on the window
            val u = unit
            val oy = tl.originY(1f, u, hDp * d / 2f)
            val vTop = oy + P1Logo.WORD_Y0 * u
            val vBottom = vTop + P1Logo.WORDMARK_HEIGHT * u
            assertEquals(msg, hDp * d / 2f, (vTop + vBottom) / 2f, 0.01f)
            // ink of the stem cap and of the y descender lies inside the viewport
            assertTrue(msg, P1Logo.STEM_END_Y + P1Logo.STROKE / 2f <= P1Logo.WORD_Y0 + P1Logo.WORDMARK_HEIGHT)
        }
    }

    @Test fun lettersLoseTheirClipOnceOut() {
        assertTrue(!tl.lettersOut((tl.LettersStartMs + tl.LettersMs - 1).toFloat()))
        assertTrue(tl.lettersOut((tl.LettersStartMs + tl.LettersMs).toFloat()))
        assertTrue(tl.lettersOut(tl.LandStartMs - 1f))
        assertTrue(!tl.lettersOut(tl.LandStartMs.toFloat()))
        assertEquals(0f, 1f - tl.letters(tl.LettersStartMs + tl.LettersMs.toFloat()), 1e-6f)
    }
}
