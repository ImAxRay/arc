package io.github.imaxray.arc.viewmodels

import io.github.imaxray.arc.db.entities.ArtistEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ArtistRefreshTest {
    private val now = LocalDateTime.of(2026, 12, 23, 12, 0)

    private fun artist(id: String, picture: String? = null, daysOld: Long = 0) =
        ArtistEntity(id = id, name = id, thumbnailUrl = picture, lastUpdateTime = now.minusDays(daysOld))

    @Test
    fun `an artist without a picture is asked about once`() {
        val asked = HashSet<String>()
        val artists = listOf(artist("UCa"), artist("UCb"), artist("UCc"))
        assertEquals(listOf("UCa", "UCb"), artistsToRefresh(artists, asked, now, limit = 2).map { it.id })
        assertEquals(listOf("UCc"), artistsToRefresh(artists, asked, now, limit = 2).map { it.id })
        assertEquals(emptyList<ArtistEntity>(), artistsToRefresh(artists, asked, now, limit = 2))
    }

    @Test
    fun `only old pages are fetched again and local artists never`() {
        val artists = listOf(artist("UCfresh", "url", 9), artist("UCold", "url", 11), artist("LAlocal"))
        assertEquals(listOf("UCold"), artistsToRefresh(artists, HashSet(), now).map { it.id })
    }
}
