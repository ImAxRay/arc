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
import io.github.imaxray.arc.db.entities.Album
import io.github.imaxray.arc.db.entities.Artist
import io.github.imaxray.arc.db.entities.Event
import io.github.imaxray.arc.db.entities.EventWithSong
import io.github.imaxray.arc.db.entities.PlayCountEntity
import io.github.imaxray.arc.db.entities.RecognitionHistory
import io.github.imaxray.arc.db.entities.SearchHistory
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SongWithStats
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface StatsHistoryDao {
    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT relatedSongId, COUNT(1) AS referredCount
              FROM related_song_map
              WHERE songId IN (SELECT songId
                               FROM (SELECT songId
                                     FROM event
                                     ORDER BY ROWID DESC
                                     LIMIT 5)
                               UNION
                               SELECT songId
                               FROM (SELECT songId
                                     FROM event
                                     WHERE timestamp > :now - 86400000 * 7
                                     GROUP BY songId
                                     ORDER BY SUM(playTime) DESC
                                     LIMIT 5)
                               UNION
                               SELECT id
                               FROM (SELECT id
                                     FROM song
                                     ORDER BY totalPlayTime DESC
                                     LIMIT 10))
              GROUP BY relatedSongId) map
                 JOIN song ON song.id = map.relatedSongId
        ORDER BY map.referredCount DESC
        LIMIT 100
    """,
    )
    fun quickPicks(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT s.id, s.title, s.thumbnailUrl, s.isVideo,
               (SELECT name FROM artist WHERE id = sam.artistId) as artistName,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song s
        LEFT JOIN song_artist_map sam ON s.id = sam.songId
        JOIN (SELECT songId
              FROM event
              WHERE timestamp > :fromTimeStamp
                AND timestamp <= :toTimeStamp
              GROUP BY songId
              ORDER BY SUM(playTime) DESC
              LIMIT :limit OFFSET :offset) AS top_songs ON s.id = top_songs.songId
        GROUP BY s.id
        ORDER BY timeListened DESC
        """,
    )
    fun mostPlayedSongsStats(
        fromTimeStamp: LocalDateTime,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: LocalDateTime? = LocalDateTime.now(),
    ): Flow<List<SongWithStats>>

    // Time Transfer
    @Query("UPDATE event SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun transferEvents(fromSongId: String, toSongId: String): Int

    // 1) Load source rows
    @Query("SELECT * FROM playCount WHERE song = :fromSongId")
    suspend fun getPlayCountsForSong(fromSongId: String): List<PlayCountEntity>

    // 2) Try to add into existing target row
    @Query(
        """
    UPDATE playCount
    SET count = count + :delta
    WHERE song = :toSongId AND year = :year AND month = :month
    """,
    )
    suspend fun addToPlayCountRow(toSongId: String, year: Int, month: Int, delta: Int): Int

    // 3) Insert new target row if none existed
    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertPlayCountRow(row: PlayCountEntity): Long

    @Query("DELETE FROM playCount WHERE song = :fromSongId")
    suspend fun deletePlayCountsForSong(fromSongId: String): Int

    @Transaction
    suspend fun transferSongStats(fromSongId: String, toSongId: String) {
        require(fromSongId != toSongId) { "fromSongId and toSongId must differ" }

        val movedPlayTime = getTotalPlayTimeForSong(fromSongId) ?: 0L

        // 1) move events (source loses them)
        transferEvents(fromSongId, toSongId)

        // 2) merge playCount rows into target and remove source rows
        val rows = getPlayCountsForSong(fromSongId)
        for (r in rows) {
            val updated = addToPlayCountRow(toSongId, r.year, r.month, r.count)
            if (updated == 0) {
                // no target row existed -> create it
                insertPlayCountRow(
                    PlayCountEntity(
                        song = toSongId,
                        year = r.year,
                        month = r.month,
                        count = r.count,
                    ),
                )
            }
        }
        deletePlayCountsForSong(fromSongId)

        if (movedPlayTime != 0L) {
            incrementTotalPlayTime(toSongId, movedPlayTime)
            incrementTotalPlayTime(fromSongId, -movedPlayTime)
        }
    }

    // Time Transfer

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT song.*,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song
        JOIN (SELECT songId
                     FROM event
                     WHERE timestamp > :fromTimeStamp
                     AND timestamp <= :toTimeStamp
                     GROUP BY songId
                     ORDER BY SUM(playTime) DESC
                     LIMIT :limit OFFSET :offset)
        ON song.id = songId
    """,
    )
    fun mostPlayedSongs(
        fromTimeStamp: LocalDateTime,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: LocalDateTime? = LocalDateTime.now(),
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCount,
               (SELECT SUM(event.playTime)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM artist
                 JOIN(SELECT artistId, SUM(songTotalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                     FROM event
                                     WHERE timestamp > :fromTimeStamp
                                     AND timestamp <= :toTimeStamp
                                     GROUP BY songId) AS e
                                    ON song_artist_map.songId = e.songId
                      GROUP BY artistId
                      ORDER BY totalPlayTime DESC
                      LIMIT :limit
                      OFFSET :offset)
                     ON artist.id = artistId
    """,
    )
    fun mostPlayedArtists(
        fromTimeStamp: LocalDateTime,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: LocalDateTime? = LocalDateTime.now(),
    ): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
    SELECT album.*,
           COUNT(DISTINCT song_album_map.songId) as downloadCount,
           (SELECT COUNT(1)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS songCountListened,
           (SELECT SUM(e.playTime)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS timeListened
    FROM album
    JOIN song_album_map ON album.id = song_album_map.albumId
    WHERE album.id IN (
        SELECT sam.albumId
        FROM event
                 JOIN song_album_map sam ON event.songId = sam.songId
        WHERE event.timestamp > :fromTimeStamp
          AND event.timestamp <= :toTimeStamp
        GROUP BY sam.albumId
        HAVING sam.albumId IS NOT NULL
    )
    GROUP BY album.id
    ORDER BY timeListened DESC
    LIMIT :limit OFFSET :offset
    """
    )
    fun mostPlayedAlbums(
        fromTimeStamp: LocalDateTime,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: LocalDateTime? = LocalDateTime.now(),
    ): Flow<List<Album>>

    @Query("SELECT SUM(playTime) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getTotalPlayTimeInRange(fromTimeStamp: LocalDateTime, toTimeStamp: LocalDateTime): Flow<Long?>

    @Query("SELECT SUM(playTime) FROM event WHERE songId = :songId")
    fun getTotalPlayTimeForSong(songId: String): Long?

    @Query("SELECT COUNT(DISTINCT songId) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getUniqueSongCountInRange(fromTimeStamp: LocalDateTime, toTimeStamp: LocalDateTime): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT artistId)
        FROM event
        JOIN song_artist_map ON event.songId = song_artist_map.songId
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueArtistCountInRange(fromTimeStamp: LocalDateTime, toTimeStamp: LocalDateTime): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT albumId)
        FROM event
        JOIN song ON event.songId = song.id
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueAlbumCountInRange(fromTimeStamp: LocalDateTime, toTimeStamp: LocalDateTime): Flow<Int>

    @Query("SELECT MAX(COALESCE((SELECT sum(count) FROM playCount WHERE song = :songId), 0), (SELECT count(*) FROM event WHERE songId = :songId))")
    fun getLifetimePlayCount(songId: String?): Flow<Int>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT n.songId      AS eid,
                     SUM(playTime) AS oldPlayTime,
                     newPlayTime
              FROM event
                       JOIN
                   (SELECT songId, SUM(playTime) AS newPlayTime
                    FROM event
                    WHERE timestamp > (:now - 86400000 * 30 * 1)
                    GROUP BY songId
                    ORDER BY newPlayTime) as n
                   ON event.songId = n.songId
              WHERE timestamp < (:now - 86400000 * 30 * 1)
              GROUP BY n.songId
              ORDER BY oldPlayTime) AS t
                 JOIN song on song.id = t.eid
        WHERE 0.2 * t.oldPlayTime > t.newPlayTime
        LIMIT 100
    """
    )
    fun forgottenFavorites(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    // Keep only the latest play per song in each section before Room hydrates song relations.
    @Transaction
    @Query(
        """
        SELECT event.*
        FROM event
        JOIN (
            SELECT MAX(id) AS id
            FROM event
            GROUP BY songId,
                CASE
                    WHEN timestamp >= :tomorrowStart THEN 'this_week'
                    WHEN timestamp >= :todayStart THEN 'today'
                    WHEN timestamp >= :yesterdayStart THEN 'yesterday'
                    WHEN timestamp >= :thisMondayStart THEN 'this_week'
                    WHEN timestamp >= :lastMondayStart THEN 'last_week'
                    ELSE strftime('%Y-%m', timestamp / 1000, 'unixepoch')
                END
        ) AS latest_event ON latest_event.id = event.id
        ORDER BY event.id DESC
        """,
    )
    fun historyEvents(
        tomorrowStart: LocalDateTime,
        todayStart: LocalDateTime,
        yesterdayStart: LocalDateTime,
        thisMondayStart: LocalDateTime,
        lastMondayStart: LocalDateTime,
    ): Flow<List<EventWithSong>>

    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId ASC LIMIT 1")
    fun firstEvent(): Flow<EventWithSong?>

    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId DESC LIMIT 1")
    fun latestEvent(): Flow<EventWithSong?>

    /** The last songs played, newest first, each once. */
    @Transaction
    @Query(
        """
        SELECT song.* FROM song
        JOIN (SELECT songId, MAX(id) AS lastId FROM event GROUP BY songId ORDER BY lastId DESC LIMIT :limit) AS recent
        ON song.id = recent.songId
        ORDER BY recent.lastId DESC
        """,
    )
    fun recentSongs(limit: Int): Flow<List<Song>>

    @Query("SELECT COUNT(*) FROM event")
    fun eventCount(): Flow<Int>

    @Transaction
    @Query("DELETE FROM event")
    fun clearListenHistory()

    @Transaction
    @Query("SELECT * FROM search_history WHERE `query` LIKE :query || '%' ORDER BY id DESC")
    fun searchHistory(query: String = ""): Flow<List<SearchHistory>>

    @Transaction
    @Query("DELETE FROM search_history")
    fun clearSearchHistory()

    // Recognition History
    @Transaction
    @Query("SELECT * FROM recognition_history ORDER BY recognizedAt DESC")
    fun recognitionHistory(): Flow<List<RecognitionHistory>>

    @Transaction
    @Query("DELETE FROM recognition_history")
    fun clearRecognitionHistory()

    @Transaction
    @Query("DELETE FROM recognition_history WHERE id = :id")
    fun deleteRecognitionHistoryById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(recognitionHistory: RecognitionHistory): Long

    @Delete
    fun delete(recognitionHistory: RecognitionHistory)

    @Query("UPDATE song SET totalPlayTime = totalPlayTime + :playTime WHERE id = :songId")
    fun incrementTotalPlayTime(songId: String, playTime: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchHistory: SearchHistory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: Event)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playCountEntity: PlayCountEntity): Long

    @Delete
    fun delete(searchHistory: SearchHistory)

    @Delete
    fun delete(event: Event)
}
