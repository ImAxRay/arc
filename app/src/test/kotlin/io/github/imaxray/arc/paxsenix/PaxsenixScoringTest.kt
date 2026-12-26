package io.github.imaxray.arc.paxsenix

import io.github.imaxray.arc.paxsenix.models.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaxsenixScoringTest {
    @Test
    fun `scoreAndFilterResults compares milliseconds against milliseconds`() {
        val exact = SearchResult(id = "exact", trackName = "Midnight", artistName = "Arc", duration = 200_500)
        val wrongLen = SearchResult(id = "wrong", trackName = "Midnight", artistName = "Arc", duration = 310_000)

        val scored = Paxsenix.scoreAndFilterResults(
            results = listOf(wrongLen, exact),
            title = "Midnight",
            artist = "Arc",
            duration = 200,
        )

        assertEquals(listOf("exact", "wrong"), scored.map { it.first.id })
        assertTrue("Exact match should receive +100 duration bonus", scored.first().second >= 230.0)
        assertTrue("Wrong duration should be penalized vs exact", scored.first().second - scored[1].second >= 150.0)
    }

    @Test
    fun `scoreAndFilterResults skips duration penalty when track duration is unknown`() {
        val candidate = SearchResult(id = "one", trackName = "Midnight", artistName = "Arc", duration = 200_000)

        val scored = Paxsenix.scoreAndFilterResults(
            results = listOf(candidate),
            title = "Midnight",
            artist = "Arc",
            duration = -1,
        )

        assertEquals(1, scored.size)
        assertEquals(130.0, scored.first().second, 0.01)
    }
}
