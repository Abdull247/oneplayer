package com.player1.app.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.player1.app.ui.components.GlassTier
import com.player1.app.ui.components.LocalHazeState
import com.player1.app.ui.components.OnePlayMark
import com.player1.app.ui.components.frostedGlass
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.motion.rememberMotion

/**
 * The one-time gesture tutorial shows on the first play, only while there are gestures to explain (they are on), the
 * screen is a normal window (not PiP), the player is up and no dialog is open. [alreadyShown] is the persisted flag,
 * set when the user dismisses the overlay.
 */
fun shouldShowGestureHint(alreadyShown: Boolean, gesturesEnabled: Boolean, initialized: Boolean, inPip: Boolean, dialogOpen: Boolean): Boolean =
    !alreadyShown && gesturesEnabled && initialized && !inPip && !dialogOpen

/** The texts of the tutorial, from the seek seconds the user has set. Only gestures [PlayerGestureLayer] really has. */
data class GestureHintLabels(
    val doubleTapBack: String,
    val doubleTapForward: String,
    val brightness: String = "Swipe up/down: brightness",
    val volume: String = "Swipe up/down: volume",
    val seek: String = "Swipe sideways: seek",
    val hold: String = "Hold: 2x speed",
    val centreTap: String = "Tap: play / pause",
    val edgeTap: String = "Tap edges: controls"
)

fun gestureHintLabels(seekBackSec: Int, seekForwardSec: Int) = GestureHintLabels(
    doubleTapBack = "Double-tap: back ${seekBackSec}s",
    doubleTapForward = "Double-tap: forward ${seekForwardSec}s"
)

/**
 * Translucent tutorial over the video: the left and right halves (double-tap seek, brightness / volume swipe), the
 * centre (tap) and the whole-screen gestures. A tap anywhere or Back dismisses it; the tap is consumed here, so it never
 * reaches the gesture layer or the controls beneath. The zones are laid out left-to-right whatever the layout direction,
 * because the gesture layer splits the screen by physical side.
 */
@Composable
internal fun GestureHintOverlay(
    visible: Boolean,
    seekBackSec: Int,
    seekForwardSec: Int,
    onDismiss: () -> Unit
) {
    val motion = rememberMotion()
    val labels = gestureHintLabels(seekBackSec, seekForwardSec)
    BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.standardEnter()),
        exit = fadeOut(motion.standardExit())
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val line = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
                    .semantics { contentDescription = "Gesture guide. Tap to close." }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Zone(Modifier.weight(1f), listOf(P1Icons.SkipBackSeconds to labels.doubleTapBack, P1Icons.Brightness6 to labels.brightness))
                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(line))
                    Zone(Modifier.weight(1f), listOf(P1Icons.SkipForwardSeconds to labels.doubleTapForward, P1Icons.VolumeUp to labels.volume))
                }
                GlassCard(
                    modifier = Modifier.align(Alignment.Center),
                    items = listOf(null to labels.centreTap, P1Icons.TouchApp to labels.edgeTap),
                    horizontal = false
                )
                GlassCard(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                    items = listOf(P1Icons.Swipe to labels.seek, P1Icons.Speed to labels.hold),
                    horizontal = true
                )
            }
        }
    }
}

@Composable
private fun Zone(modifier: Modifier, items: List<Pair<ImageVector?, String>>) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxHeight().padding(top = 48.dp, start = 8.dp, end = 8.dp)
    ) {
        items.forEach { (icon, text) -> HintItem(icon, text) }
    }
}

@Composable
private fun GlassCard(modifier: Modifier, items: List<Pair<ImageVector?, String>>, horizontal: Boolean) {
    val shape = RoundedCornerShape(20.dp)
    val glass = Modifier.frostedGlass(LocalHazeState.current, GlassTier.Surface, shape = shape).padding(horizontal = 16.dp, vertical = 12.dp)
    if (horizontal) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically, modifier = modifier.then(glass)) {
            items.forEach { (icon, text) -> HintItem(icon, text) }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.then(glass)) {
            items.forEach { (icon, text) -> HintItem(icon, text) }
        }
    }
}

@Composable
private fun HintItem(icon: ImageVector?, text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 150.dp)) {
        // null = the play mark
        if (icon == null) OnePlayMark(size = 28.dp)
        else Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
