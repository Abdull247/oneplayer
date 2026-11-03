package com.player1.app.ui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The one motion spec: durations, easings and springs. Nothing is longer than [EmphasizedMs]. Animate transform and
 * alpha only. Use [rememberMotion] to get specs that rely on Compose applying the system animator scale (no manual scaling).
 */
object Motion {
    /** Toggles and press feedback. */
    const val FastMs = 120
    /** Nav indicator, bar swaps, popups. */
    const val StandardMs = 220
    /** Folder open/close, sheets. */
    const val EmphasizedMs = 320
    /** Popup and dialog exit fade. */
    const val PopupExitMs = 160

    val StandardEasing: Easing = FastOutSlowInEasing
    val EnterEasing: Easing = LinearOutSlowInEasing
    val ExitEasing: Easing = FastOutLinearInEasing

    const val SpatialDamping = 0.85f
    const val SpatialStiffness = 400f
    /** Nav indicator: underdamped on purpose, it overshoots its target and settles back. */
    const val IndicatorDamping = 0.55f
    const val IndicatorStiffness = 260f
    const val ToggleDamping = 0.8f
    const val ToggleStiffness = 420f

    /** Elastic switch: strongly underdamped, so the thumb overshoots its stop and wobbles back like a gummy blob. */
    const val ElasticDamping = 0.45f
    const val ElasticStiffness = 350f
    /** The lagging edge of the elastic thumb: soft and nearly critically damped. */
    const val ElasticTrailDamping = 0.75f
    const val ElasticTrailStiffness = 120f

    /** Popups and dropdown menus: scale from [PopupEnterScale] to 1 on enter, down to [PopupExitScale] on exit. */
    const val PopupEnterScale = 0.92f
    const val PopupExitScale = 0.96f

    /** Spatial spring: nav indicator, item placement, drag. */
    fun <T> spatial(): SpringSpec<T> = spring(dampingRatio = SpatialDamping, stiffness = SpatialStiffness)

    /** Bouncy spring for the nav indicator's travel between tabs. */
    fun <T> indicator(): SpringSpec<T> = spring(dampingRatio = IndicatorDamping, stiffness = IndicatorStiffness)

    /** Leading edge of the elastic switch thumb: fast and bouncy. */
    fun <T> elastic(): SpringSpec<T> = spring(dampingRatio = ElasticDamping, stiffness = ElasticStiffness)

    /** Trailing edge of the elastic switch thumb: lags behind [elastic], which stretches the thumb along its travel. */
    fun <T> elasticTrail(): SpringSpec<T> = spring(dampingRatio = ElasticTrailDamping, stiffness = ElasticTrailStiffness)

    /** Switch thumb and similar toggles. */
    fun <T> toggle(): SpringSpec<T> = spring(dampingRatio = ToggleDamping, stiffness = ToggleStiffness)
}

/** Tween spec factory. Compose applies the system animator scale itself. */
@Immutable
class MotionSpecs {
    private fun <T> spec(ms: Int, easing: Easing): TweenSpec<T> =
        tween(durationMillis = ms, easing = easing)

    fun <T> fast(): TweenSpec<T> = spec(Motion.FastMs, Motion.StandardEasing)
    fun <T> standard(): TweenSpec<T> = spec(Motion.StandardMs, Motion.StandardEasing)
    fun <T> emphasized(): TweenSpec<T> = spec(Motion.EmphasizedMs, Motion.StandardEasing)

    fun <T> fastEnter(): TweenSpec<T> = spec(Motion.FastMs, Motion.EnterEasing)
    fun <T> fastExit(): TweenSpec<T> = spec(Motion.FastMs, Motion.ExitEasing)
    fun <T> standardEnter(): TweenSpec<T> = spec(Motion.StandardMs, Motion.EnterEasing)
    fun <T> standardExit(): TweenSpec<T> = spec(Motion.StandardMs, Motion.ExitEasing)
    fun <T> emphasizedEnter(): TweenSpec<T> = spec(Motion.EmphasizedMs, Motion.EnterEasing)
    fun <T> emphasizedExit(): TweenSpec<T> = spec(Motion.EmphasizedMs, Motion.ExitEasing)
    fun <T> popupExit(): TweenSpec<T> = spec(Motion.PopupExitMs, Motion.ExitEasing)
}

val LocalMotion = staticCompositionLocalOf { MotionSpecs() }

/** The motion specs for the current composition. */
@Composable
fun rememberMotion(): MotionSpecs = LocalMotion.current

