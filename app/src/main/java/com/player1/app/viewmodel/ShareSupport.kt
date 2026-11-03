package com.player1.app.viewmodel

import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.player1.app.model.VideoItem

private const val ANY_VIDEO = "video/*"

/** One share carries at most this many videos: more risks a TransactionTooLargeException. */
const val MAX_SHARE_VIDEOS = 500

fun exceedsShareLimit(count: Int): Boolean = count > MAX_SHARE_VIDEOS

/** MIME type for a share of several types: the common one when they all agree, otherwise any video type. */
fun combinedShareMime(mimes: Collection<String>): String {
    val distinct = mimes.toSet()
    return if (distinct.size == 1) distinct.first() else ANY_VIDEO
}

/** MIME type of a video file from its extension; any video type when unknown or not a video type. */
fun shareMimeFor(extension: String): String {
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase())
    return if (mime != null && mime.startsWith("video/")) mime else ANY_VIDEO
}

/** The MediaStore content URI of a library video, or null for a vault id or anything that is not a MediaStore id. */
fun mediaStoreUri(videoId: String): Uri? =
    videoId.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it) }

/**
 * Opens the system share sheet for library videos: ACTION_SEND for one, ACTION_SEND_MULTIPLE for several, always with
 * MediaStore content URIs and a read grant (never a file path). Returns false when nothing is shareable. Vault videos
 * have no MediaStore id and are skipped by construction.
 */
fun shareLibraryVideos(context: Context, videos: List<VideoItem>): Boolean {
    val shareable = videos.filter { !it.isLocked }.mapNotNull { v -> mediaStoreUri(v.id)?.let { v to it } }
    if (shareable.isEmpty()) return false
    val uris = ArrayList(shareable.map { it.second })
    val mime = combinedShareMime(shareable.map { shareMimeFor(it.first.extension) })

    val send = Intent().apply {
        if (uris.size == 1) {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            action = Intent.ACTION_SEND_MULTIPLE
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        type = mime
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri(null, uris[0]).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
    }
    val chooser = Intent.createChooser(send, if (uris.size == 1) "Share video" else "Share videos")
    // The context may not be an activity (application context): the chooser then needs its own task
    if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
    return true
}
