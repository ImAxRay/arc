package io.github.imaxray.arc.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.imaxray.arc.db.entities.AlbumEntity
import io.github.imaxray.arc.db.entities.ArtistEntity
import io.github.imaxray.arc.db.entities.Event
import io.github.imaxray.arc.db.entities.RelatedSongMap
import io.github.imaxray.arc.db.entities.SongArtistMap
import io.github.imaxray.arc.db.entities.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DatabaseDaoQueriesTest {
    private lateinit var database: InternalDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `albumsUploaded queries filter by isUploaded instead of bookmarkedAt`() = runBlocking {
        val dao = database.dao
        dao.insert(
            AlbumEntity(
                id = "uploaded_a",
                title = "Alpha",
                year = 2024,
                songCount = 5,
                duration = 900,
                isUploaded = true,
                bookmarkedAt = null,
            ),
        )
        dao.insert(
            AlbumEntity(
                id = "uploaded_b",
                title = "Beta",
                year = 2025,
                songCount = 10,
                duration = 1800,
                isUploaded = true,
                bookmarkedAt = null,
            ),
        )
        dao.insert(
            AlbumEntity(
                id = "bookmarked_only",
                title = "Gamma",
                year = 2023,
                songCount = 1,
                duration = 100,
                isUploaded = false,
                bookmarkedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
            ),
        )
        dao.insert(SongEntity(id = "s_a", title = "A", albumId = "uploaded_a", totalPlayTime = 500))
        dao.insert(SongEntity(id = "s_b", title = "B", albumId = "uploaded_b", totalPlayTime = 100))
        dao.insert(SongEntity(id = "s_g", title = "G", albumId = "bookmarked_only", totalPlayTime = 9999))

        assertEquals(listOf("uploaded_a", "uploaded_b"), dao.albumsUploadedByCreateDateAsc().first().map { it.id })
        assertEquals(listOf("uploaded_a", "uploaded_b"), dao.albumsUploadedByNameAsc().first().map { it.id })
        assertEquals(listOf("uploaded_a", "uploaded_b"), dao.albumsUploadedByYearAsc().first().map { it.id })
        assertEquals(listOf("uploaded_a", "uploaded_b"), dao.albumsUploadedBySongCountAsc().first().map { it.id })
        assertEquals(listOf("uploaded_a", "uploaded_b"), dao.albumsUploadedByLengthAsc().first().map { it.id })
        assertEquals(listOf("uploaded_b", "uploaded_a"), dao.albumsUploadedByPlayTimeAsc().first().map { it.id })
    }

    @Test
    fun `allArtistsByPlayTime orders played artists ahead of unplayed bookmarked artists`() = runBlocking {
        val dao = database.dao
        dao.insert(ArtistEntity(id = "a_top", name = "Top"))
        dao.insert(ArtistEntity(id = "a_mid", name = "Mid"))
        dao.insert(
            ArtistEntity(
                id = "a_bookmarked_unplayed",
                name = "Bookmarked",
                bookmarkedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
            ),
        )
        dao.insert(SongEntity(id = "s_top", title = "Top Song"))
        dao.insert(SongEntity(id = "s_mid", title = "Mid Song"))
        dao.insert(SongArtistMap(songId = "s_top", artistId = "a_top", position = 0))
        dao.insert(SongArtistMap(songId = "s_mid", artistId = "a_mid", position = 0))
        dao.insert(Event(id = 1, songId = "s_top", timestamp = LocalDateTime.of(2026, 5, 1, 12, 0), playTime = 60_000))
        dao.insert(Event(id = 2, songId = "s_mid", timestamp = LocalDateTime.of(2026, 5, 1, 12, 5), playTime = 10_000))

        val orderedIds = dao.allArtistsByPlayTime().first().map { it.id }
        assertEquals(listOf("a_top", "a_mid", "a_bookmarked_unplayed"), orderedIds)
    }

    @Test
    fun `relatedSongs returns shared related song for every seed song`() {
        val dao = database.dao
        dao.insert(SongEntity(id = "seed_a", title = "Seed A"))
        dao.insert(SongEntity(id = "seed_b", title = "Seed B"))
        dao.insert(SongEntity(id = "shared", title = "Shared Related"))
        dao.insert(RelatedSongMap(songId = "seed_a", relatedSongId = "shared"))
        dao.insert(RelatedSongMap(songId = "seed_b", relatedSongId = "shared"))

        assertEquals(listOf("shared"), dao.relatedSongs("seed_a").map { it.id })
        assertEquals(listOf("shared"), dao.relatedSongs("seed_b").map { it.id })
    }

    @Test
    fun `quickPicks filters by seed songs before grouping relatedSongId`() = runBlocking {
        val dao = database.dao
        dao.insert(SongEntity(id = "other", title = "Other", totalPlayTime = 0))
        dao.insert(SongEntity(id = "seed_1", title = "Seed 1", totalPlayTime = 1000))
        dao.insert(SongEntity(id = "seed_2", title = "Seed 2", totalPlayTime = 900))
        dao.insert(SongEntity(id = "rel_hot", title = "Hot Related", totalPlayTime = 0))
        dao.insert(SongEntity(id = "rel_warm", title = "Warm Related", totalPlayTime = 0))
        // Insert non-seed mapping first so a premature GROUP BY relatedSongId would drop rel_hot for seed_1/seed_2.
        dao.insert(RelatedSongMap(songId = "other", relatedSongId = "rel_hot"))
        dao.insert(RelatedSongMap(songId = "seed_1", relatedSongId = "rel_hot"))
        dao.insert(RelatedSongMap(songId = "seed_2", relatedSongId = "rel_hot"))
        dao.insert(RelatedSongMap(songId = "seed_1", relatedSongId = "rel_warm"))
        dao.insert(Event(id = 1, songId = "seed_1", timestamp = LocalDateTime.of(2026, 6, 1, 10, 0), playTime = 1000))
        dao.insert(Event(id = 2, songId = "seed_2", timestamp = LocalDateTime.of(2026, 6, 1, 10, 5), playTime = 900))

        val picks = dao.quickPicks(now = 0L).first().map { it.id }
        assertEquals(listOf("rel_hot", "rel_warm"), picks)
    }
}
