package com.player1.app.transfer

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FileCopyCoreTest {
    private val root: File = Files.createTempDirectory("p1copy").toFile()
    private val src = File(root, "src").apply { mkdirs() }
    private val dst = File(root, "dst")

    @After fun cleanup() { root.deleteRecursively() }

    private fun video(name: String = "clip.mp4", bytes: Int = 3_000_000): File =
        File(src, name).also { f -> f.writeBytes(ByteArray(bytes) { (it % 251).toByte() }) }

    @Test fun copyCreatesTheFolderKeepsContentAndTime() = runBlocking {
        val v = video().also { it.setLastModified(1_600_000_000_000L) }
        val out = FileCopyCore.copyInto(v, dst)
        assertEquals(File(dst, "clip.mp4"), out)
        assertArrayEquals(v.readBytes(), out.readBytes())
        assertEquals(1_600_000_000_000L, out.lastModified())
        assertTrue(v.exists())
        assertEquals(listOf("clip.mp4"), dst.list()!!.toList())
    }

    @Test fun copyNeverOverwritesAndNumbersTheName() = runBlocking {
        dst.mkdirs()
        File(dst, "clip.mp4").writeText("precious")
        File(dst, "CLIP (1).mp4").writeText("also precious")
        val out = FileCopyCore.copyInto(video(), dst)
        assertEquals("clip (2).mp4", out.name)
        assertEquals("precious", File(dst, "clip.mp4").readText())
        assertEquals("also precious", File(dst, "CLIP (1).mp4").readText())
    }

    @Test fun journalBracketsThePartialFile() = runBlocking {
        val seen = ArrayList<String>()
        var gone = 0
        FileCopyCore.copyInto(video(), dst, onTemp = { seen += it.name }, onTempGone = { gone++ })
        assertEquals(1, seen.size)
        assertTrue(seen[0].startsWith(".") && seen[0].endsWith(FileCopyCore.PART_SUFFIX))
        assertEquals(1, gone)
    }

    @Test fun cancelRemovesThePartialAndKeepsTheSource() {
        val v = video(bytes = 6_000_000)
        var chunks = 0
        var gone = 0
        try {
            runBlocking {
                FileCopyCore.copyInto(v, dst, onTempGone = { gone++ }, checkCancel = { if (++chunks == 3) throw UserCancelled() })
            }
            fail("expected cancel")
        } catch (e: UserCancelled) {
            // expected
        }
        assertEquals(1, gone)
        assertEquals(emptyList<String>(), dst.list()!!.toList())
        assertTrue(v.exists())
        assertEquals(6_000_000L, v.length())
    }

    @Test fun failureRemovesThePartial() {
        val v = video()
        try {
            runBlocking { FileCopyCore.copyInto(v, dst, onBytes = { throw IOException("disk full") }) }
            fail("expected failure")
        } catch (e: IOException) {
            assertEquals("disk full", e.message)
        }
        assertEquals(emptyList<String>(), dst.list()!!.toList())
        assertTrue(v.exists())
    }

    @Test fun renameMovesWithoutCopyAndKeepsExistingFiles() {
        dst.mkdirs()
        File(dst, "clip.mp4").writeText("other")
        val v = video()
        val moved = FileCopyCore.renameInto(v, dst)
        assertNotNull(moved)
        assertEquals("clip (1).mp4", moved!!.name)
        assertFalse(v.exists())
        assertEquals("other", File(dst, "clip.mp4").readText())
        assertEquals(3_000_000L, moved.length())
    }

    @Test fun renameIntoAFileInsteadOfAFolderFailsCleanly() {
        val blocker = File(root, "file").apply { writeText("x") }
        val v = video()
        assertNull(FileCopyCore.renameInto(v, blocker))
        assertTrue(v.exists())
    }

    @Test fun freeNameIgnoresCase() {
        dst.mkdirs()
        File(dst, "A.MP4").writeText("x")
        assertEquals("a (1).mp4", FileCopyCore.freeName(dst, "a.mp4"))
    }
}
