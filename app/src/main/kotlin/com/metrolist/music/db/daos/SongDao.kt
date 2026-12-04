/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.db.daos

import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.metrolist.music.constants.SongSortType
import com.metrolist.music.db.entities.FormatEntity
import com.metrolist.music.db.entities.LyricsEntity
import com.metrolist.music.db.entities.RelatedSongMap
import com.metrolist.music.db.entities.SetVideoIdEntity
import com.metrolist.music.db.entities.Song
import com.metrolist.music.db.entities.SongArtistMap
import com.metrolist.music.db.entities.SongEntity
import com.metrolist.music.extensions.reversed
import java.text.Collator
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface SongDao {
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    suspend fun songEntity(songId: String): SongEntity?

    @Query("SELECT id FROM song WHERE liked")
    suspend fun likedSongIds(): List<String>

    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY title")
    suspend fun librarySongEntitiesByNameAsc(): List<SongEntity>

    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY title")
    suspend fun uploadedSongEntitiesByNameAsc(): List<SongEntity>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY rowId")
    fun songsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY inLibrary")
    fun songsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY inLibrary, rowId LIMIT :limit OFFSET :offset")
    suspend fun songsByCreateDateAsc(limit: Int, offset: Int): List<Song>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY title")
    fun songsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY totalPlayTime")
    fun songsByPlayTimeAsc(): Flow<List<Song>>

    fun songs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> songsByCreateDateAsc()
        SongSortType.NAME ->
            songsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            songsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.orderedArtists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.orderedArtists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> songsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY rowId")
    fun likedSongsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY likedDate")
    fun likedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY likedDate DESC, rowId DESC LIMIT :limit OFFSET :offset")
    suspend fun likedSongsByCreateDateDesc(limit: Int, offset: Int): List<Song>

    @Transaction
    @Query("SELECT song.* FROM song JOIN event ON song.id = event.songId GROUP BY song.id ORDER BY MAX(event.id) DESC LIMIT :limit")
    suspend fun arcRecentSongs(limit: Int): List<Song>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY title")
    fun likedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY totalPlayTime")
    fun likedSongsByPlayTimeAsc(): Flow<List<Song>>

    fun likedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> likedSongsByCreateDateAsc()
        SongSortType.NAME ->
            likedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            likedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.orderedArtists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.orderedArtists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> likedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT COUNT(1) FROM song WHERE liked")
    fun likedSongsCount(): Flow<Int>

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId")
    fun song(songId: String?): Flow<Song?>

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    fun getSongByIdBlocking(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id IN (:songIds)")
    suspend fun getSongsByIds(songIds: List<String>): List<Song>

    @Query("SELECT id FROM song WHERE id IN (:songIds)")
    suspend fun existingSongIds(songIds: List<String>): List<String>

    @Transaction
    @Query("SELECT * FROM song_artist_map WHERE songId = :songId")
    fun songArtistMap(songId: String): List<SongArtistMap>

    @Query(
        """
        SELECT id FROM song
        WHERE id IN (:songIds)
          AND NOT EXISTS (
              SELECT 1 FROM song_artist_map WHERE song_artist_map.songId = song.id
          )
        """,
    )
    fun songIdsWithoutArtists(songIds: List<String>): List<String>

    @Transaction
    @Query("SELECT * FROM song")
    fun allSongs(): Flow<List<Song>>

    @Query("SELECT * FROM set_video_id WHERE videoId = :videoId")
    suspend fun getSetVideoId(videoId: String): SetVideoIdEntity?

    @Transaction
    @Query("SELECT * FROM format WHERE id = :id")
    fun format(id: String?): Flow<FormatEntity?>

    @Transaction
    @Query("SELECT * FROM lyrics WHERE id = :id")
    fun lyrics(id: String?): Flow<LyricsEntity?>

    fun downloadedSongs(
        sortType: SongSortType,
        descending: Boolean
    ): Flow<List<Song>> = when (sortType) {
        SongSortType.CREATE_DATE -> downloadedSongsByCreateDateAsc()
        SongSortType.NAME -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { it.song.title })
        }

        SongSortType.ARTIST -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { song ->
                song.orderedArtists.joinToString("") { it.name }
            })
        }

        SongSortType.PLAY_TIME -> downloadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 AND (isEpisode = 0 OR isEpisode IS NULL) ORDER BY dateDownload")
    fun downloadedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 AND (isEpisode = 0 OR isEpisode IS NULL) ORDER BY title")
    fun downloadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 AND (isEpisode = 0 OR isEpisode IS NULL) ORDER BY totalPlayTime")
    fun downloadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Query("UPDATE song SET isDownloaded = :downloaded, dateDownload = :date WHERE id = :songId")
    fun updateDownloadedInfo(songId: String, downloaded: Boolean, date: LocalDateTime?)

    @Query("UPDATE song SET playbackPosition = :position WHERE id = :songId")
    fun updatePlaybackPosition(songId: String, position: Long?)

    @Query("SELECT playbackPosition FROM song WHERE id = :songId")
    fun getPlaybackPosition(songId: String): Long?

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY dateDownload")
    fun uploadedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY title")
    fun uploadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY totalPlayTime")
    fun uploadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY rowId")
    fun uploadedSongsByRowIdAsc(): Flow<List<Song>>

    @Query("SELECT id FROM song WHERE id LIKE 'LOCAL\\_%' ESCAPE '\\'")
    fun deviceSongIds(): List<String>

    @Query("SELECT id FROM song WHERE id LIKE 'DRIVE\\_%' ESCAPE '\\'")
    fun driveSongIds(): List<String>

    @Query("SELECT id FROM song WHERE id LIKE :prefix || '%'")
    fun songIdsWithPrefix(prefix: String): List<String>

    @Transaction
    @Query("SELECT * FROM song WHERE id LIKE :prefix || '%' ORDER BY rowId")
    fun songsWithIdPrefix(prefix: String): Flow<List<Song>>

    @Query("SELECT id, totalPlayTime, inLibrary FROM song WHERE id LIKE 'LOCAL\\_%' ESCAPE '\\' OR id LIKE 'DRIVE\\_%' ESCAPE '\\' OR id LIKE 'UNTITLED\\_%' ESCAPE '\\'")
    fun ownSongStamps(): Flow<List<com.metrolist.music.arc.OwnSongStamp>>

    @Query("DELETE FROM song WHERE id IN (:ids)")
    fun deleteSongs(ids: List<String>)

    @Query("UPDATE song SET thumbnailUrl = :url WHERE id = :id")
    fun setThumbnail(id: String, url: String?)

    fun deviceSongs(
        sortType: SongSortType,
        descending: Boolean,
        prefix: String = "LOCAL_",
    ) = songsWithIdPrefix(prefix).map { songs ->
        val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
        when (sortType) {
            SongSortType.CREATE_DATE -> songs.sortedBy { it.song.inLibrary }
            SongSortType.NAME -> songs.sortedWith(compareBy(collator) { it.song.title })
            SongSortType.ARTIST -> songs.sortedWith(compareBy(collator) { s -> s.orderedArtists.joinToString("") { it.name } })
            SongSortType.PLAY_TIME -> songs.sortedBy { it.song.totalPlayTime }
        }.let { if (descending) it.reversed() else it }
    }

    fun uploadedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> uploadedSongsByCreateDateAsc()
        SongSortType.NAME ->
            uploadedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            uploadedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.orderedArtists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.orderedArtists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> uploadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE title LIKE '%' || :query || '%' AND inLibrary IS NOT NULL LIMIT :previewSize")
    fun searchSongs(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Song>>

    @Transaction
    @Query(
        """
    SELECT * FROM song 
    WHERE (
        title LIKE '%' || :query || '%' 
        OR EXISTS (
            SELECT 1 FROM song_artist_map 
            JOIN artist ON song_artist_map.artistId = artist.id 
            WHERE song_artist_map.songId = song.id 
            AND artist.name LIKE '%' || :query || '%'
        ) 
        OR EXISTS (
            SELECT 1 FROM album 
            WHERE album.id = song.albumId 
            AND album.title LIKE '%' || :query || '%'
        )
        OR EXISTS (
            SELECT 1 FROM playlist_song_map 
            JOIN playlist ON playlist_song_map.playlistId = playlist.id 
            WHERE playlist_song_map.songId = song.id 
            AND playlist.name LIKE '%' || :query || '%'
        )
    )
    ORDER BY totalPlayTime DESC, id ASC
    LIMIT :previewSize
    """
    )
    fun searchSongsExtended(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Song>>

    @Transaction
    @Query("UPDATE song SET inLibrary = :inLibrary WHERE id = :songId")
    fun inLibrary(
        songId: String,
        inLibrary: LocalDateTime?,
    )

    @Transaction
    @Query("UPDATE song SET libraryAddToken = :libraryAddToken, libraryRemoveToken = :libraryRemoveToken WHERE id = :songId")
    fun addLibraryTokens(
        songId: String,
        libraryAddToken: String?,
        libraryRemoveToken: String?,
    )

    @Transaction
    @Query("SELECT COUNT(1) FROM related_song_map WHERE songId = :songId LIMIT 1")
    fun hasRelatedSongs(songId: String): Boolean

    @Transaction
    @Query(
        """
        SELECT DISTINCT song.*
        FROM related_song_map
                 JOIN song ON song.id = related_song_map.relatedSongId
        WHERE related_song_map.songId = :songId
        """
    )
    fun relatedSongs(songId: String): List<Song>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(song: SongEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongArtistMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: RelatedSongMap)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(setVideoIdEntity: SetVideoIdEntity)

    @Update
    fun update(song: SongEntity)

    @Query(
        """
        UPDATE song
        SET thumbnailUrl = REPLACE(thumbnailUrl, '/maxresdefault.jpg', '/hqdefault.jpg')
        WHERE thumbnailUrl LIKE 'https://i.ytimg.com/%/maxresdefault.jpg%'
        """,
    )
    fun repairMissingVideoThumbnails()

    @Upsert
    fun upsert(lyrics: LyricsEntity)

    @Upsert
    fun upsert(format: FormatEntity)

    @Query("DELETE FROM format WHERE id = :id")
    fun deleteFormat(id: String)

    @Upsert
    fun upsert(song: SongEntity)

    @Delete
    fun delete(song: SongEntity)

    @Delete
    fun delete(songArtistMap: SongArtistMap)

    @Query("DELETE FROM song WHERE isDownloaded = 0 AND dateDownload IS NULL")
    fun deleteSongsNotDownloaded()

    @Delete
    fun delete(lyrics: LyricsEntity)
}
