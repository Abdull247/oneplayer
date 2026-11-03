package com.player1.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion

/** Share of the positional threshold the content is pushed down by while pulling or refreshing. */
internal const val RefreshContentShift = 0.3f

/**
 * How far the refresh affordance is "out", 0..1: follows the finger while pulling, and holds at 1 for the whole refresh
 * (so a tab re-tap, which has no drag, animates in exactly like a completed pull).
 */
internal fun refreshTarget(distanceFraction: Float, isRefreshing: Boolean): Float =
    if (isRefreshing) 1f else distanceFraction.coerceIn(0f, 1f)

/** Spring-driven out-ness (may overshoot 1 and settle); drives both the indicator and the content shift. */
@Composable
internal fun rememberRefreshProgress(distanceFraction: Float, isRefreshing: Boolean): State<Float> =
    animateFloatAsState(refreshTarget(distanceFraction, isRefreshing), Motion.spatial(), label = "refreshProgress")

/**
 * Circular refresh indicator: slides down from above, scales and fades in on the [progress] spring, shows the pull as a
 * determinate arc and cross-fades to the spinner once refreshing. [progress] is read in draw lambdas only.
 */
@Composable
internal fun RefreshIndicator(progress: State<Float>, isRefreshing: Boolean, modifier: Modifier = Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thresholdPx = with(density) { PullToRefreshDefaults.PositionalThreshold.toPx() }
    val sizePx = with(density) { 40.dp.toPx() }
    val motion = rememberMotion()
    Box(
        modifier = modifier
            .graphicsLayer {
                val p = progress.value
                translationY = p * thresholdPx - sizePx
                val s = 0.6f + 0.4f * p.coerceAtLeast(0f)
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            }
            .size(40.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(targetState = isRefreshing, animationSpec = motion.standard(), label = "refreshSpinner") { refreshing ->
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                CircularProgressIndicator(
                    progress = { progress.value.coerceIn(0f, 1f) },
                    modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = progress.value * 270f },
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = androidx.compose.ui.graphics.Color.Transparent
                )
            }
        }
    }
}
