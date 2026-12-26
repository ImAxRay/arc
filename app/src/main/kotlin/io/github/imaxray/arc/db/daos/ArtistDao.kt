/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.db.daos

import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.RoomWarnings
import androidx.room.Transaction
import androidx.room.Update
import io.github.imaxray.arc.innertube.pages.ArtistPage
import io.github.imaxray.arc.constants.ArtistSongSortType
import io.github.imaxray.arc.constants.ArtistSortType
import io.github.imaxray.arc.db.entities.Artist
import io.github.imaxray.arc.db.entities.ArtistEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.reversed
import io.github.imaxray.arc.ui.utils.resize
import io.github.imaxray.arc.utils.ArtistNameAliases
import java.text.Collator
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Which of the library's artist filters have anything in them. */
data class FilledArtistFilters(val liked: Boolean, val library: Boolean)

interface ArtistDao {
    @Query("SELECT * FROM artist WHERE id = :artistId LIMIT 1")
    suspend fun artistEntity(artistId: String): ArtistEntity?

    @Query("SELECT * FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    suspend fun bookmarkedArtistEntitiesByNameAsc(): List<ArtistEntity>

    // artists without a YouTube Music page (local "LA" ids) list every song Arc knows, not only library ones
    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR artistId LIKE 'LA%') ORDER BY inLibrary",
    )
    fun artistSongsByCreateDateAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id " +
            "WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR artistId LIKE 'LA%') " +
            "ORDER BY inLibrary, song.rowId LIMIT :limit OFFSET :offset",
    )
    suspend fun artistSongsByCreateDateAsc(artistId: String, limit: Int, offset: Int): List<Song>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR artistId LIKE 'LA%') ORDER BY title",
    )
    fun artistSongsByNameAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR artistId LIKE 'LA%') ORDER BY totalPlayTime",
    )
    fun artistSongsByPlayTimeAsc(artistId: String): Flow<List<Song>>

    fun artistSongs(
        artistId: String,
        sortType: ArtistSongSortType,
        descending: Boolean,
        fromTimeStamp: LocalDateTime? = null,
        toTimeStamp: LocalDateTime? = null,
        limit: Int = -1
    ): Flow<List<Song>> {
        val songsFlow = when (sortType) {
            ArtistSongSortType.CREATE_DATE -> artistSongsByCreateDateAsc(artistId)
            ArtistSongSortType.NAME ->
                artistSongsByNameAsc(artistId).map { artistSongs ->
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    artistSongs.sortedWith(compareBy(collator) { it.song.title })
                }

            ArtistSongSortType.PLAY_TIME -> {
                if (fromTimeStamp != null && toTimeStamp != null) {
                    mostPlayedSongsByArtist(artistId, fromTimeStamp, toTimeStamp)
                } else {
                    artistSongsByPlayTimeAsc(artistId)
                }
            }
        }

        return songsFlow.map { songs ->
            val limitedSongs = if (limit > 0) songs.take(limit) else songs
            limitedSongs.reversed(descending)
        }
    }

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT s.*
        FROM song s
        JOIN (
            SELECT e.songId, SUM(e.playTime) as totalPlayTime
            FROM event e
            JOIN song_artist_map sam ON e.songId = sam.songId
            WHERE sam.artistId = :artistId AND e.timestamp >= :fromTimeStamp AND e.timestamp <= :toTimeStamp
            GROUP BY e.songId
        ) AS play_times ON s.id = play_times.songId
        ORDER BY play_times.totalPlayTime DESC
        """
    )
    fun mostPlayedSongsByArtist(artistId: String, fromTimeStamp: LocalDateTime, toTimeStamp: LocalDateTime): Flow<List<Song>>

    /** The user's own files (phone, Drive, Untitled) credited to this artist, whatever the artist's page says online. */
    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (song.id LIKE 'LOCAL\\_%' ESCAPE '\\' OR song.id LIKE 'DRIVE\\_%' ESCAPE '\\' OR song.id LIKE 'UNTITLED\\_%' ESCAPE '\\') ORDER BY song.title COLLATE NOCASE",
    )
    fun artistOwnSongs(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR artistId LIKE 'LA%') LIMIT :previewSize",
    )
    fun artistSongsPreview(
        artistId: String,
        previewSize: Int = 3,
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id) AS songCount
        FROM artist
                 LEFT JOIN (SELECT artistId, SUM(e.songTotalPlayTime) AS totalPlayTime
                            FROM song_artist_map
                                     JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                           FROM event
                                           GROUP BY songId) AS e
                                          ON song_artist_map.songId = e.songId
                            GROUP BY artistId) AS artistTotalPlayTime
                           ON artist.id = artistTotalPlayTime.artistId
        ORDER BY CASE
                     WHEN artistTotalPlayTime.totalPlayTime IS NULL THEN 1
                     ELSE 0
                 END,
                 artistTotalPlayTime.totalPlayTime DESC
    """,
    )
    fun allArtistsByPlayTime(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY rowId")
    fun artistsByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song " +
            "ON song_artist_map.songId = song.id WHERE artistId = artist.id " +
            "AND song.inLibrary IS NOT NULL) AS songCount FROM artist " +
            "WHERE songCount > 0 ORDER BY rowId LIMIT :limit OFFSET :offset",
    )
    suspend fun artistsByCreateDateAsc(limit: Int, offset: Int): List<Artist>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY name")
    fun artistsByNameAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY songCount")
    fun artistsBySongCountAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND song.inLibrary IS NOT NULL) AS songCount
        FROM artist
                 JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN song
                                    ON song_artist_map.songId = song.id
                      GROUP BY artistId
                      ORDER BY totalPlayTime)
                     ON artist.id = artistId
        WHERE songCount > 0
    """
    )
    fun artistsByPlayTimeAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt")
    fun artistsBookmarkedByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    fun artistsBookmarkedByNameAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun artistsBookmarkedBySongCountAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND song.inLibrary IS NOT NULL) AS songCount
        FROM artist
                 JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN song
                                    ON song_artist_map.songId = song.id
                      GROUP BY artistId
                      ORDER BY totalPlayTime)
                     ON artist.id = artistId
        WHERE bookmarkedAt IS NOT NULL
    """
    )
    fun artistsBookmarkedByPlayTimeAsc(): Flow<List<Artist>>

    /** SQLite puts every capital before every small letter and all accents last. */
    private fun byName(artists: List<Artist>): List<Artist> {
        val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
        return artists.sortedWith(compareBy(collator) { it.artist.name })
    }

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM artist WHERE bookmarkedAt IS NOT NULL) AS liked,
            EXISTS(SELECT 1 FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE song.inLibrary IS NOT NULL) AS library
        """,
    )
    fun filledArtistFilters(): Flow<FilledArtistFilters>

    fun artists(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsByCreateDateAsc()
            ArtistSortType.NAME -> artistsByNameAsc().map(::byName)
            ArtistSortType.SONG_COUNT -> artistsBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsByPlayTimeAsc()
        }.map { artists ->
            artists
                .filter { it.artist.isYouTubeArtist || it.artist.isLocal } // TODO: add a filter for local and remote artists
                .reversed(descending)
        }

    fun artistsBookmarked(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsBookmarkedByCreateDateAsc()
            ArtistSortType.NAME -> artistsBookmarkedByNameAsc().map(::byName)
            ArtistSortType.SONG_COUNT -> artistsBookmarkedBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsBookmarkedByPlayTimeAsc()
        }.map { artists ->
            artists
                .filter { it.artist.isYouTubeArtist || it.artist.isLocal } // TODO: add a filter for local and remote artists
                .reversed(descending)
        }

    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE id = :id")
    fun artist(id: String): Flow<Artist?>

    @Query("SELECT * FROM artist WHERE isLocal = 1 AND id IN (SELECT artistId FROM song_artist_map WHERE songId LIKE 'LOCAL\\_%' ESCAPE '\\' OR songId LIKE 'DRIVE\\_%' ESCAPE '\\')")
    fun unmatchedDeviceArtists(): List<ArtistEntity>

    @Query("SELECT artist.* FROM artist JOIN song_artist_map ON artist.id = song_artist_map.artistId WHERE song_artist_map.songId LIKE 'LOCAL\\_%' ESCAPE '\\' OR song_artist_map.songId LIKE 'DRIVE\\_%' ESCAPE '\\' GROUP BY artist.id ORDER BY COUNT(*) DESC")
    fun ownSongArtists(): List<ArtistEntity>

    @Query("SELECT * FROM artist WHERE bookmarkedAt IS NOT NULL OR id IN (SELECT artistId FROM song_artist_map JOIN song ON song.id = song_artist_map.songId WHERE song.inLibrary IS NOT NULL) ORDER BY name")
    fun libraryArtistEntities(): List<ArtistEntity>

    @Query("UPDATE OR IGNORE song_artist_map SET artistId = :to WHERE artistId = :from")
    fun moveArtistSongs(from: String, to: String)

    @Query("DELETE FROM artist WHERE id = :id")
    fun deleteArtist(id: String)

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE name LIKE '%' || :query || '%' AND songCount > 0 ORDER BY name LIKE :query DESC, name LIKE :query || '%' DESC, songCount DESC LIMIT :previewSize",
    )
    fun searchArtists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Artist>>

    @Transaction
    @Query("SELECT * FROM artist WHERE name = :name")
    fun artistByName(name: String): ArtistEntity?

    @Query("SELECT * FROM artist WHERE id = :id LIMIT 1")
    fun getArtistById(id: String): ArtistEntity?

    // Writes the one column rather than the whole row: callers reach this holding an artist that
    // came from a relation, and those do not carry cachedPageJson.
    @Query("UPDATE artist SET thumbnailUrl = :thumbnailUrl WHERE id = :artistId")
    fun updateArtistThumbnail(artistId: String, thumbnailUrl: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(artist: ArtistEntity)

    @Update
    fun update(artist: ArtistEntity)

    @Transaction
    fun update(
        artist: ArtistEntity,
        artistPage: ArtistPage
    ) {
        update(
            artist.copy(
                name = ArtistNameAliases.resolve(artist.id, artistPage.artist.title),
                thumbnailUrl = artistPage.artist.thumbnail?.resize(1080, 1080) ?: artist.thumbnailUrl,
                lastUpdateTime = LocalDateTime.now()
            )
        )
    }

    @Query("UPDATE artist SET bookmarkedAt = NULL")
    fun clearArtistBookmarks()

    @Query(
        """
        DELETE FROM artist
        WHERE NOT EXISTS (
            SELECT 1 FROM song_artist_map WHERE song_artist_map.artistId = artist.id
        )
        """,
    )
    fun deleteOrphanArtists()

    @Delete
    fun delete(artist: ArtistEntity)
}
