package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReleaseRadarTest {
    @Test
    fun `acceptedReleaseYears keeps previous year during early year rollover`() {
        assertEquals(2025..2026, acceptedReleaseYears(LocalDate.of(2026, 1, 1)))
        assertEquals(2025..2026, acceptedReleaseYears(LocalDate.of(2026, 2, 15)))
        assertEquals(2026..2026, acceptedReleaseYears(LocalDate.of(2026, 3, 15)))
        assertEquals(2026..2026, acceptedReleaseYears(LocalDate.of(2026, 12, 4)))
    }

    @Test
    fun `orderReleases keeps December releases recent in January`() {
        val today = LocalDate.of(2026, 1, 10)
        val dates =
            mapOf(
                "jan" to LocalDate.of(2026, 1, 5),
                "dec" to LocalDate.of(2025, 12, 20),
                "old" to LocalDate.of(2025, 9, 1),
            )
        val ordered = orderReleases(own = listOf("old", "dec", "jan"), feed = listOf("feed"), dateOf = dates::get, today = today)
        assertEquals(listOf("jan", "dec", "feed", "old"), ordered)
    }
}
