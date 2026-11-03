package com.player1.app.service

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.player1.app.vault.VaultIds
import com.player1.app.vault.VaultSessionRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generates library thumbnails for the video list.
 * Seek preview is the player itself in scrubbing mode (see docs/SEEK_PREVIEW.md).
 */
class ThumbnailGenerator(private val context: Context) {

    // Bounds concurrent decodes so fast scrolling cannot spawn an unbounded number of retrievers.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(2)

    // While a player exists one decode at a time (the hardware decoder and the CPU are the player's); set by the application
    @Volatile
    var decodeThrottled = false
    private val throttledGate = Semaphore(1)

    private val cacheRoot get() = File(context.cacheDir, "video_thumbnails")
    private val vaultThumbsDir get() = File(File(context.filesDir, "hidden_vault"), "thumbs")

    /** The cache folder of a video; it is created only when a thumbnail is written. */
    fun getThumbnailDir(videoId: String): File = File(cacheRoot, videoId)

    /** Removes the library's cached thumbnail folder of a MediaStore video (it just moved into the vault). */
    fun deleteLibraryThumbnail(mediaStoreId: String) {
        File(cacheRoot, mediaStoreId).deleteRecursively()
    }

    /** Removes the private thumbnail of a vault video ("vault-<uuid>") that left the vault. */
    fun deleteVaultThumbnail(vaultVideoId: String) {
        val entryId = VaultIds.entryId(vaultVideoId) ?: return
        File(vaultThumbsDir, "$entryId.jpg").delete()
        File(vaultThumbsDir, "$entryId.jpg.tmp").delete()
        // Also folders an older build cached under the vault id
        File(cacheRoot, vaultVideoId).deleteRecursively()
    }

    /** Deletes every cached library thumbnail. The private vault thumbnails are in another directory and stay. */
    fun clearLibraryThumbnails() {
        cacheRoot.deleteRecursively()
    }

    /** Deletes cached thumbnail folders that are not named by a MediaStore id (leftovers named after vault videos). */
    fun sweepLeakedThumbnails() {
        cacheRoot.listFiles()?.forEach { f ->
            if (VaultSessionRules.isLeakedThumbnailDirName(f.name)) f.deleteRecursively()
        }
    }

    /** [refreshEpoch] only matters for a file that is not cached yet; vault thumbnails always use the original frame. */
    suspend fun getOrCreateLibraryThumbnail(videoId: String, videoPath: String, refreshEpoch: Int = 0): File? {
        // Vault thumbnails live inside the private vault directory, never in the shared cache
        val vaultEntryId = VaultIds.entryId(videoId)
        val dir = if (vaultEntryId != null) vaultThumbsDir else getThumbnailDir(videoId)
        val fileName = if (vaultEntryId != null) "$vaultEntryId.jpg" else "library_thumb.jpg"
        val file = File(dir, fileName)
        // Only complete files ever exist under this name (written via temp file + rename).
        // A cache hit is answered on the plain IO pool, without waiting for a slot of the decode dispatcher.
        val cached = withContext(Dispatchers.IO) { file.exists() && file.length() > 0 }
        if (cached) return file
        val throttled = decodeThrottled
        if (throttled) throttledGate.acquire()
        try {
            return withContext(decodeDispatcher) { decodeThumbnail(videoId, videoPath, refreshEpoch, vaultEntryId, dir, fileName, file) }
        } finally {
            if (throttled) throttledGate.release()
        }
    }

    private fun decodeThumbnail(
        videoId: String, videoPath: String, refreshEpoch: Int, vaultEntryId: String?, dir: File, fileName: String, file: File
    ): File? {
        dir.mkdirs()
        val retriever = MediaMetadataRetriever()
        var bitmap: Bitmap? = null
        val tmp = File(dir, "$fileName.tmp")
        try {
            if (videoPath.startsWith("content://") || videoPath.startsWith("file://")) {
                retriever.setDataSource(context, Uri.parse(videoPath))
            } else {
                retriever.setDataSource(videoPath)
            }
            val durationMs = if (vaultEntryId == null && refreshEpoch > 0) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } else 0L
            val chosenUs = thumbnailFrameTimeUs(videoId, if (vaultEntryId == null) refreshEpoch else 0, durationMs)
            // Fall back to the 1 s frame, then the start (very short clips have no frame at 1 s)
            bitmap = extractScaledFrame(retriever, chosenUs)
                ?: (if (chosenUs != DefaultThumbnailTimeUs) extractScaledFrame(retriever, DefaultThumbnailTimeUs) else null)
                ?: extractScaledFrame(retriever, 0L)
            if (bitmap != null) {
                FileOutputStream(tmp).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)) {
                        throw java.io.IOException("JPEG compress failed")
                    }
                }
                if (file.exists()) file.delete()
                if (tmp.renameTo(file)) return file
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("ThumbnailGenerator", "Thumbnail failed: ${e.javaClass.simpleName}")
        } finally {
            bitmap?.recycle()
            if (tmp.exists()) tmp.delete()
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
        return null
    }

    private fun extractScaledFrame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val srcW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val srcH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val w = if (rotation == 90 || rotation == 270) srcH else srcW
        val h = if (rotation == 90 || rotation == 270) srcW else srcH

        if (w <= 0 || h <= 0) return retriever.getFrameAtTime(timeUs, option)

        val scale = minOf(1f, MAX_EDGE_PX.toFloat() / maxOf(w, h))
        val tw = maxOf(1, (w * scale).toInt())
        val th = maxOf(1, (h * scale).toInt())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return retriever.getScaledFrameAtTime(timeUs, option, tw, th)
        }
        val full = retriever.getFrameAtTime(timeUs, option) ?: return null
        if (full.width <= tw && full.height <= th) return full
        val scaled = Bitmap.createScaledBitmap(full, tw, th, true)
        if (scaled !== full) full.recycle()
        return scaled
    }

    private companion object {
        const val MAX_EDGE_PX = 512
    }
}
