package com.player1.app.ui.components

import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.Button
import com.player1.app.ui.haptics.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.player1.app.playback.UrlCheck
import com.player1.app.playback.validateStreamUrl

/** Asks for a network link (http, https, rtsp). [onOpen] gets the validated link; recents are passed in, already sanitised. */
@Composable
fun OpenUrlDialog(
    recents: List<String>,
    onOpen: (String) -> Unit,
    onClearRecents: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit(text: String) {
        when (val check = validateStreamUrl(text)) {
            is UrlCheck.Valid -> onOpen(check.url)
            is UrlCheck.Invalid -> error = check.reason
        }
    }

    FrostedGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open network stream") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = { Text("Link") },
                    placeholder = { Text("https://, http:// or rtsp://") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                if (recents.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Recent", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = onClearRecents) { Text("Clear") }
                    }
                    Column(
                        modifier = Modifier
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        recents.forEach { link ->
                            Text(
                                text = link,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { submit(link) }
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { submit(input) }) { Text("Open") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
