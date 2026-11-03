package com.player1.app.ui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Job
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.max

/** Pure geometry and timing of the reveal. */
internal object ThemeReveal {
    /** The one allowed exception to the 320 ms motion cap (see DESIGN_STANDARDS.md). */
    const val DurationMs = 1100
    /** How long to wait for the applied change to reach the theme before giving up and dropping the snapshot (a slow settings write must not skip the reveal). */
    const val ChangeTimeoutMs = 1500L
    /** Emphasised easing: quick start, long soft landing. */
    val Easing = CubicBezierEasing(0.3f, 0f, 0f, 1f)
    /** Width of the soft ring at the circle's edge (dp) and its peak opacity. */
    const val RingWidthDp = 28f
    const val RingAlpha = 0.5f

    /** Radius at which a circle centred on [origin] covers a [width] x [height] area: the distance to the farthest corner. */
    fun maxRadius(origin: Offset, width: Float, height: Float): Float =
        hypot(max(origin.x, width - origin.x), max(origin.y, height - origin.y))

    /** Radius of the hole at animation [progress] (0..1). */
    fun radius(progress: Float, origin: Offset, width: Float, height: Float): Float =
        maxRadius(origin, width, height) * progress.coerceIn(0f, 1f)
}

/**
 * Telegram-style theme change. [reveal] snapshots the current UI, shows it as a full-screen overlay, applies the change
 * underneath and, once the new theme has been drawn, opens a growing circular hole from the tap point that uncovers it.
 * Instant (just applies) when animations are off or battery saver is on; taps while a reveal runs are ignored.
 */
@Stable
class ThemeRevealController internal constructor(
    private val scope: CoroutineScope?,
    internal val layer: GraphicsLayer?,
    private val context: Context?
) {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var capturing by mutableStateOf(false)
        private set
    internal var origin by mutableStateOf(Offset.Zero)
        private set
    internal val progress = Animatable(0f)

    /** Primary colour of the NEW theme, written by the app root from inside the theme; tints the ring at the edge. */
    internal var ringColor by mutableStateOf(Color.Transparent)

    private var job: Job? = null
    private var pendingRecycle: ImageBitmap? = null

    /** Size of the host when the snapshot was taken; a different size means the snapshot no longer fits. */
    internal var captureSize: IntSize = IntSize.Zero
        private set

    /** Identity of the current theme inputs; set by the host so the controller can tell when the change has landed. */
    internal var themeKey by mutableStateOf<Any?>(null)

    /** True from the first capture frame until the overlay is gone. Status/nav bar icon colours wait for it. */
    var isRevealing by mutableStateOf(false)
        private set

    /** [originInRoot] is the centre of the tapped control in root coordinates. [apply] performs the theme change. */
    fun reveal(originInRoot: Offset, apply: () -> Unit) {
        if (isRevealing) return
        val scope = scope
        val layer = layer
        if (scope == null || layer == null || animationsOff()) {
            apply()
            return
        }
        isRevealing = true
        job = scope.launch {
            var applied = false
            try {
                // Record one frame of the live UI into the layer, then read it back as a bitmap
                capturing = true
                withFrameNanos { }
                withFrameNanos { }
                if (layer.size == IntSize.Zero) return@launch
                captureSize = layer.size
                val bitmap = layer.toImageBitmap()
                capturing = false
                origin = originInRoot
                progress.snapTo(0f)
                snapshot = bitmap
                // The overlay must be on screen before the theme changes underneath, or the new theme flashes
                withFrameNanos { }
                withFrameNanos { }
                val before = themeKey
                applied = true
                apply()
                val changed = withTimeoutOrNull(ThemeReveal.ChangeTimeoutMs) {
                    snapshotFlow { themeKey }.first { it != before }
                } != null
                if (changed) {
                    // Let the new theme compose and draw under the overlay before the hole opens
                    withFrameNanos { }
                    withFrameNanos { }
                    progress.animateTo(1f, tween(ThemeReveal.DurationMs, easing = ThemeReveal.Easing))
                }
            } finally {
                // Also on cancellation (rotation, leaving): the user's change must never be lost
                if (!applied) apply()
                pendingRecycle = snapshot
                snapshot = null
                capturing = false
                isRevealing = false
                job = null
            }
        }
    }

    /** Aborts a running reveal (rotation, resize): the change is still applied and the overlay removed. */
    internal fun cancel() {
        job?.cancel()
    }

    /** Called by the host a frame after the overlay left the tree, when nothing draws the bitmap any more. */
    internal fun recyclePending() {
        pendingRecycle?.asAndroidBitmap()?.recycle()
        pendingRecycle = null
    }

    private fun animationsOff(): Boolean {
        val c = context ?: return true
        val scale = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val saver = (c.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        return scale == 0f || saver
    }

    companion object {
        /** Default for previews and screens outside a host: applies the change at once. */
        internal val Instant = ThemeRevealController(null, null, null)
    }
}

val LocalThemeReveal = staticCompositionLocalOf { ThemeRevealController.Instant }

/** Creates the controller for the app root. [themeKey] must change whenever the inputs of the theme change. */
@Composable
fun rememberThemeRevealController(themeKey: Any?): ThemeRevealController {
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val controller = remember(scope, layer, context) { ThemeRevealController(scope, layer, context) }
    SideEffect { controller.themeKey = themeKey }
    return controller
}

/**
 * Wraps the whole app. While a reveal captures, the content is drawn through the controller's layer; afterwards the
 * snapshot overlay sits above everything, swallows touches, and has the circular hole cut out of it.
 */
@Composable
fun ThemeRevealHost(controller: ThemeRevealController, content: @Composable () -> Unit) {
    val layer = controller.layer
    Box(
        modifier = Modifier.fillMaxSize().onSizeChanged {
            if (controller.snapshot != null && it != controller.captureSize) controller.cancel()
        }
    ) {
        Box(
            modifier = Modifier.fillMaxSize().drawWithContent {
                if (layer != null && controller.capturing) {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                } else {
                    drawContent()
                }
            }
        ) { content() }

        val bitmap = controller.snapshot
        // Recycle the old bitmap only after a frame without the overlay has been drawn
        LaunchedEffect(bitmap) {
            if (bitmap == null) {
                withFrameNanos { }
                controller.recyclePending()
            }
        }
        BackHandler(enabled = controller.isRevealing) { }
        if (bitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawImage(bitmap)
                        val radius = ThemeReveal.radius(controller.progress.value, controller.origin, size.width, size.height)
                        drawHole(controller.origin, radius)
                        drawRing(controller.origin, radius, ThemeReveal.RingWidthDp.dp.toPx(), controller.ringColor, controller.progress.value)
                    }
            )
        }
    }
}

/** Thin soft ring in the theme colour straddling the circle's edge; fades out as the circle reaches the corners. */
private fun DrawScope.drawRing(center: Offset, radius: Float, width: Float, color: Color, progress: Float) {
    if (radius <= 0f || color == Color.Transparent) return
    val outer = radius + width
    val fade = (1f - progress).coerceIn(0f, 1f)
    val inner = ((radius - width) / outer).coerceAtLeast(0f)
    val brush = Brush.radialGradient(
        0f to Color.Transparent,
        inner to Color.Transparent,
        (radius / outer) to color.copy(alpha = ThemeReveal.RingAlpha * fade),
        1f to Color.Transparent,
        center = center,
        radius = outer
    )
    drawCircle(brush = brush, radius = outer, center = center)
}

/** Lets the app root hand the new theme's primary colour to the ring. */
@Composable
fun ThemeRevealController.SyncRingColor(primary: Color) {
    SideEffect { ringColor = primary }
}

private fun DrawScope.drawHole(center: Offset, radius: Float) {
    if (radius > 0f) drawCircle(color = Color.Black, radius = radius, center = center, blendMode = BlendMode.Clear)
}
