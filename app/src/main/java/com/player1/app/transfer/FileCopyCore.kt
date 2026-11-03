package com.player1.app.transfer

import com.player1.app.vault.ConflictNames
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** The user pressed Cancel: the current file is rolled back and the rest are not started. */
class UserCancelled : kotlinx.coroutines.CancellationException("Cancelled by the user")

/** Plain java.io copy/move of one file. No Android types, so it is unit tested on the JVM. */
object FileCopyCore {
    const val PART_SUFFIX = ".p1part"
    private const val BUFFER_BYTES = 1 shl 20

    /** Free name in [dir] for [wanted] ("name (1).ext" on a clash). Case-insensitive: FAT and sdcardfs ignore case. */
    fun freeName(dir: File, wanted: String): String {
        val taken = dir.list()?.mapTo(HashSet()) { it.lowercase() } ?: emptySet<String>()
        return ConflictNames.unique(wanted) { it.lowercase() in taken }
    }

    /**
     * Moves [src] into [destDir] with File.renameTo (instant on the same filesystem). Never overwrites: a clash gets a
     * free name. Returns the new file, or null when the rename is not possible (another volume).
     */
    fun renameInto(src: File, destDir: File, wantedName: String = src.name): File? {
        if (!destDir.isDirectory && !destDir.mkdirs() && !destDir.isDirectory) return null
        val target = File(destDir, freeName(destDir, wantedName))
        return if (src.renameTo(target)) target else null
    }

    /**
     * Copies [src] into [destDir] without overwriting anything: writes `.name.p1part`, syncs, checks the size, then renames
     * it to a free name and keeps the source's modified time. A failure or cancel removes the partial file. [onTemp] and
     * [onTempGone] bracket the partial file's life (the crash journal); [checkCancel] throws to stop between chunks.
     */
    suspend fun copyInto(
        src: File,
        destDir: File,
        wantedName: String = src.name,
        onTemp: (File) -> Unit = {},
        onTempGone: (File) -> Unit = {},
        checkCancel: () -> Unit = {},
        onBytes: (Int) -> Unit = {}
    ): File {
        if (!destDir.isDirectory && !destDir.mkdirs() && !destDir.isDirectory) throw IOException("Cannot create folder")
        val temp = File(destDir, ".${freeName(destDir, wantedName)}$PART_SUFFIX")
        temp.delete()
        onTemp(temp)
        try {
            val expected = src.length()
            val copied = FileInputStream(src).use { input ->
                FileOutputStream(temp).use { output ->
                    val n = copyStream(input, output, checkCancel, onBytes)
                    output.flush()
                    output.fd.sync()
                    n
                }
            }
            if (copied != expected || temp.length() != expected) throw IOException("Size mismatch")
            // The name may have been taken while the bytes were copied
            val target = File(destDir, freeName(destDir, wantedName))
            if (!temp.renameTo(target)) throw IOException("Cannot finish the copy")
            target.setLastModified(src.lastModified())
            return target
        } catch (t: Throwable) {
            temp.delete()
            throw t
        } finally {
            onTempGone(temp)
        }
    }

    /** Streams [input] to [output] in 1 MB chunks; stops (throws) when the coroutine or [checkCancel] says so. Returns the bytes copied. */
    suspend fun copyStream(input: InputStream, output: OutputStream, checkCancel: () -> Unit = {}, onBytes: (Int) -> Unit = {}): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            checkCancel()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
            total += n
            onBytes(n)
        }
        return total
    }
}
