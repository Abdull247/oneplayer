package com.player1.app.vault

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** An opened library original. [size] is read from the open file, never from MediaStore. */
interface TransferSource : Closeable {
    val input: FileInputStream
    val size: Long
}

/** A MediaStore row (IS_PENDING=1) being written during an unlock in MEDIASTORE mode. */
interface PendingTarget : Closeable {
    val uri: String
    val output: FileOutputStream
    /** Publishes the row (IS_PENDING=0). */
    fun commit(): Boolean
    /** Deletes the row. */
    fun abort()
}

/** What is at a journaled MediaStore target. */
data class TargetInfo(val exists: Boolean, val pending: Boolean, val size: Long)

/**
 * Everything the engine needs from Android. Kept behind an interface so the engine runs in JVM tests with plain
 * files. All methods are blocking and called on Dispatchers.IO, except [scanFiles].
 */
interface TransferPlatform {
    fun currentMode(): TransferMode

    /** RELATIVE_PATH and VOLUME_NAME of a library video (API 29+), recorded into the entry at lock time. */
    fun lookupLocation(mediaStoreId: Long?): Pair<String?, String?>

    /** Opens the original for reading, or null if it is gone. */
    fun openSource(item: TransferItem, mode: TransferMode): TransferSource?

    fun sourceExists(item: TransferItem, mode: TransferMode): Boolean

    /** False when the original cannot be removed after copying (no write grant, API 29 without legacy storage). Checked before any byte is copied. */
    fun sourceDeletable(item: TransferItem, mode: TransferMode): Boolean

    /** Deletes the library original. Returns true only when it is gone afterwards; false when refused or failed. */
    fun deleteSource(item: TransferItem, mode: TransferMode): Boolean

    /** The original left the library: drop its cached library thumbnail and in-memory images. */
    fun onLocked(entry: VaultEntry)

    /** The entry left the vault: drop its vault thumbnail, subtitle and sync caches. */
    fun onUnlocked(entry: VaultEntry)

    /** FILE mode fallback folder when the original folder is unusable (Movies/Player1). */
    fun defaultUnlockDir(): File

    /** A folder on the volume that MediaStore inserts land on, for the free-space check. */
    fun mediaStoreRoot(): File

    /** MEDIASTORE mode: inserts a pending row for [entry]. Null when the insert is refused. */
    fun createPendingTarget(entry: VaultEntry): PendingTarget?

    fun queryTarget(uri: String): TargetInfo

    fun deleteTarget(uri: String)

    /**
     * FILE mode: true when [srcPath] is on the same volume as the shared vault directory, so locking may try a
     * File.renameTo instead of a copy. A rename that still fails falls back to the copy path.
     */
    fun sameVolumeAsSharedVault(srcPath: String?): Boolean = false

    /** FILE mode: makes the media scanner index [paths] and returns when it has finished. */
    suspend fun scanFiles(paths: List<String>)
}
