package com.player1.app.vault

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LegacyVaultMigrationTest {

    private class FakeVaultPrefs(val map: MutableMap<String, Any> = mutableMapOf()) : LegacyVaultPrefs {
        override fun getString(key: String) = map[key] as? String
        override fun getLong(key: String, default: Long) = map[key] as? Long ?: default
        override fun getInt(key: String, default: Int) = map[key] as? Int ?: default
        override fun allKeys(): Set<String> = map.keys.toSet()
        override fun remove(keys: Collection<String>) { keys.forEach { map.remove(it) } }
    }

    private class FakeSettings(
        val positions: MutableMap<String, Long> = mutableMapOf(),
        val subs: MutableMap<String, String> = mutableMapOf()
    ) : LegacySettingsPrefs {
        var removedNames: Collection<String>? = null
        override fun lastPosition(name: String) = positions[name]
        override fun subtitleConfigJson(name: String) = subs[name]
        override fun removeVaultData(names: Collection<String>) {
            removedNames = names
            names.forEach { positions.remove(it); subs.remove(it) }
        }
    }

    private class FakeTarget(var failCommit: Boolean = false) : MigrationTarget {
        override var migratedLegacy = false
        val list = mutableListOf<VaultEntry>()
        override fun entries(): List<VaultEntry> = list.toList()
        override suspend fun commitMigration(newEntries: List<VaultEntry>) {
            if (failCommit) throw java.io.IOException("disk full")
            list += newEntries
            migratedLegacy = true
        }
    }

    private lateinit var dir: File
    private var counter = 0
    private val mime = { ext: String -> if (ext == "mkv") "video/x-matroska" else if (ext == "mp4") "video/mp4" else null }
    private val ids = { "uuid-${counter++}" }

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("vault-test").toFile()
        counter = 0
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun vaultFile(name: String, content: String = "data"): File = File(dir, name).also { it.writeText(content) }

    private fun migrate(prefs: FakeVaultPrefs, settings: FakeSettings, target: FakeTarget) =
        runBlocking { LegacyVaultMigration.migrate(dir, prefs, settings, target, mime, ids) }

    @Test
    fun displayNameStripsStampPrefix() {
        assertEquals("My Movie.mp4", LegacyVaultMigration.legacyDisplayName(".1700000000000_3_My Movie.mp4"))
        assertEquals("фильм 中文.mkv", LegacyVaultMigration.legacyDisplayName(".12_0_фильм 中文.mkv"))
        assertEquals("plain.mp4", LegacyVaultMigration.legacyDisplayName("plain.mp4"))
        assertEquals("hidden.mp4", LegacyVaultMigration.legacyDisplayName(".hidden.mp4"))
        assertEquals("_x.mp4", LegacyVaultMigration.legacyDisplayName(".5_5__x.mp4"))
    }

    @Test
    fun migratesFilesMetadataPositionsAndSubtitles() {
        val stored = ".1700000000123_0_Holiday trip é.mp4"
        val file = vaultFile(stored, "0123456789")
        val prefs = FakeVaultPrefs(
            mutableMapOf(
                "orig_path_$stored" to "/storage/emulated/0/Movies/Trips/Holiday trip é.mp4",
                "duration_$stored" to 90_000L, "width_$stored" to 1280, "height_$stored" to 720,
                "size_$stored" to 4242L, "date_$stored" to 1_650_000_000_000L,
                "vault_pin" to "hash", "vault_security_answer" to "hash2", "vault_failures" to 2, "vault_locked_until" to 5L
            )
        )
        val settings = FakeSettings(mutableMapOf(stored to 33_000L), mutableMapOf(stored to "{\"paddingDp\":20}"))
        val target = FakeTarget()

        migrate(prefs, settings, target)

        val e = target.list.single()
        assertTrue(target.migratedLegacy)
        assertEquals("uuid-0", e.id)
        assertEquals(stored, e.storedName)
        assertEquals("Holiday trip é.mp4", e.displayName)
        assertEquals("/storage/emulated/0/Movies/Trips/Holiday trip é.mp4", e.originalPath)
        assertEquals("video/mp4", e.mimeType)
        assertEquals(4242L, e.sizeBytes)
        assertEquals(90_000L, e.durationMs)
        assertEquals(1280, e.width)
        assertEquals(720, e.height)
        assertEquals(1_650_000_000_000L, e.dateAdded)
        assertEquals(1700000000123L, e.lockedAt)
        assertEquals(33_000L, e.positionMs)
        assertEquals("{\"paddingDp\":20}", e.subtitleConfigJson)
        // no rename: the file is untouched
        assertTrue(file.exists())
        // old keys gone, PIN keys kept
        assertEquals(setOf("vault_pin", "vault_security_answer", "vault_failures", "vault_locked_until"), prefs.map.keys)
        assertEquals(listOf(stored), settings.removedNames!!.toList())
        assertNull(settings.positions[stored])
    }

    @Test
    fun adoptsUnknownFilesWithoutMetadata() {
        vaultFile("orphan.mkv", "abc")
        vaultFile(".nomedia", "")
        vaultFile("index.json", "{}")
        vaultFile("index.json.bak", "{}")
        vaultFile("ops.json", "{}")
        File(dir, "thumbs").mkdirs()
        val target = FakeTarget()

        migrate(FakeVaultPrefs(), FakeSettings(), target)

        val e = target.list.single()
        assertEquals("orphan.mkv", e.storedName)
        assertEquals("orphan.mkv", e.displayName)
        assertNull(e.originalPath)
        assertEquals("video/x-matroska", e.mimeType)
        assertEquals(3L, e.sizeBytes)
        assertEquals(0L, e.positionMs)
    }

    @Test
    fun partWithExistingOriginalIsDiscarded() {
        val original = File.createTempFile("orig", ".mp4").also { it.writeText("x") }
        try {
            val name = ".1_0_a.mp4"
            vaultFile(name + ".part", "copy")
            val prefs = FakeVaultPrefs(mutableMapOf("orig_path_$name" to original.absolutePath))
            val target = FakeTarget()

            migrate(prefs, FakeSettings(), target)

            assertTrue(target.list.isEmpty())
            assertFalse(File(dir, name + ".part").exists())
            assertFalse(File(dir, name).exists())
        } finally {
            original.delete()
        }
    }

    @Test
    fun partWithoutOriginalIsCommitted() {
        val name = ".1_0_gone.mp4"
        vaultFile(name + ".part", "copy")
        val prefs = FakeVaultPrefs(mutableMapOf("orig_path_$name" to "/nonexistent/gone.mp4"))
        val target = FakeTarget()

        migrate(prefs, FakeSettings(), target)

        assertEquals(name, target.list.single().storedName)
        assertEquals("/nonexistent/gone.mp4", target.list.single().originalPath)
        assertTrue(File(dir, name).exists())
        assertFalse(File(dir, name + ".part").exists())
    }

    @Test
    fun indexWriteFailureLeavesOldKeysAndFiles() {
        val stored = ".1_0_keep.mp4"
        vaultFile(stored)
        val prefs = FakeVaultPrefs(mutableMapOf("orig_path_$stored" to "/x/keep.mp4", "vault_pin" to "h"))
        val settings = FakeSettings(mutableMapOf(stored to 9_000L))
        val target = FakeTarget(failCommit = true)

        try {
            migrate(prefs, settings, target)
            org.junit.Assert.fail("expected the commit failure to propagate")
        } catch (_: java.io.IOException) {
        }

        assertFalse(target.migratedLegacy)
        assertTrue(File(dir, stored).exists())
        assertEquals(setOf("orig_path_$stored", "vault_pin"), prefs.map.keys)
        assertEquals(9_000L, settings.positions[stored])
        assertNull(settings.removedNames)
    }

    @Test
    fun secondRunIsIdempotent() {
        val stored = ".1_0_a.mp4"
        vaultFile(stored)
        val prefs = FakeVaultPrefs(mutableMapOf("orig_path_$stored" to "/x/a.mp4"))
        val target = FakeTarget()

        migrate(prefs, FakeSettings(), target)
        vaultFile("new-after-migration.mp4")
        migrate(prefs, FakeSettings(), target)

        assertEquals(1, target.list.size)
        assertEquals(1, counter)
    }

    @Test
    fun alreadyMigratedStillSweepsLeftoverKeysButNotPin() {
        val target = FakeTarget().also { it.migratedLegacy = true }
        val prefs = FakeVaultPrefs(mutableMapOf("duration_x" to 1L, "orig_path_x" to "p", "date_x" to 2L, "vault_pin" to "h"))

        migrate(prefs, FakeSettings(), target)

        assertEquals(setOf("vault_pin"), prefs.map.keys)
        assertTrue(target.list.isEmpty())
    }
}
