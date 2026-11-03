package com.player1.app.ui.screens.player

import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.player1.app.playback.LatestValueWriter
import com.player1.app.playback.maxVolumeLevel
import com.player1.app.playback.splitVolumeLevel
import com.player1.app.playback.stepVolumeLevel
import com.player1.app.playback.streamWriteNeeded
import com.player1.app.playback.volumeLevelOf
import com.player1.app.playback.volumePercentOf
import com.player1.app.ui.icons.P1Icons

/**
 * Volume as one level (0..1 = stream, 1..1.5 = stream maximum plus boost), shared by the swipe gesture and the
 * hardware keys. The stream is always set with flags 0, so the system volume panel never shows; the pill is the
 * only feedback. Boost is applied through [setBoost] (PlayerController's LoudnessEnhancer).
 *
 * The stream index is cached: a swipe move costs no binder call unless the integer step changes, and then the write
 * goes to a background thread (latest value wins). [onOwnWrite] tells the player when this app wrote the stream, so the
 * echo of it is not mistaken for an outside change.
 */
internal class VolumeControl(
    private val audio: AudioManager,
    private val boostEnabled: () -> Boolean,
    private val boostPercent: () -> Int,
    private val setBoost: (Int) -> Unit,
    private val onOwnWrite: () -> Unit = {}
) {
    private val maxStream = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private var known = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    private var writtenAtMs = 0L
    private val writer = LatestValueWriter(LatestValueWriter.audioExecutor) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
        } catch (e: SecurityException) {
            Log.w("VolumeControl", "Stream volume not allowed", e)
        }
    }

    /** Re-reads the stream unless a write of ours is in flight or just done (the system may not have caught up yet). */
    private fun refresh() {
        if (writer.hasPending() || SystemClock.elapsedRealtime() - writtenAtMs < 500L) return
        known = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    fun level(): Float {
        refresh()
        return volumeLevelOf(known, maxStream, boostPercent(), boostEnabled())
    }

    /** Applies [level] (clamped to what the setting allows) and returns the level actually set. */
    fun setLevel(level: Float): Float {
        val split = splitVolumeLevel(level, maxStream, boostEnabled())
        if (streamWriteNeeded(known, split.stream)) {
            known = split.stream
            writtenAtMs = SystemClock.elapsedRealtime()
            onOwnWrite()
            writer.submit(split.stream)
        }
        if (boostPercent() != split.boostPercent) setBoost(split.boostPercent)
        return volumeLevelOf(split.stream, maxStream, split.boostPercent, boostEnabled())
    }

    /** One hardware-key press; returns the new level. */
    fun step(up: Boolean): Float {
        refresh()
        val next = stepVolumeLevel(known, maxStream, boostPercent(), boostEnabled(), up)
        return setLevel(next)
    }

    /** Writes the pill only when what it shows changes (whole percent), not on every pointer move. */
    fun show(indicator: GestureIndicatorState, level: Float) {
        val top = maxVolumeLevel(boostEnabled())
        val pct = volumePercentOf(level)
        val icon = when {
            pct > 50 -> P1Icons.VolumeUp
            pct > 0 -> P1Icons.VolumeDown
            else -> P1Icons.VolumeOff
        }
        val text = "$pct%"
        if (indicator.text != text || indicator.icon !== icon || !indicator.showBar) {
            indicator.icon = icon
            indicator.text = text
            indicator.progress = pct / 100f / top
            indicator.boostStart = 1f / top
            indicator.showBar = true
        }
        indicator.visible = true
    }
}
