package com.player1.app.playback

import kotlin.math.roundToInt

/** Highest volume in percent when boost is on; 100 is the stream's own maximum. */
const val MAX_BOOST_PERCENT = 150

/** LoudnessEnhancer gain at [MAX_BOOST_PERCENT], in millibels (+9.5 dB). */
const val MAX_BOOST_GAIN_MB = 950

/** One hardware-key press inside the boost zone. */
private const val BOOST_KEY_STEP_PERCENT = 10

/** LoudnessEnhancer target gain (millibels) for a volume percent: 0 up to 100, then linear to +9.5 dB at 150. */
fun boostGainMillibels(percent: Int): Int {
    val over = (percent.coerceIn(100, MAX_BOOST_PERCENT) - 100)
    return over * MAX_BOOST_GAIN_MB / (MAX_BOOST_PERCENT - 100)
}

/** Top of the volume scale as a fraction of the stream maximum (1.5 with boost, else 1). */
fun maxVolumeLevel(boostEnabled: Boolean): Float = if (boostEnabled) MAX_BOOST_PERCENT / 100f else 1f

/** What the device is set to, as one level: 0..1 is the stream, 1..1.5 is stream maximum plus boost. */
fun volumeLevelOf(stream: Int, maxStream: Int, boostPercent: Int, boostEnabled: Boolean): Float {
    if (maxStream <= 0) return 0f
    return if (boostEnabled && stream >= maxStream && boostPercent > 100) {
        boostPercent.coerceAtMost(MAX_BOOST_PERCENT) / 100f
    } else {
        (stream.toFloat() / maxStream).coerceIn(0f, 1f)
    }
}

/** A volume level split into the stream step and boost percent to apply. */
data class VolumeSplit(val stream: Int, val boostPercent: Int)

/** Splits [level] (clamped to the allowed range): above 1 the stream stays at max and the rest is boost. */
fun splitVolumeLevel(level: Float, maxStream: Int, boostEnabled: Boolean): VolumeSplit {
    val l = level.coerceIn(0f, maxVolumeLevel(boostEnabled))
    return if (l > 1f) VolumeSplit(maxStream, (l * 100f).roundToInt().coerceIn(100, MAX_BOOST_PERCENT))
    else VolumeSplit((l * maxStream).roundToInt().coerceIn(0, maxStream), 100)
}

/** The level one hardware-key press away: a stream step up to the maximum, then 10% boost steps. Boost is reduced first on the way down. */
fun stepVolumeLevel(stream: Int, maxStream: Int, boostPercent: Int, boostEnabled: Boolean, up: Boolean): Float {
    if (maxStream <= 0) return 0f
    val boost = if (boostEnabled && stream >= maxStream) boostPercent.coerceIn(100, MAX_BOOST_PERCENT) else 100
    return if (up) {
        when {
            stream < maxStream -> (stream + 1).toFloat() / maxStream
            boostEnabled -> (boost + BOOST_KEY_STEP_PERCENT).coerceAtMost(MAX_BOOST_PERCENT) / 100f
            else -> 1f
        }
    } else {
        if (boost > 100) (boost - BOOST_KEY_STEP_PERCENT).coerceAtLeast(100) / 100f
        else (stream - 1).coerceAtLeast(0).toFloat() / maxStream
    }
}

/** The percent the pill shows for [level]; the pill is only rewritten when this changes. */
fun volumePercentOf(level: Float): Int = (level * 100f).roundToInt()

/** True when the stream has to be written: only a changed integer step is worth a binder call. */
fun streamWriteNeeded(known: Int, target: Int): Boolean = known != target

/** Reports from the player that arrive within this long of our own stream write are treated as its echo. */
const val OWN_VOLUME_ECHO_MS = 600L

/**
 * A stream-volume report (from the player) that should drop the boost: the stream sits below its maximum while a boost
 * is on, and the report is not the echo of a write this app just made ([msSinceOwnWrite]). Our own writes already keep
 * the boost consistent; their echoes arrive late and may show an earlier step.
 */
fun externalVolumeDropsBoost(volume: Int, maxVolume: Int, boostPercent: Int, msSinceOwnWrite: Long): Boolean =
    boostPercent > 100 && volume < maxVolume && msSinceOwnWrite > OWN_VOLUME_ECHO_MS
