package com.player1.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.player1.app.vault.FlagRefCount
import java.util.WeakHashMap

// One counter per window: the vault screen and the player may overlap during a transition, and the flag
// must stay on until the last of them is gone.
private val secureHolders = WeakHashMap<Window, FlagRefCount>()

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Sets FLAG_SECURE on the activity window while [enabled] and this composable is in the composition:
 * blanks Recents and blocks screenshots and screen recording. Cleared when the last holder leaves.
 */
@Composable
fun SecureWindowEffect(enabled: Boolean = true) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val window = if (enabled) view.context.findActivity()?.window else null
        if (window != null) {
            val holder = secureHolders.getOrPut(window) { FlagRefCount() }
            if (holder.acquire()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null) {
                val holder = secureHolders[window]
                if (holder != null && holder.release()) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
