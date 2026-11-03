package com.player1.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalContext
import com.player1.app.model.ThemeModeOption
import com.player1.app.model.ThemePreset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

// Custom color helpers for blending
private fun Color.darken(fraction: Float): Color {
    return Color(
        red = this.red * (1 - fraction),
        green = this.green * (1 - fraction),
        blue = this.blue * (1 - fraction),
        alpha = this.alpha
    )
}

private fun Color.lighten(fraction: Float): Color {
    return Color(
        red = this.red + (1 - this.red) * fraction,
        green = this.green + (1 - this.green) * fraction,
        blue = this.blue + (1 - this.blue) * fraction,
        alpha = this.alpha
    )
}

/**
 * ICON AND TEXT STATE STANDARD (As requested for AI reference):
 * All icons and texts used everywhere will have 3 primary states:
 * 1. Disabled: Deactivated button color (e.g., MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)).
 *    Used when an action is unavailable (like the resume button with no video).
 * 2. Active (Muted): Muted Material You/Theme color (e.g., MaterialTheme.colorScheme.onSurfaceVariant).
 *    Used for regular icons like the navbar and context menus.
 * 3. Colored (Vibrant): Most vibrant Material You/Theme color (e.g., MaterialTheme.colorScheme.primary).
 *    Used for highlighted actions and hollow stroked buttons.
 */

private fun Color.blendWith(other: Color, ratio: Float): Color {
    val inverseRatio = 1 - ratio
    return Color(
        red = this.red * inverseRatio + other.red * ratio,
        green = this.green * inverseRatio + other.green * ratio,
        blue = this.blue * inverseRatio + other.blue * ratio,
        alpha = this.alpha * inverseRatio + other.alpha * ratio
    )
}

/** WCAG relative luminance of an sRGB colour (alpha ignored). */
fun relativeLuminance(c: Color): Float {
    fun lin(v: Float): Float = if (v <= 0.03928f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    return 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
}

/** WCAG contrast ratio, 1..21. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Moves [fg] toward black or white (whichever contrasts more with [bg]) by the smallest step that reaches [minRatio]. Unchanged if it already does. */
fun ensureContrast(fg: Color, bg: Color, minRatio: Float): Color {
    if (contrastRatio(fg, bg) >= minRatio) return fg
    val target = if (contrastRatio(Color.White, bg) >= contrastRatio(Color.Black, bg)) Color.White else Color.Black
    return moveToward(fg, target, bg, minRatio)
}

/** Pushes a container fill away from [bg] (darker on light backgrounds, lighter on dark) until it is visibly different. */
internal fun ensureDistinct(fill: Color, bg: Color, minRatio: Float): Color {
    if (contrastRatio(fill, bg) >= minRatio) return fill
    val target = if (relativeLuminance(bg) > 0.179f) Color.Black else Color.White
    return moveToward(fill, target, bg, minRatio)
}

private fun moveToward(fg: Color, target: Color, bg: Color, minRatio: Float): Color {
    if (contrastRatio(target, bg) < minRatio) return target
    var lo = 0f
    var hi = 1f
    repeat(14) {
        val mid = (lo + hi) / 2f
        if (contrastRatio(fg.blendWith(target, mid), bg) >= minRatio) hi = mid else lo = mid
    }
    return fg.blendWith(target, hi).copy(alpha = fg.alpha)
}

/** Black or white, whichever reads better on [bg]. */
fun onColorFor(bg: Color): Color =
    if (contrastRatio(Color.White, bg) >= contrastRatio(Color.Black, bg)) Color.White else Color.Black

const val TextContrast = 4.5f
const val IconContrast = 3f
/** Minimum ratio between a container fill and the page so the fill reads as a shape. */
const val FillDistinct = 1.15f

/** Light theme only: body text, secondary text/icons and outlines are held well above WCAG AA so the page reads crisp. */
const val LightOnSurfaceContrast = 12f
const val LightVariantContrast = 7f
const val LightOutlineContrast = 4.5f
/** Primary (active nav icon, accents) on the page; the margin keeps it at 4.5:1 over the tinted nav glass too. */
const val LightPrimaryContrast = 5f

/** Minimum alpha of secondary text in the light theme. */
const val LightSecondaryAlpha = 0.75f

/** [alpha] for secondary text: raised to [LightSecondaryAlpha] in the light theme, unchanged in dark and AMOLED. */
@Composable
fun secondaryTextAlpha(alpha: Float): Float =
    if (MaterialTheme.colorScheme.background.luminance() >= 0.5f) maxOf(alpha, LightSecondaryAlpha) else alpha

/** The light-theme contrast pass, also applied to the dynamic (System) scheme, which would otherwise bypass it. */
fun hardenLightScheme(s: ColorScheme): ColorScheme {
    val bg = s.surface.copy(alpha = 1f)
    val primary = ensureContrast(s.primary, bg, LightPrimaryContrast)
    return s.copy(
        primary = primary,
        onPrimary = onColorFor(primary),
        onSurface = ensureContrast(s.onSurface, bg, LightOnSurfaceContrast),
        onBackground = ensureContrast(s.onBackground, bg, LightOnSurfaceContrast),
        onSurfaceVariant = ensureContrast(ensureContrast(s.onSurfaceVariant, s.surfaceVariant.copy(alpha = 1f), LightVariantContrast), bg, LightVariantContrast),
        outline = ensureContrast(s.outline, bg, LightOutlineContrast)
    )
}

fun getSchemeForSeed(seed: Color, isDark: Boolean): ColorScheme {
    return if (isDark) {
        val background = Color(0xFF121212).blendWith(seed, 0.05f)
        val surface = background
        val surfaceVariant = Color(0xFF49454F).blendWith(seed, 0.2f)
        val onSurface = ensureContrast(Color(0xFFE3E3E3).blendWith(seed, 0.1f), surface, TextContrast)
        val onSurfaceVariant = ensureContrast(
            ensureContrast(Color(0xFFCAC4D0).blendWith(seed, 0.3f), surfaceVariant, TextContrast), surface, TextContrast
        )
        val outline = ensureContrast(Color(0xFF938F99).blendWith(seed, 0.2f), surface, IconContrast)

        val primary = ensureContrast(seed.lighten(0.2f), surface, TextContrast)
        val primaryContainer = ensureDistinct(seed.darken(0.6f), surface, FillDistinct)
        val onPrimaryContainer = ensureContrast(seed.lighten(0.4f), primaryContainer, TextContrast)
        val secondary = ensureContrast(seed.blendWith(Color(0xFFCAC4D0), 0.6f), surface, TextContrast)
        val secondaryContainer = ensureDistinct(seed.darken(0.5f).blendWith(Color(0xFF49454F), 0.5f), surface, FillDistinct)
        val onSecondaryContainer = ensureContrast(
            seed.lighten(0.2f).blendWith(Color(0xFFCAC4D0), 0.5f), secondaryContainer, TextContrast
        )

        darkColorScheme(
            primary = primary,
            onPrimary = onColorFor(primary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onColorFor(secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            background = background,
            onBackground = onSurface,
            surface = surface,
            surfaceContainer = surface,
            surfaceContainerLow = surface,
            surfaceContainerLowest = surface,
            surfaceContainerHigh = surface,
            surfaceContainerHighest = surface,
            surfaceBright = surface,
            surfaceDim = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline
        )
    } else {
        val background = Color(0xFFFBFCFD).blendWith(seed, 0.03f)
        val surface = background
        val surfaceVariant = Color(0xFFE7E0EC).blendWith(seed, 0.15f)
        val onSurface = ensureContrast(Color(0xFF1B1B1F).blendWith(seed, 0.1f), surface, LightOnSurfaceContrast)
        val onSurfaceVariant = ensureContrast(
            ensureContrast(Color(0xFF3A363F).blendWith(seed, 0.3f), surfaceVariant, LightVariantContrast), surface, LightVariantContrast
        )
        val outline = ensureContrast(Color(0xFF79747E).blendWith(seed, 0.2f), surface, LightOutlineContrast)

        val primary = ensureContrast(seed.darken(0.1f), surface, LightPrimaryContrast)
        val primaryContainer = ensureDistinct(seed.lighten(0.7f), surface, FillDistinct)
        val onPrimaryContainer = ensureContrast(seed.darken(0.4f), primaryContainer, TextContrast)
        val secondary = ensureContrast(seed.blendWith(Color(0xFF79747E), 0.6f), surface, TextContrast)
        val secondaryContainer = ensureDistinct(seed.lighten(0.6f).blendWith(Color(0xFFE7E0EC), 0.5f), surface, FillDistinct)
        val onSecondaryContainer = ensureContrast(
            seed.darken(0.3f).blendWith(Color(0xFF49454F), 0.5f), secondaryContainer, TextContrast
        )

        lightColorScheme(
            primary = primary,
            onPrimary = onColorFor(primary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onColorFor(secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            background = background,
            onBackground = onSurface,
            surface = surface,
            surfaceContainer = surface,
            surfaceContainerLow = surface,
            surfaceContainerLowest = surface,
            surfaceContainerHigh = surface,
            surfaceContainerHighest = surface,
            surfaceBright = surface,
            surfaceDim = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline
        )
    }
}

/**
 * AMOLED variant of a dark scheme: pure black surfaces. Accent and text roles are re-checked against the new
 * backgrounds so the darker backdrop can never weaken them.
 */
fun amoledScheme(base: ColorScheme): ColorScheme {
    val bg = Color.Black
    val surfaceVariant = Color(0xFF0C0C0C)
    val primary = ensureContrast(base.primary, bg, TextContrast)
    val secondary = ensureContrast(base.secondary, bg, TextContrast)
    return base.copy(
        primary = primary,
        onPrimary = onColorFor(primary),
        secondary = secondary,
        onSecondary = onColorFor(secondary),
        onSurface = ensureContrast(base.onSurface, bg, TextContrast),
        onBackground = ensureContrast(base.onBackground, bg, TextContrast),
        onSurfaceVariant = ensureContrast(base.onSurfaceVariant, surfaceVariant, TextContrast),
        outline = ensureContrast(base.outline, bg, IconContrast),
        background = bg,
        surface = bg,
        surfaceVariant = surfaceVariant,
        surfaceContainer = Color(0xFF080808),
        surfaceContainerLow = Color(0xFF050505)
    )
}

@Composable
fun Player1Theme(
    themePreset: ThemePreset,
    themeMode: ThemeModeOption,
    amoledBlack: Boolean,
    customSeedColor: Long?,
    holdSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (themeMode) {
        ThemeModeOption.DARK -> true
        ThemeModeOption.LIGHT -> false
        ThemeModeOption.SYSTEM -> isSystemInDarkTheme()
    }

    val baseColorScheme = when {
        themePreset == ThemePreset.FOLLOW_SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else hardenLightScheme(dynamicLightColorScheme(context))
        }
        themePreset == ThemePreset.CUSTOM && customSeedColor != null -> {
            getSchemeForSeed(Color(customSeedColor), darkTheme)
        }
        else -> {
            // Use specific preset or fallback to Lavender
            val seedVal = themePreset.seedColor ?: ThemePreset.LAVENDER.seedColor!!
            getSchemeForSeed(Color(seedVal), darkTheme)
        }
    }

    // Apply AMOLED black optimization if dark mode is active
    val finalColorScheme = if (darkTheme && amoledBlack) {
        amoledScheme(baseColorScheme)
    } else {
        baseColorScheme
    }

    // Status/nav bar icons follow the app's dark/light mode (not just the system's)
    // While a theme reveal runs ([holdSystemBars]) the icons keep the old colours and switch when it ends
    val view = androidx.compose.ui.platform.LocalView.current
    var barsDark by remember { androidx.compose.runtime.mutableStateOf(darkTheme) }
    androidx.compose.runtime.LaunchedEffect(darkTheme, holdSystemBars) {
        if (!holdSystemBars) barsDark = darkTheme
    }
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !barsDark
                controller.isAppearanceLightNavigationBars = !barsDark
            }
        }
    }

    MaterialTheme(
        colorScheme = finalColorScheme
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.LocalIndication provides FadeIndication,
            content = content
        )
    }
}

object FadeIndication : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
        FadeIndicationNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = -1
}

private class FadeIndicationNode(
    private val interactionSource: androidx.compose.foundation.interaction.InteractionSource
) : androidx.compose.ui.Modifier.Node(), androidx.compose.ui.node.DrawModifierNode,
    androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
    private val alpha = androidx.compose.animation.core.Animatable(1f)

    override fun onAttach() {
        coroutineScope.launch {
            val spec = currentValueOf(com.player1.app.ui.motion.LocalMotion).fast<Float>()
            var pressed = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is androidx.compose.foundation.interaction.PressInteraction.Press -> {
                        pressed++
                        launch { alpha.animateTo(0.3f, spec) }
                    }
                    is androidx.compose.foundation.interaction.PressInteraction.Release,
                    is androidx.compose.foundation.interaction.PressInteraction.Cancel -> {
                        pressed = (pressed - 1).coerceAtLeast(0)
                        if (pressed == 0) launch { alpha.animateTo(1f, spec) }
                    }
                }
            }
        }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        val a = alpha.value
        if (a < 1f) {
            drawContext.canvas.saveLayer(
                androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, size),
                androidx.compose.ui.graphics.Paint().apply { this.alpha = a }
            )
            drawContent()
            drawContext.canvas.restore()
        } else {
            drawContent()
        }
    }
}
