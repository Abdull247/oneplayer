package com.player1.app.viewmodel

/** Keeps the items whose [text] contains [query] (case-insensitive). A blank query keeps everything. */
fun <T> filterByQuery(items: List<T>, query: String, text: (T) -> String): List<T> {
    val q = query.trim()
    if (q.isEmpty()) return items
    return items.filter { text(it).contains(q, ignoreCase = true) }
}

/** True when the query is blank or is contained in any of [keywords] (case-insensitive). Used by the settings filter. */
fun matchesAnyKeyword(query: String, vararg keywords: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return keywords.any { it.contains(q, ignoreCase = true) }
}
