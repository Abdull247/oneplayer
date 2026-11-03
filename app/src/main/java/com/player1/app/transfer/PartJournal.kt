package com.player1.app.transfer

import java.io.File

/**
 * The partial files a copy has in flight, one entry per line, so a process kill mid-copy can be cleaned up on the next
 * start. Entries are file paths or "uri:<content uri>" (a pending MediaStore row or a SAF document). Blocking file I/O.
 */
class PartJournal(private val file: File) {
    private val lock = Any()

    fun add(entry: String) = synchronized(lock) {
        val entries = read()
        if (entry !in entries) write(entries + entry)
    }

    fun remove(entry: String) = synchronized(lock) {
        val entries = read()
        if (entry in entries) write(entries - entry)
    }

    fun entries(): List<String> = synchronized(lock) { read() }

    fun clear() = synchronized(lock) { file.delete() }

    private fun read(): List<String> =
        try { if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList() } catch (_: Exception) { emptyList() }

    private fun write(entries: List<String>) {
        try {
            if (entries.isEmpty()) {
                file.delete()
                return
            }
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(entries.joinToString("\n"))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: Exception) {
            // The journal is best effort: a missed entry only means a leftover hidden partial file
        }
    }
}
