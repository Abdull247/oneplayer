package com.player1.app.ui.components

import com.player1.app.ui.haptics.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.player1.app.transfer.LibraryTransferState
import com.player1.app.transfer.LibraryTransferText
import com.player1.app.ui.adaptive.FloatingBarSidePadding

/**
 * Progress of a running copy or move: the same Surface-tier glass card as [VaultTransferBar], with "Copying",
 * "2 of 5 · 41%" and Cancel. Shown only while bytes are really copied (an instant move never shows it).
 */
@Composable
fun LibraryTransferBar(
    state: LibraryTransferState.Working,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hazeState = LocalHazeState.current
    val fraction = LibraryTransferText.percent(state.bytesDone, state.bytesTotal) / 100f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = FloatingBarSidePadding, end = FloatingBarSidePadding, top = 8.dp)
            .frostedGlass(hazeState = hazeState, tier = GlassTier.Surface, shape = RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    LibraryTransferText.title(state.op),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    LibraryTransferText.progress(state.index, state.total, state.bytesDone, state.bytesTotal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(end = 12.dp).height(3.dp)
        )
    }
}
