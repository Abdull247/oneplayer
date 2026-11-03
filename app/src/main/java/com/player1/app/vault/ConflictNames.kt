package com.player1.app.vault

/** Picks a free file name: "name.ext", then "name (1).ext", "name (2).ext", ... */
object ConflictNames {
    fun unique(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        for (n in 1..100_000) {
            val candidate = "$base ($n)$ext"
            if (!exists(candidate)) return candidate
        }
        throw IllegalStateException("No free name")
    }
}
