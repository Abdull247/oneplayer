package com.player1.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class NavActiveIndexTest {
    private val routes = listOf("library", "vault", "resume", "search", "settings")

    @Test
    fun tabIsActiveWhenSearchClosed() {
        assertEquals(0, navActiveIndex(routes, "library", false))
        assertEquals(4, navActiveIndex(routes, "settings", false))
    }

    @Test
    fun searchIsActiveWhileOpen() {
        assertEquals(3, navActiveIndex(routes, "library", true))
        assertEquals(3, navActiveIndex(routes, "vault", true))
    }

    @Test
    fun closingSearchRestoresPreviousTab() {
        assertEquals(1, navActiveIndex(routes, "vault", false))
    }

    @Test
    fun unknownRouteHasNoActiveItem() {
        assertEquals(-1, navActiveIndex(routes, "player/1", false))
    }
}
