package com.player1.app.viewmodel

/** The selected ids that are still visible: actions must never reach items the user cannot see. */
fun trimSelection(selected: Set<String>, visible: Collection<String>): Set<String> {
    if (selected.isEmpty()) return selected
    val visibleSet = visible.toHashSet()
    return selected.filterTo(LinkedHashSet()) { it in visibleSet }
}
