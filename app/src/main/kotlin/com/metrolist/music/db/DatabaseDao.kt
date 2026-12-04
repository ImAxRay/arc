/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.db

import androidx.room.Dao
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.pages.AlbumPage
import com.metrolist.music.db.daos.AlbumDao
import com.metrolist.music.db.daos.ArtistDao
import com.metrolist.music.db.daos.PlaylistDao
import com.metrolist.music.db.daos.PodcastDao
import com.metrolist.music.db.daos.SongDao
import com.metrolist.music.db.daos.StatsHistoryDao
import com.metrolist.music.db.entities.AlbumArtistMap
import com.metrolist.music.db.entities.AlbumEntity
import com.metrolist.music.db.entities.ArtistEntity
import com.metrolist.music.db.entities.Playlist
import com.metrolist.music.db.entities.PlaylistSongMap
import com.metrolist.music.db.entities.Song
import com.metrolist.music.db.entities.SongAlbumMap
import com.metrolist.music.db.entities.SongArtistMap
import com.metrolist.music.db.entities.SongEntity
import com.metrolist.music.extensions.toSQLiteQuery
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.utils.ArtistNameAliases
import java.time.LocalDateTime

/**
 * Helloo! Note from a dev:
 * SQL Injection Prevention:
 * - All queries use Room's parameterized query syntax with :paramName placeholders
 * - Query parameters are automatically sanitized by Room's SQLite implementation
 * - NEVER concatenate user input directly into queries (e.g., "WHERE id = " + userInput)
 * - Room automatically handles escaping and prevents SQL injection attacks
 *
 * Safe pattern: @Query("SELECT * FROM song WHERE id = :songId")
 * Unsafe pattern: @Query("SELECT * FROM song WHERE id = " + userInput) // DO NOT USE
 */
@Dao
interface DatabaseDao : SongDao, ArtistDao, AlbumDao, PlaylistDao, StatsHistoryDao, PodcastDao {
    // This prevents songs from being removed during automatic playlist synchronization
    @Transaction
    suspend fun addSongsToPlaylist(
        playlist: Playlist,
        songs: List<Pair<String, String?>>, // Pair of (songId, setVideoId)
        prepend: Boolean = false,
    ) {
        val now = LocalDateTime.now()
        val songsToInsert =
            songs.mapNotNull { (id, setVideoId) ->
                getSongByIdBlocking(id)?.let { id to setVideoId }
            }
        if (songsToInsert.isEmpty()) return

        if (prepend) {
            shiftPlaylistSongPositions(playlist.id, songsToInsert.size)
            var position = 0
            songsToInsert.forEach { (id, setVideoId) ->
                val existingSong = getSongByIdBlocking(id)!!
                if (existingSong.song.inLibrary == null) {
                    inLibrary(id, now)
                }
                insert(
                    PlaylistSongMap(
                        songId = id,
                        playlistId = playlist.id,
                        position = position++,
                        setVideoId = setVideoId,
                    ),
                )
            }
        } else {
            var position = nextPlaylistSongPosition(playlist.id)
            songsToInsert.forEach { (id, setVideoId) ->
                val existingSong = getSongByIdBlocking(id)!!
                if (existingSong.song.inLibrary == null) {
                    inLibrary(id, now)
                }
                insert(
                    PlaylistSongMap(
                        songId = id,
                        playlistId = playlist.id,
                        position = position++,
                        setVideoId = setVideoId,
                    ),
                )
            }
        }
        updatePlaylistLastUpdated(playlist.id)
    }

    @Transaction
    fun replaceSongArtists(
        songId: String,
        artists: List<ArtistEntity>,
    ) {
        songArtistMap(songId).forEach(::delete)
        artists.distinctBy { it.id }.forEachIndexed { index, artist ->
            insert(artist)
            insert(
                SongArtistMap(
                    songId = songId,
                    artistId = artist.id,
                    position = index,
                ),
            )
        }
    }

    @Transaction
    fun replaceAlbumArtists(
        albumId: String,
        artists: List<ArtistEntity>,
    ) {
        albumArtistMaps(albumId).forEach(::delete)
        artists.distinctBy { it.id }.forEachIndexed { index, artist ->
            insert(artist)
            insert(
                AlbumArtistMap(
                    albumId = albumId,
                    artistId = artist.id,
                    order = index,
                ),
            )
        }
    }

    @Transaction
    fun insert(
        mediaMetadata: MediaMetadata,
        block: (SongEntity) -> SongEntity = { it },
    ) {
        val inserted = insert(mediaMetadata.toSongEntity().let(block)) != -1L
        if (!inserted && songArtistMap(mediaMetadata.id).isNotEmpty()) return

        mediaMetadata.artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                )
            )

            insert(
                SongArtistMap(
                    songId = mediaMetadata.id,
                    artistId = artistId,
                    position = index,
                )
            )
        }
    }

    @Transaction
    fun insert(albumPage: AlbumPage) {
        if (insert(
                AlbumEntity(
                    id = albumPage.album.browseId,
                    playlistId = albumPage.album.playlistId,
                    title = albumPage.album.title,
                    year = albumPage.album.year,
                    thumbnailUrl = albumPage.album.thumbnail,
                    songCount = albumPage.songs.size,
                    duration = albumPage.songs.sumOf { it.duration ?: 0 },
                    explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
                ),
            ) == -1L
        ) {
            return
        }
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(
                        song = existingSong,
                        mediaMetadata = it,
                        overwriteTitle = false,
                        overwriteArtists = false,
                    )
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)
        albumPage.album.artists
            ?.map { artist ->
                ArtistEntity(
                    id = artist.id ?: artistByName(artist.name)?.id
                    ?: ArtistEntity.generateArtistId(),
                    name = ArtistNameAliases.resolve(artist.id, artist.name),
                )
            }?.onEach(::insert)
            ?.mapIndexed { index, artist ->
                AlbumArtistMap(
                    albumId = albumPage.album.browseId,
                    artistId = artist.id,
                    order = index,
                )
            }?.forEach(::insert)
    }

    @Transaction
    fun update(
        song: Song,
        mediaMetadata: MediaMetadata,
        overwriteTitle: Boolean = true,
        overwriteArtists: Boolean = true,
    ) {
        update(
            song.song.copy(
                title = if (overwriteTitle) mediaMetadata.title else song.song.title,
                duration = if (mediaMetadata.duration > 0) mediaMetadata.duration else song.song.duration,
                thumbnailUrl = mediaMetadata.thumbnailUrl ?: song.song.thumbnailUrl,
                albumId = mediaMetadata.album?.id ?: song.song.albumId,
                albumName = mediaMetadata.album?.title?.takeIf { it.isNotBlank() } ?: song.song.albumName,
                libraryAddToken = mediaMetadata.libraryAddToken ?: song.song.libraryAddToken,
                libraryRemoveToken = mediaMetadata.libraryRemoveToken ?: song.song.libraryRemoveToken
            ),
        )
        if (!overwriteArtists || mediaMetadata.artists.isEmpty()) return

        songArtistMap(song.id).forEach(::delete)
        mediaMetadata.artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                ),
            )
            insert(
                SongArtistMap(
                    songId = song.id,
                    artistId = artistId,
                    position = index,
                ),
            )
        }
    }

    @Transaction
    fun update(
        album: AlbumEntity,
        albumPage: AlbumPage,
        artists: List<ArtistEntity>? = emptyList(),
    ) {
        update(
            album.copy(
                id = albumPage.album.browseId,
                playlistId = albumPage.album.playlistId,
                title = albumPage.album.title,
                year = albumPage.album.year,
                thumbnailUrl = albumPage.album.thumbnail,
                songCount = albumPage.songs.size,
                duration = albumPage.songs.sumOf { it.duration ?: 0 },
                explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
            ),
        )
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(
                        song = existingSong,
                        mediaMetadata = it,
                        overwriteTitle = false,
                        overwriteArtists = false,
                    )
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)

        albumPage.album.artists?.takeIf { it.isNotEmpty() }?.let { artists ->
            // Recreate album artists
            albumArtistMaps(album.id).forEach(::delete)
            artists
                .map { artist ->
                    ArtistEntity(
                        id = artist.id ?: artistByName(artist.name)?.id
                        ?: ArtistEntity.generateArtistId(),
                        name = ArtistNameAliases.resolve(artist.id, artist.name),
                    )
                }.onEach(::insert)
                .mapIndexed { index, artist ->
                    AlbumArtistMap(
                        albumId = albumPage.album.browseId,
                        artistId = artist.id,
                        order = index,
                    )
                }.forEach(::insert)
        }
    }

    @RawQuery
    fun raw(supportSQLiteQuery: SupportSQLiteQuery): Int

    fun checkpoint() {
        raw("PRAGMA wal_checkpoint(FULL)".toSQLiteQuery())
    }
}
