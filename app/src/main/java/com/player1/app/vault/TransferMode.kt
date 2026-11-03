package com.player1.app.vault

/**
 * How a transfer reaches the library files. FILE: direct paths (Android 9 and below, Android 10 with legacy storage,
 * or all-files access on 11+). MEDIASTORE: content URIs and MediaStore inserts.
 */
enum class TransferMode {
    FILE, MEDIASTORE;

    companion object {
        fun choose(sdk: Int, isManager: Boolean, isLegacy: Boolean): TransferMode = when {
            sdk <= 28 -> FILE
            sdk == 29 -> if (isLegacy) FILE else MEDIASTORE
            else -> if (isManager) FILE else MEDIASTORE
        }
    }
}
