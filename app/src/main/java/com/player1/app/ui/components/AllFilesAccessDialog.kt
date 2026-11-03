package com.player1.app.ui.components

import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Shown whenever a vault action needs all-files access on API 30+ and it is not granted. "Allow" only opens the
 * system settings screen: the user grants the access there themselves.
 */
@Composable
fun AllFilesAccessDialog(onAllow: () -> Unit, onNotNow: () -> Unit) {
    FrostedGlassAlertDialog(
        onDismissRequest = onNotNow,
        title = { Text("Allow all-files access?") },
        text = {
            Text(
                "The vault needs all-files access to move videos in and out of its hidden folder, and to restore them to their " +
                    "exact original folders. You grant it yourself in system settings.\n\n" +
                    "Copies of a video that were already uploaded to cloud services such as Google Photos stay there."
            )
        },
        confirmButton = { Button(onClick = onAllow) { Text("Allow") } },
        dismissButton = { TextButton(onClick = onNotNow) { Text("Not now") } }
    )
}
