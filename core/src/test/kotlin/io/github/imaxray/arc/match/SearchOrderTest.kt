package io.github.imaxray.arc.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchOrderTest {
    private data class Hit(val title: String, val artist: String, val plays: Long?)

    private fun order(query: String, vararg hits: Hit) =
        SearchOrder.namedFirst(query, hits.toList()) { SearchOrder.Facts(it.title, listOf(it.artist), it.plays) }.map { it.artist }

    @Test
    fun `a hit with the searched name comes before songs nobody plays`() {
        assertEquals(
            listOf("VILLIAN", "RUSTY", "Династия", "beleeque"),
            order("династия", Hit("DUBTRIAL", "RUSTY", 157), Hit("Корабли", "Династия", 59), Hit("Династия", "beleeque", 43), Hit("ДИНАСТИЯ", "VILLIAN", 32_000_000)),
        )
    }

    @Test
    fun `an unknown song named like an artist stays under the artist's songs`() {
        assertEquals(listOf("Daft Punk", "Nobody"), order("daft punk", Hit("Get Lucky", "Daft Punk", 1_900_000_000), Hit("Daft Punk", "Nobody", 900)))
    }

    @Test
    fun `songs of the same name go by plays`() {
        assertEquals(listOf("B", "C", "A"), order("hello", Hit("Hello", "A", 10), Hit("hello", "B", 300), Hit("Hello (feat. Z)", "C", 20)))
    }

    @Test
    fun `without play counts nothing moves`() {
        assertEquals(listOf("A", "B"), order("hello", Hit("Other", "A", null), Hit("Hello", "B", null)))
    }

    @Test
    fun `the artist may be part of the search`() {
        assertTrue(SearchOrder.names("hurt nine inch nails", "Hurt", listOf("Nine Inch Nails")))
        assertFalse(SearchOrder.names("hurt nine inch nails", "Hurt", listOf("Johnny Cash")))
        assertFalse(SearchOrder.names("династия", "Династия (Intro)", listOf("HARPI")))
    }
}
