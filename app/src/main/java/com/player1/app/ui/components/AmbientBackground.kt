package com.player1.app.ui.components

import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.core.content.ContextCompat
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import com.player1.app.ui.theme.IconContrast
import com.player1.app.ui.theme.ensureContrast
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** One drifting glow: Lissajous path (whole-number frequencies, so the loop closes) and size. */
internal data class AmbientBlob(
    val fx: Int,
    val fy: Int,
    val phaseX: Float,
    val phaseY: Float,
    val ampX: Float,
    val ampY: Float,
    val centerX: Float,
    val centerY: Float,
    /** Radius as a fraction of the shorter screen side. */
    val radius: Float
)

internal object AmbientSpec {
    /** One full cycle of the animation phase. The fastest axis (frequency 3) takes a third of this (12 s). */
    const val LoopMillis = 36_000
    /** Phase used when the background is static (animations off), chosen so the glows frame the screen nicely. */
    const val StaticPhase = 0.12f

    /** Two glows (primary, complement of primary); each axis swings 34% of the screen either side of its centre, so they cross and overlap. */
    val Blobs = listOf(
        AmbientBlob(fx = 3, fy = 2, phaseX = 0.00f, phaseY = 0.25f, ampX = 0.34f, ampY = 0.33f, centerX = 0.40f, centerY = 0.40f, radius = 0.85f),
        AmbientBlob(fx = 2, fy = 3, phaseX = 0.40f, phaseY = 0.70f, ampX = 0.34f, ampY = 0.34f, centerX = 0.60f, centerY = 0.60f, radius = 0.85f)
    )
}

/** Glow alphas (primary, complement) at the centre of each glow, tuned per mode: light needs the most, AMOLED the least. */
internal data class AmbientAlphas(val primary: Float, val tertiary: Float)

internal fun ambientAlphas(isDark: Boolean, amoled: Boolean): AmbientAlphas = when {
    amoled -> AmbientAlphas(primary = 0.17f, tertiary = 0.15f)
    isDark -> AmbientAlphas(primary = 0.26f, tertiary = 0.22f)
    // Light: a soft wash of a lightened colour, so the page reads near-white instead of muddy
    else -> AmbientAlphas(primary = 0.14f, tertiary = 0.12f)
}

/** Share a light-mode glow colour is blended toward white (the theme primary is contrast-darkened, which muddies a near-white page). */
internal const val LightGlowLighten = 0.35f

private fun lightenToward(c: Color, fraction: Float): Color =
    Color(c.red + (1f - c.red) * fraction, c.green + (1f - c.green) * fraction, c.blue + (1f - c.blue) * fraction, c.alpha)

/** Saturation below which a colour is treated as grey: rotating its hue would change nothing. */
private const val GreySaturation = 0.12f
/** Hue (degrees) of the second glow when the primary is grey, white or black. */
private const val FallbackHue = 205f

/**
 * Colour opposite [primary] on the hue wheel (HSL hue + 180), nudged by [ensureContrast] so it still shows against
 * [background]. Grey, white and black primaries have no hue, so they get a fixed soft blue instead.
 */
internal fun ambientComplement(primary: Color, background: Color): Color {
    val hsl = rgbToHsl(primary)
    val out = if (hsl[1] < GreySaturation || hsl[2] < 0.05f || hsl[2] > 0.95f) {
        floatArrayOf(FallbackHue, 0.55f, if (background.luminance() < 0.5f) 0.60f else 0.45f)
    } else {
        floatArrayOf((hsl[0] + 180f) % 360f, hsl[1], hsl[2])
    }
    return ensureContrast(hslToRgb(out[0], out[1], out[2]), background.copy(alpha = 1f), IconContrast)
}

/** [h] 0..360, [s] and [l] 0..1. Pure maths (android.graphics.ColorUtils needs the framework, which JVM tests lack). */
internal fun rgbToHsl(c: Color): FloatArray {
    val max = maxOf(c.red, c.green, c.blue)
    val min = minOf(c.red, c.green, c.blue)
    val l = (max + min) / 2f
    val d = max - min
    if (d < 1e-6f) return floatArrayOf(0f, 0f, l)
    val s = d / (1f - kotlin.math.abs(2f * l - 1f))
    val h = when (max) {
        c.red -> ((c.green - c.blue) / d) % 6f
        c.green -> (c.blue - c.red) / d + 2f
        else -> (c.red - c.green) / d + 4f
    } * 60f
    return floatArrayOf(if (h < 0f) h + 360f else h, s, l)
}

internal fun hslToRgb(h: Float, s: Float, l: Float): Color {
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}

/** Glow colours in blob order (primary, then its complement) at the alphas for the current mode. */
internal fun ambientColors(primary: Color, background: Color): List<Color> {
    val luminance = background.luminance()
    val a = ambientAlphas(isDark = luminance < 0.5f, amoled = luminance < 0.001f)
    val first = primary
    val second = ambientComplement(primary, background)
    if (luminance >= 0.5f) {
        return listOf(
            lightenToward(first, LightGlowLighten).copy(alpha = a.primary),
            lightenToward(second, LightGlowLighten).copy(alpha = a.tertiary)
        )
    }
    return listOf(first.copy(alpha = a.primary), second.copy(alpha = a.tertiary))
}

/** Centre of [blob] as a fraction of the screen at animation [phase] (0..1, one full loop). Closed path: phase 0 equals phase 1. */
internal fun ambientBlobCenter(blob: AmbientBlob, phase: Float): Offset {
    val tau = 2.0 * PI
    val x = blob.centerX + blob.ampX * sin(tau * (blob.fx * phase + blob.phaseX)).toFloat()
    val y = blob.centerY + blob.ampY * sin(tau * (blob.fy * phase + blob.phaseY)).toFloat()
    return Offset(x, y)
}

/** Delay between phase updates; with the frame wait that is about 15 Hz (was 30 Hz: each update re-blurs the nav and header glass). The glows are soft and slow, so the steps are invisible. */
internal const val AmbientTickMillis = 50L

/** Animation phase (0..1, wraps at [AmbientSpec.LoopMillis]) [elapsedMs] after the start; starts at [AmbientSpec.StaticPhase]. */
internal fun ambientPhaseAt(elapsedMs: Long): Float {
    val p = AmbientSpec.StaticPhase + (elapsedMs % AmbientSpec.LoopMillis).toFloat() / AmbientSpec.LoopMillis
    return if (p >= 1f) p - 1f else p
}

/** False when the system animator duration scale is 0 (Developer options). */
@Composable
private fun systemAnimationsOn(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/** Live battery-saver state; the receiver is registered while this is composed and removed on dispose. */
@Composable
private fun powerSaveMode(): Boolean {
    val context = LocalContext.current
    val powerManager = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var saving by remember { mutableStateOf(powerManager.isPowerSaveMode) }
    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                saving = powerManager.isPowerSaveMode
            }
        }
        saving = powerManager.isPowerSaveMode
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}

/**
 * Two huge, soft colour glows (primary and its complement) behind the screens. Each is a radial gradient recorded once
 * in its own layer; the animation only moves the layers (graphicsLayer translation, no re-record, no blur pass), about
 * 30 times a second. The phase is read only in the layer lambdas, so nothing recomposes. Static when system animations are off, or battery saver is on.
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme.primary, scheme.background) {
        ambientColors(scheme.primary, scheme.background)
    }
    val run = systemAnimationsOn() && !powerSaveMode()
    var phase by remember { mutableFloatStateOf(AmbientSpec.StaticPhase) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(run, lifecycle) {
        phase = AmbientSpec.StaticPhase
        if (!run) return@LaunchedEffect
        var elapsed = 0L
        // Only ticks while the app is RESUMED (not in the background, PiP-less pause or behind a dialog activity); continues where it stopped
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            val t0 = withFrameMillis { it } - elapsed
            while (isActive) {
                withFrameMillis { elapsed = it - t0; phase = ambientPhaseAt(elapsed) }
                delay(AmbientTickMillis)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AmbientSpec.Blobs.forEachIndexed { i, blob ->
            val color = colors[i]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // The gradient is drawn once, centred in a screen-sized layer; the layer is shifted to the blob's position
                        val c = ambientBlobCenter(blob, phase)
                        translationX = (c.x - 0.5f) * size.width
                        translationY = (c.y - 0.5f) * size.height
                    }
                    .drawBehind {
                        val radius = min(size.width, size.height) * blob.radius
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(color, color.copy(alpha = 0f)),
                                center = center,
                                radius = radius
                            ),
                            radius = radius,
                            center = center
                        )
                    }
            )
        }
    }
}
