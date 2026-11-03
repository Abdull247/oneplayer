package com.player1.app.ui.screens

import com.player1.app.ui.haptics.clickable
import com.player1.app.ui.haptics.TextButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp


/** Copy of tools/icons/LICENSE-andrsrxn-icons; keep in sync. */
private const val AndrsrxnMitLicence =
    "MIT License\n\n" +
        "Copyright (c) 2026 Andrés Raxón (andrsrxn)\n\n" +
        "Permission is hereby granted, free of charge, to any person obtaining a copy " +
        "of this software and associated documentation files (the \"Software\"), to deal " +
        "in the Software without restriction, including without limitation the rights " +
        "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell " +
        "copies of the Software, and to permit persons to whom the Software is " +
        "furnished to do so, subject to the following conditions:\n\n" +
        "The above copyright notice and this permission notice shall be included in all " +
        "copies or substantial portions of the Software.\n\n" +
        "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR " +
        "IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, " +
        "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE " +
        "AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER " +
        "LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, " +
        "OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE " +
        "SOFTWARE."

/** Plain list of the third-party libraries and their licences. Only licences that are verified are stated. */
@Composable
internal fun LicencesDialog(onDismiss: () -> Unit) {
    com.player1.app.ui.components.FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open-source licences") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("AndroidX Media3 (ExoPlayer): Apache License 2.0")
                Spacer(Modifier.height(8.dp))
                Text("Jetpack Compose, AndroidX and Material components: Apache License 2.0")
                Spacer(Modifier.height(8.dp))
                Text("Haze (frosted glass): Apache License 2.0")
                Spacer(Modifier.height(8.dp))
                Text("Coil: Apache License 2.0")
                Spacer(Modifier.height(8.dp))
                var showMit by remember { mutableStateOf(false) }
                Text(
                    "andrsrxn icons: MIT License (Andrés Raxón) - " + if (showMit) "hide text" else "show full text",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showMit = !showMit }
                )
                if (showMit) {
                    Spacer(Modifier.height(4.dp))
                    Text(AndrsrxnMitLicence, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Text("Kotlin and kotlinx.coroutines: Apache License 2.0")
                Spacer(Modifier.height(8.dp))
                Text(
                    "FFmpeg audio decoding comes from the Jellyfin media3-ffmpeg-decoder build of FFmpeg. " +
                        "FFmpeg is normally LGPL, but the exact licence of this build is still being confirmed. " +
                        "It is packaged as a separate native library (libffmpegJNI.so) so it can be replaced."
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
