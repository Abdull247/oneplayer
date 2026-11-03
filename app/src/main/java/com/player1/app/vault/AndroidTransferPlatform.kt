package com.player1.app.vault

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import com.player1.app.service.ThumbnailGenerator
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/** The real device implementation of [TransferPlatform]. Logs error classes only, never paths or names. */
class AndroidTransferPlatform(
    private val context: Context,
    private val thumbnails: ThumbnailGenerator,
    private val settings: com.player1.app.repository.SettingsRepository
) : TransferPlatform {

    private val resolver get() = context.contentResolver

    override fun currentMode(): TransferMode {
        val sdk = Build.VERSION.SDK_INT
        val isManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else false
        val isLegacy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Environment.isExternalStorageLegacy() else false
        return TransferMode.choose(sdk, isManager, isLegacy)
    }

    private fun uriFor(mediaStoreId: Long): Uri =
        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaStoreId)

    override fun lookupLocation(mediaStoreId: Long?): Pair<String?, String?> {
        if (mediaStoreId == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null to null
        return try {
            resolver.query(
                uriFor(mediaStoreId),
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null } ?: (null to null)
        } catch (e: Exception) {
            Log.w(TAG, "Location lookup failed: ${e.javaClass.simpleName}")
            null to null
        }
    }

    private class FileSource(override val input: FileInputStream, override val size: Long, private val pfd: ParcelFileDescriptor?) : TransferSource {
        override fun close() {
            try { input.close() } finally { pfd?.close() }
        }
    }

    override fun openSource(item: TransferItem, mode: TransferMode): TransferSource? {
        if (mode == TransferMode.FILE) {
            val file = File(item.srcPath ?: return null)
            if (!file.isFile) return null
            val input = FileInputStream(file)
            return FileSource(input, file.length(), null)
        }
        val id = item.mediaStoreId ?: return null
        val pfd = try {
            resolver.openFileDescriptor(uriFor(id), "r")
        } catch (_: java.io.FileNotFoundException) {
            null
        } ?: return null
        // Size comes from the open descriptor, never from the (possibly stale) MediaStore SIZE column
        return FileSource(FileInputStream(pfd.fileDescriptor), pfd.statSize, pfd)
    }

    override fun sourceExists(item: TransferItem, mode: TransferMode): Boolean {
        if (mode == TransferMode.FILE) return item.srcPath?.let { File(it).exists() } == true
        val id = item.mediaStoreId ?: return false
        return try {
            resolver.query(uriFor(id), arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count > 0 } == true
        } catch (_: Exception) {
            false
        }
    }

    override fun sourceDeletable(item: TransferItem, mode: TransferMode): Boolean {
        if (mode == TransferMode.FILE) return true
        // API 29 without legacy storage: every delete would need its own consent dialog, which a background service cannot show
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val id = item.mediaStoreId ?: return false
        return context.checkUriPermission(
            uriFor(id), android.os.Process.myPid(), android.os.Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    override fun deleteSource(item: TransferItem, mode: TransferMode): Boolean {
        val uri = item.mediaStoreId?.let(::uriFor)
        var rows = 0
        try {
            if (uri != null) rows = resolver.delete(uri, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Source delete failed: ${e.javaClass.simpleName}")
        }
        if (mode == TransferMode.FILE) {
            val file = item.srcPath?.let(::File)
            if (rows == 0 && file != null && file.exists()) {
                try { file.delete() } catch (_: SecurityException) {}
            }
            return file == null || !file.exists()
        }
        return rows > 0 || !sourceExists(item, mode)
    }

    override fun onLocked(entry: VaultEntry) {
        // Below API 30 the MediaStore row does not follow a renamed file: drop the stale row of the old path.
        // On API 30+ the row moves with the file (and the scan of the old path tidies up), so it is left alone
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && entry.location == VaultLocation.SHARED &&
            entry.mediaStoreId != null && entry.originalPath?.let { !File(it).exists() } == true
        ) {
            try { resolver.delete(uriFor(entry.mediaStoreId), null, null) } catch (e: Exception) {
                Log.w(TAG, "Stale row delete failed: ${e.javaClass.simpleName}")
            }
        }
        entry.mediaStoreId?.let {
            thumbnails.deleteLibraryThumbnail(it.toString())
            // The remembered audio track belongs to the library video; vault videos never keep one
            settings.clearAudioPref(it.toString())
            settings.clearExternalAudio(it.toString())
        }
        coil.Coil.imageLoader(context).memoryCache?.clear()
    }

    override fun onUnlocked(entry: VaultEntry) {
        val videoId = VaultIds.toVideoId(entry.id)
        val cache = context.cacheDir
        thumbnails.deleteVaultThumbnail(videoId)
        File(File(cache, "video_subtitles"), videoId).deleteRecursively()
        cache.listFiles { f -> f.name.startsWith("temp_sync_${videoId}_") }?.forEach { it.delete() }
    }

    @Suppress("DEPRECATION")
    override fun defaultUnlockDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Player1")

    @Suppress("DEPRECATION")
    override fun mediaStoreRoot(): File = Environment.getExternalStorageDirectory()

    private class MediaStoreTarget(
        private val resolver: android.content.ContentResolver,
        private val uriValue: Uri,
        private val pfd: ParcelFileDescriptor
    ) : PendingTarget {
        override val uri: String = uriValue.toString()
        override val output = FileOutputStream(pfd.fileDescriptor)

        override fun commit(): Boolean = try {
            resolver.update(uriValue, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) > 0
        } catch (_: Exception) {
            false
        }

        override fun abort() {
            try { resolver.delete(uriValue, null, null) } catch (_: Exception) {}
        }

        override fun close() {
            try { output.close() } finally { pfd.close() }
        }
    }

    override fun createPendingTarget(entry: VaultEntry): PendingTarget? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val name = entry.originalPath?.let { File(it).name }?.takeIf { it.isNotBlank() } ?: entry.displayName
        val mime = entry.mimeType
        val preferred = relativePathFor(entry)
        val volume = volumeFor(entry.volumeName)
        for (path in listOf(preferred, FALLBACK_RELATIVE_PATH).distinct()) {
            val uri = try {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, path)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                resolver.insert(MediaStore.Video.Media.getContentUri(volume), values)
            } catch (e: Exception) {
                Log.w(TAG, "Insert failed: ${e.javaClass.simpleName}")
                null
            } ?: continue
            val pfd = try {
                resolver.openFileDescriptor(uri, "w")
            } catch (_: Exception) {
                null
            }
            if (pfd == null) {
                try { resolver.delete(uri, null, null) } catch (_: Exception) {}
                continue
            }
            return MediaStoreTarget(resolver, uri, pfd)
        }
        return null
    }

    private fun volumeFor(volumeName: String?): String {
        if (volumeName == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return MediaStore.VOLUME_EXTERNAL_PRIMARY
        return if (volumeName in MediaStore.getExternalVolumeNames(context)) volumeName else MediaStore.VOLUME_EXTERNAL_PRIMARY
    }

    /** The original folder when its top-level directory is one MediaStore accepts, otherwise Movies/Player1/. */
    @Suppress("DEPRECATION", "SdCardPath")
    private fun relativePathFor(entry: VaultEntry): String {
        entry.relativePath?.takeIf { it.isNotBlank() }?.let { rel ->
            val trimmed = rel.trim('/')
            return if (trimmed.isNotEmpty() && trimmed.substringBefore('/') in ALLOWED_TOP_LEVEL_DIRS) "$trimmed/" else FALLBACK_RELATIVE_PATH
        }
        val parent = entry.originalPath?.takeIf { it.isNotBlank() }?.let { File(it).parent } ?: return FALLBACK_RELATIVE_PATH
        val roots = listOf(Environment.getExternalStorageDirectory().absolutePath, "/storage/emulated/0", "/sdcard")
        val root = roots.firstOrNull { parent == it || parent.startsWith("$it/") } ?: return FALLBACK_RELATIVE_PATH
        val relative = parent.removePrefix(root).trim('/')
        if (relative.isEmpty()) return FALLBACK_RELATIVE_PATH
        return if (relative.substringBefore('/') in ALLOWED_TOP_LEVEL_DIRS) "$relative/" else FALLBACK_RELATIVE_PATH
    }

    @Suppress("DEPRECATION") // setIncludePending is the only option on API 29
    override fun queryTarget(uri: String): TargetInfo {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return TargetInfo(false, false, 0L)
        return try {
            val projection = arrayOf(MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.SIZE)
            val queryUri = MediaStore.setIncludePending(Uri.parse(uri))
            resolver.query(queryUri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) TargetInfo(true, c.getInt(0) == 1, c.getLong(1)) else null
            } ?: TargetInfo(false, false, 0L)
        } catch (e: Exception) {
            Log.w(TAG, "Target query failed: ${e.javaClass.simpleName}")
            TargetInfo(false, false, 0L)
        }
    }

    override fun deleteTarget(uri: String) {
        try { resolver.delete(Uri.parse(uri), null, null) } catch (e: Exception) {
            Log.w(TAG, "Target delete failed: ${e.javaClass.simpleName}")
        }
    }

    @Suppress("DEPRECATION")
    override fun sameVolumeAsSharedVault(srcPath: String?): Boolean {
        if (srcPath == null) return false
        return try {
            val root = Environment.getExternalStorageDirectory().canonicalPath
            File(srcPath).canonicalPath.startsWith("$root/")
        } catch (_: java.io.IOException) {
            false
        }
    }

    override suspend fun scanFiles(paths: List<String>) {
        if (paths.isEmpty()) return
        withTimeoutOrNull(SCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private companion object {
        const val TAG = "VaultTransfer"
        const val FALLBACK_RELATIVE_PATH = "Movies/Player1/"
        const val SCAN_TIMEOUT_MS = 30_000L
        val ALLOWED_TOP_LEVEL_DIRS = setOf("DCIM", "Movies", "Download", "Pictures")
    }
}
