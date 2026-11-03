package com.player1.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Divider between settings sections, inset like the section headers instead of running edge to edge. */
@Composable
fun SectionDivider(horizontalInset: Dp = 0.dp) {
    HorizontalDivider(modifier = Modifier.padding(horizontal = horizontalInset, vertical = 16.dp))
}
