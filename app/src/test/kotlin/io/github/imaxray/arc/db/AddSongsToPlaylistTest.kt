/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.db

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.PlaylistEntity
import io.github.imaxray.arc.db.entities.PlaylistSongMap
import io.github.imaxray.arc.db.entities.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AddSongsToPlaylistTest {
    private lateinit var database: InternalDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `bulk add is safe when called from main thread`() =
        runBlocking {
            val playlist =
                PlaylistEntity(
                    id = "playlist",
                    name = "Playlist",
                    bookmarkedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                )
            withContext(Dispatchers.IO) {
                database.dao.insert(playlist)
                database.dao.insert(SongEntity(id = "song", title = "Song"))
            }

            assertTrue(Looper.getMainLooper().isCurrentThread)
            database.dao.addSongsToPlaylist(
                Playlist(playlist, 0, emptyList()),
                listOf("song" to null),
            )

            assertEquals(listOf("song"), database.dao.playlistSongIds("playlist"))
        }

    @Test
    fun `only the user's own playlists put their songs in the library`() =
        runBlocking {
            val mine = PlaylistEntity(id = "mine", name = "Mine")
            val mix = PlaylistEntity(id = "mix", name = "My Supermix", browseId = "RDTMAK", isEditable = false)
            withContext(Dispatchers.IO) {
                database.dao.insert(mine)
                database.dao.insert(mix)
                listOf("a", "b").forEach { database.dao.insert(SongEntity(id = it, title = it)) }
            }

            database.dao.addSongsToPlaylist(Playlist(mix, 0, emptyList()), listOf("a" to null, "b" to null))
            assertEquals(listOf("a", "b"), database.dao.playlistSongIds(mix.id))
            assertEquals(emptyList<String>(), database.dao.librarySongEntitiesByNameAsc().map { it.id })

            database.dao.addSongsToPlaylist(Playlist(mine, 0, emptyList()), listOf("b" to null))
            assertEquals(listOf("b"), database.dao.librarySongEntitiesByNameAsc().map { it.id })
        }

    @Test
    fun `append inserts after sparse playlist positions`() =
        runBlocking {
            val playlist =
                PlaylistEntity(
                    id = "playlist",
                    name = "Playlist",
                    bookmarkedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                )
            withContext(Dispatchers.IO) {
                database.dao.insert(playlist)
                listOf("first", "last", "new").forEach {
                    database.dao.insert(SongEntity(id = it, title = it))
                }
                database.dao.insert(PlaylistSongMap(playlistId = playlist.id, songId = "first", position = 0))
                database.dao.insert(PlaylistSongMap(playlistId = playlist.id, songId = "last", position = 5))
            }

            database.dao.addSongsToPlaylist(
                Playlist(playlist, 2, emptyList()),
                listOf("new" to null),
            )

            assertEquals(listOf("first", "last", "new"), database.dao.playlistSongIds(playlist.id))
        }

    @Test
    fun `bulk add participates in an outer suspending transaction`() =
        runBlocking {
            val playlist =
                PlaylistEntity(
                    id = "playlist",
                    name = "Playlist",
                    bookmarkedAt = LocalDateTime.of(2026, 1, 1, 0, 0),
                )
            withContext(Dispatchers.IO) {
                database.dao.insert(playlist)
                database.dao.insert(SongEntity(id = "song", title = "Song"))
            }

            val result =
                runCatching {
                    MusicDatabase(database).withTransaction {
                        addSongsToPlaylist(
                            Playlist(playlist, 0, emptyList()),
                            listOf("song" to null),
                        )
                        error("roll back")
                    }
                }

            assertTrue(result.isFailure)
            assertEquals(emptyList<String>(), database.dao.playlistSongIds("playlist"))
        }
}
