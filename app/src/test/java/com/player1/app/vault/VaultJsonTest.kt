package com.player1.app.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultJsonTest {

    private fun entry(id: String = "id-1", name: String = "Film \"A\"\\ é中文 🎬\n.mp4") = VaultEntry(
        id = id, storedName = id, originalPath = "/storage/emulated/0/Movies/$name", relativePath = "Movies/",
        volumeName = "external_primary", displayName = name, mimeType = "video/mp4", sizeBytes = 5_000_000_000L,
        durationMs = 123_456L, width = 1920, height = 1080, dateAdded = 1_700_000_000_000L,
        dateModified = 1_700_000_001_000L, lockedAt = 1_700_000_002_000L, mediaStoreId = 42L,
        positionMs = 777L, subtitleConfigJson = "{\"addedPaths\":[\"/a b/c.srt\"],\"paddingDp\":16}"
    )

    @Test
    fun roundTripKeepsEveryField() {
        val index = VaultIndex(true, listOf(entry(), entry("id-2", "plain.mkv").copy(originalPath = null, mediaStoreId = null, subtitleConfigJson = null)))
        val parsed = VaultJson.parse(VaultJson.serialize(index))
        assertEquals(index, parsed)
    }

    @Test
    fun emptyIndexRoundTrips() {
        val parsed = VaultJson.parse(VaultJson.serialize(VaultIndex()))
        assertEquals(VaultIndex(false, emptyList()), parsed)
    }

    @Test
    fun unicodeAndControlCharactersSurvive() {
        val e = entry(name = "Да こんにちは \u0001 tab\t.mp4")
        val parsed = VaultJson.parse(VaultJson.serialize(VaultIndex(false, listOf(e))))!!
        assertEquals(e.displayName, parsed.entries[0].displayName)
    }

    @Test
    fun unknownFieldsAreIgnoredAndMissingFieldsDefault() {
        val json = """
            {"version":7,"future":{"x":[1,2,{"y":null}]},"migratedLegacy":true,"entries":[
              {"id":"a","storedName":"s","brandNew":"zzz","sizeBytes":12.0},
              {"storedName":"no-id"},
              {"id":"no-stored"},
              "garbage",
              {"id":"b","storedName":"t","displayName":"B.mp4","positionMs":5,"nested":{"k":[true,false]}}
            ]}
        """.trimIndent()
        val parsed = VaultJson.parse(json)!!
        assertTrue(parsed.migratedLegacy)
        assertEquals(listOf("a", "b"), parsed.entries.map { it.id })
        val a = parsed.entries[0]
        assertEquals("s", a.displayName)
        assertEquals(12L, a.sizeBytes)
        assertEquals(0L, a.positionMs)
        assertNull(a.mediaStoreId)
        assertNull(a.subtitleConfigJson)
        assertEquals(5L, parsed.entries[1].positionMs)
    }

    @Test
    fun missingFlagMeansNotMigrated() {
        assertFalse(VaultJson.parse("""{"version":1,"entries":[]}""")!!.migratedLegacy)
    }

    @Test
    fun corruptInputReturnsNull() {
        assertNull(VaultJson.parse(""))
        assertNull(VaultJson.parse("{\"entries\":["))
        assertNull(VaultJson.parse("[1,2]"))
        assertNull(VaultJson.parse("{\"a\":1} trailing"))
    }

    @Test
    fun vaultIds() {
        assertEquals("vault-abc", VaultIds.toVideoId("abc"))
        assertEquals("abc", VaultIds.entryId("vault-abc"))
        assertNull(VaultIds.entryId("12345"))
        assertNull(VaultIds.entryId("vault-"))
        assertTrue(VaultIds.isVaultId("vault-x"))
        assertFalse("12345".let(VaultIds::isVaultId))
    }
}
