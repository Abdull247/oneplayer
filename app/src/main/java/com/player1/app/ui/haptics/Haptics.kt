package com.player1.app.ui.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs

/** App-wide switch for haptics (Settings > Haptic feedback). The system touch-feedback setting does not apply: the vibrator is driven directly. */
val LocalHapticsEnabled = compositionLocalOf { true }

/** The distinct feels. */
enum class HapticKind { Tap, ToggleOn, ToggleOff, Tick, Confirm, Reject, LongPress }

/**
 * What to play for a [HapticKind]: a platform predefined effect id (API 29+, or null) and a fallback waveform
 * ([timings] in ms alternating off/on starting with off, [amplitudes] 0..255 per entry). Pure data, unit-tested.
 */
class HapticSpec(val predefined: Int?, val timings: List<Long>, val amplitudes: List<Int>)

object HapticPatterns {
    // VibrationEffect.EFFECT_* values, duplicated so this stays testable on the JVM
    const val EffectClick = 0
    const val EffectDoubleClick = 1
    const val EffectTick = 2
    const val EffectHeavyClick = 5

    fun spec(kind: HapticKind): HapticSpec = when (kind) {
        HapticKind.Tap -> HapticSpec(EffectClick, listOf(0, 14), listOf(0, 110))
        HapticKind.ToggleOn -> HapticSpec(EffectDoubleClick, listOf(0, 10, 35, 18), listOf(0, 110, 0, 210))
        HapticKind.ToggleOff -> HapticSpec(EffectTick, listOf(0, 10), listOf(0, 70))
        HapticKind.Tick -> HapticSpec(EffectTick, listOf(0, 6), listOf(0, 45))
        HapticKind.Confirm -> HapticSpec(EffectHeavyClick, listOf(0, 24), listOf(0, 200))
        HapticKind.Reject -> HapticSpec(null, listOf(0, 40, 55, 40), listOf(0, 255, 0, 255))
        HapticKind.LongPress -> HapticSpec(null, listOf(0, 38), listOf(0, 255))
    }

    /** Total on time (ms), used as a single pulse where amplitude control is missing (API < 26). */
    fun onTimeMs(spec: HapticSpec): Long =
        spec.timings.filterIndexed { i, _ -> spec.amplitudes[i] > 0 }.sum().coerceAtLeast(10L)
}

/** Short, distinct haptics for taps, toggles, slider steps and confirmations. All calls are no-ops while the setting is off. */
@Stable
class P1Haptics(
    private val feedback: HapticFeedback,
    private val vibrator: Vibrator?,
    private val enabled: Boolean
) {
    /** Buttons, menu items, chips, nav items. */
    fun tap() = perform(HapticKind.Tap)

    /** Switches and checkboxes: a different pulse for on and off. */
    fun toggle(on: Boolean) = perform(if (on) HapticKind.ToggleOn else HapticKind.ToggleOff)

    /** Slider steps and selection changes. Callers throttle with [TickGate]. */
    fun tick() = perform(HapticKind.Tick)

    fun confirm() = perform(HapticKind.Confirm)

    /** Wrong PIN and refused actions. */
    fun reject() = perform(HapticKind.Reject)

    /** Long-press, e.g. entering selection mode. */
    fun longPress() = perform(HapticKind.LongPress)

    private fun perform(kind: HapticKind) {
        if (!enabled) return
        val v = vibrator
        if (v != null && vibrate(v, HapticPatterns.spec(kind))) return
        feedback.performHapticFeedback(
            when (kind) {
                HapticKind.Tap -> HapticFeedbackType.ContextClick
                HapticKind.ToggleOn -> HapticFeedbackType.ToggleOn
                HapticKind.ToggleOff -> HapticFeedbackType.ToggleOff
                HapticKind.Tick -> HapticFeedbackType.SegmentTick
                HapticKind.Confirm -> HapticFeedbackType.Confirm
                HapticKind.Reject -> HapticFeedbackType.Reject
                HapticKind.LongPress -> HapticFeedbackType.LongPress
            }
        )
    }

    @Suppress("DEPRECATION")
    private fun vibrate(v: Vibrator, spec: HapticSpec): Boolean = try {
        if (!v.hasVibrator()) {
            false
        } else {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                v.vibrate(HapticPatterns.onTimeMs(spec))
            } else {
                val predefined = spec.predefined
                val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && predefined != null) {
                    VibrationEffect.createPredefined(predefined)
                } else {
                    VibrationEffect.createWaveform(spec.timings.toLongArray(), spec.amplitudes.toIntArray(), -1)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // USAGE_TOUCH is dropped when the system touch-feedback setting is off, so use the accessibility usage
                    v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY))
                } else {
                    v.vibrate(
                        effect,
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                }
            }
            true
        }
    } catch (_: RuntimeException) {
        false
    }
}

@Composable
fun rememberHaptics(): P1Haptics {
    val feedback = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    val context = LocalContext.current.applicationContext
    val vibrator = remember(context) { systemVibrator(context) }
    return remember(feedback, vibrator, enabled) { P1Haptics(feedback, vibrator, enabled) }
}

@Suppress("DEPRECATION")
private fun systemVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

/**
 * Decides whether a slider value change earns a tick: only when the value really changed, and at most one
 * tick per [minIntervalMs] so a fast continuous drag is a texture, not a buzz. Pure, time is passed in.
 */
class TickGate(private val minIntervalMs: Long = DefaultMinIntervalMs) {
    private var lastValue = Float.NaN
    private var lastTickAt = Long.MIN_VALUE

    fun accept(value: Float, nowMs: Long): Boolean {
        if (value == lastValue) return false
        lastValue = value
        if (lastTickAt != Long.MIN_VALUE && nowMs - lastTickAt < minIntervalMs) return false
        lastTickAt = nowMs
        return true
    }

    fun accept(value: Float): Boolean = accept(value, SystemClock.uptimeMillis())

    companion object {
        const val DefaultMinIntervalMs = 40L
    }
}

/**
 * Seek-bar scrubbing: one tick for every [stepMs] of media time travelled since the last tick (or since [begin]),
 * so dragging across a long video gives a few soft ticks rather than one per touch event.
 */
class MediaTimeTickGate(
    private val minStepMs: Long = DefaultStepMs,
    private val minIntervalMs: Long = DefaultMinIntervalMs
) {
    private var anchorMs: Long? = null
    private var lastTickAt = Long.MIN_VALUE

    fun begin(positionMs: Long) {
        anchorMs = positionMs
        lastTickAt = Long.MIN_VALUE
    }

    /** The step grows with [durationMs] (about 40 ticks across the whole bar) and ticks are at least [minIntervalMs] apart. */
    fun accept(positionMs: Long, durationMs: Long = 0L, nowMs: Long = SystemClock.uptimeMillis()): Boolean {
        val anchor = anchorMs
        if (anchor == null) {
            anchorMs = positionMs
            return false
        }
        val step = maxOf(minStepMs, durationMs / Divisions)
        if (abs(positionMs - anchor) < step) return false
        if (lastTickAt != Long.MIN_VALUE && nowMs - lastTickAt < minIntervalMs) return false
        anchorMs = positionMs
        lastTickAt = nowMs
        return true
    }

    fun end() {
        anchorMs = null
        lastTickAt = Long.MIN_VALUE
    }

    companion object {
        const val DefaultStepMs = 5_000L
        const val DefaultMinIntervalMs = 70L
        const val Divisions = 40L
    }
}
