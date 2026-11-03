package com.player1.app.permissions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * All-files access (MANAGE_EXTERNAL_STORAGE, API 30+). It only changes how vault transfers reach the library:
 * direct file paths with no per-batch consent dialog, and restores to the exact original folder. The user grants
 * it in system settings; the app can only open that screen and re-check on resume.
 */
object AllFilesAccess {
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun isGranted(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else false

    /** The per-app settings screen, or null below API 30. */
    fun requestIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        } else {
            null
        }

    /** Opens the system screen for the grant; falls back to the general all-files list if the app page is missing. */
    fun openSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val first = requestIntent(context) ?: return false
        return try {
            context.startActivity(first)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}
