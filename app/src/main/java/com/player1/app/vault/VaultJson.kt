package com.player1.app.vault

/** The whole vault index as stored in `index.json`. */
data class VaultIndex(
    val migratedLegacy: Boolean = false,
    val entries: List<VaultEntry> = emptyList()
)

/**
 * Pure (de)serialisation of the vault index, free of Android classes so it runs in JVM tests.
 * Format: `{"version":1,"migratedLegacy":false,"entries":[{...}]}`. Unknown fields are ignored and
 * missing fields get defaults; an entry without an id or stored name is dropped.
 */
object VaultJson {
    const val VERSION = 1

    fun serialize(index: VaultIndex): String {
        val sb = StringBuilder(256 + index.entries.size * 384)
        sb.append("{\"version\":").append(VERSION)
        sb.append(",\"migratedLegacy\":").append(index.migratedLegacy)
        sb.append(",\"entries\":[")
        index.entries.forEachIndexed { i, e ->
            if (i > 0) sb.append(',')
            writeEntry(sb, e)
        }
        sb.append("]}")
        return sb.toString()
    }

    /** Returns null when [text] is not a JSON object (corrupt file). */
    fun parse(text: String): VaultIndex? {
        val root = try {
            Parser(text).parseDocument()
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (root !is Map<*, *>) return null
        val migrated = root["migratedLegacy"] as? Boolean ?: false
        val entries = (root["entries"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::toEntry) }
        return VaultIndex(migrated, entries)
    }

    /** Raw JSON tree (Map / List / String / Long / Double / Boolean / null). Throws IllegalArgumentException when malformed. */
    internal fun parseTree(text: String): Any? = Parser(text).parseDocument()

    internal fun readLong(m: Map<*, *>, key: String): Long? = m.long(key)

    internal fun toEntry(m: Map<*, *>): VaultEntry? {
        val id = (m["id"] as? String)?.takeIf { it.isNotEmpty() } ?: return null
        val storedName = (m["storedName"] as? String)?.takeIf { it.isNotEmpty() } ?: return null
        return VaultEntry(
            id = id,
            storedName = storedName,
            originalPath = m["originalPath"] as? String,
            relativePath = m["relativePath"] as? String,
            volumeName = m["volumeName"] as? String,
            displayName = (m["displayName"] as? String)?.takeIf { it.isNotEmpty() } ?: storedName,
            mimeType = (m["mimeType"] as? String)?.takeIf { it.isNotEmpty() } ?: "video/mp4",
            sizeBytes = m.long("sizeBytes") ?: 0L,
            durationMs = m.long("durationMs") ?: 0L,
            width = m.long("width")?.toInt() ?: 0,
            height = m.long("height")?.toInt() ?: 0,
            dateAdded = m.long("dateAdded") ?: 0L,
            dateModified = m.long("dateModified") ?: 0L,
            lockedAt = m.long("lockedAt") ?: 0L,
            mediaStoreId = m.long("mediaStoreId"),
            positionMs = m.long("positionMs") ?: 0L,
            subtitleConfigJson = m["subtitleConfigJson"] as? String,
            location = if (m["location"] == VaultLocation.SHARED.name) VaultLocation.SHARED else VaultLocation.PRIVATE
        )
    }

    private fun Map<*, *>.long(key: String): Long? = when (val v = this[key]) {
        is Long -> v
        is Double -> v.toLong()
        else -> null
    }

    internal fun writeEntry(sb: StringBuilder, e: VaultEntry) {
        sb.append('{')
        sb.append("\"id\":"); writeString(sb, e.id)
        sb.append(",\"storedName\":"); writeString(sb, e.storedName)
        sb.append(",\"originalPath\":"); writeNullableString(sb, e.originalPath)
        sb.append(",\"relativePath\":"); writeNullableString(sb, e.relativePath)
        sb.append(",\"volumeName\":"); writeNullableString(sb, e.volumeName)
        sb.append(",\"displayName\":"); writeString(sb, e.displayName)
        sb.append(",\"mimeType\":"); writeString(sb, e.mimeType)
        sb.append(",\"sizeBytes\":").append(e.sizeBytes)
        sb.append(",\"durationMs\":").append(e.durationMs)
        sb.append(",\"width\":").append(e.width)
        sb.append(",\"height\":").append(e.height)
        sb.append(",\"dateAdded\":").append(e.dateAdded)
        sb.append(",\"dateModified\":").append(e.dateModified)
        sb.append(",\"lockedAt\":").append(e.lockedAt)
        sb.append(",\"mediaStoreId\":").append(e.mediaStoreId?.toString() ?: "null")
        sb.append(",\"positionMs\":").append(e.positionMs)
        sb.append(",\"subtitleConfigJson\":"); writeNullableString(sb, e.subtitleConfigJson)
        sb.append(",\"location\":\"").append(e.location.name).append('"')
        sb.append('}')
    }

    internal fun writeNullableString(sb: StringBuilder, s: String?) {
        if (s == null) sb.append("null") else writeString(sb, s)
    }

    internal fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u").append(String.format("%04x", c.code))
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }

    /** Minimal recursive-descent JSON parser: objects, arrays, strings, integers/doubles, booleans, null. */
    private class Parser(private val s: String) {
        private var i = 0

        fun parseDocument(): Any? {
            skipWs()
            val v = parseValue()
            skipWs()
            if (i != s.length) fail("trailing data")
            return v
        }

        private fun fail(msg: String): Nothing = throw IllegalArgumentException(msg)

        private fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }

        private fun parseValue(depth: Int = 0): Any? {
            if (depth > 32) fail("too deep")
            if (i >= s.length) fail("unexpected end")
            return when (val c = s[i]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> parseString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') parseNumber() else fail("unexpected char")
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!s.startsWith(word, i)) fail("bad literal")
            i += word.length
            return value
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            i++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return map }
            while (true) {
                skipWs()
                if (i >= s.length || s[i] != '"') fail("expected key")
                val key = parseString()
                skipWs()
                if (i >= s.length || s[i] != ':') fail("expected colon")
                i++
                skipWs()
                map[key] = parseValue(depth + 1)
                skipWs()
                if (i >= s.length) fail("unterminated object")
                if (s[i] == ',') { i++; continue }
                if (s[i] == '}') { i++; return map }
                fail("expected , or }")
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            i++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return list }
            while (true) {
                skipWs()
                list.add(parseValue(depth + 1))
                skipWs()
                if (i >= s.length) fail("unterminated array")
                if (s[i] == ',') { i++; continue }
                if (s[i] == ']') { i++; return list }
                fail("expected , or ]")
            }
        }

        private fun parseString(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("bad escape")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000c')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("bad unicode escape")
                                val code = s.substring(i, i + 4).toIntOrNull(16) ?: fail("bad unicode escape")
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> fail("bad escape $e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun parseNumber(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            val text = s.substring(start, i)
            return text.toLongOrNull() ?: text.toDoubleOrNull() ?: fail("bad number")
        }
    }
}
