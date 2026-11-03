package com.player1.app.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns

/**
 * Runs on IO. Checks that the picked document opens, asks for a read permission that survives restarts (a provider
 * that does not offer one still works for this session) and returns its display name, or null when it cannot be read.
 */
fun readableAudioName(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val opens = try {
        resolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }
    if (!opens) return null
    try {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: Exception) {
    }
    val display = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
    return externalAudioName(display, uri.toString())
}
