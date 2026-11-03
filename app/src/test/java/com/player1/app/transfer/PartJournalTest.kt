package com.player1.app.transfer

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PartJournalTest {
    private val dir: File = Files.createTempDirectory("p1journal").toFile()
    private val file = File(dir, "parts.txt")

    @After fun cleanup() { dir.deleteRecursively() }

    @Test fun addRemoveAndSurviveReopen() {
        val j = PartJournal(file)
        j.add("/a/.x.mp4.p1part")
        j.add("uri:content://media/external/video/media/5")
        j.add("/a/.x.mp4.p1part")
        assertEquals(listOf("/a/.x.mp4.p1part", "uri:content://media/external/video/media/5"), PartJournal(file).entries())
        j.remove("/a/.x.mp4.p1part")
        assertEquals(listOf("uri:content://media/external/video/media/5"), PartJournal(file).entries())
        j.remove("uri:content://media/external/video/media/5")
        assertFalse(file.exists())
        assertEquals(emptyList<String>(), j.entries())
    }
}
