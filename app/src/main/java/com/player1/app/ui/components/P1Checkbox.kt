package com.player1.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.player1.app.ui.haptics.rememberHaptics
import com.player1.app.ui.icons.P1Icons
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion

/** Two-tone checkbox: outlined rounded square that fills with the primary colour; the check pops in on the toggle spring. */
@Composable
fun P1Checkbox(checked: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = rememberMotion()
    val progress by animateFloatAsState(if (checked) 1f else 0f, Motion.toggle(), label = "checkbox")
    val fill by animateColorAsState(if (checked) scheme.primary else scheme.primary.copy(alpha = 0f), motion.fast(), label = "checkboxFill")
    val outline by animateColorAsState(if (checked) scheme.primary else scheme.onSurfaceVariant, motion.fast(), label = "checkboxOutline")
    val shape = RoundedCornerShape(6.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(22.dp)
            .clip(shape)
            .background(fill)
            .border(BorderStroke(2.dp, outline), shape)
    ) {
        Icon(
            P1Icons.Check,
            contentDescription = null,
            tint = scheme.onPrimary,
            modifier = Modifier
                .size(16.dp)
                .scale(progress.coerceAtLeast(0f))
        )
    }
}

/** Whole-row checkbox: tapping the label toggles it, announced as a single checkbox, with a toggle haptic. */
@Composable
fun P1CheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { haptics.toggle(it); onCheckedChange(it) })
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp)
    ) {
        P1Checkbox(checked)
        Spacer(Modifier.width(12.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
    }
}
