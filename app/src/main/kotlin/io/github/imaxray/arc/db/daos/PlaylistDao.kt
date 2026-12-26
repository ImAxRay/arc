/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.db.daos

import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.constants.PlaylistSortType
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.PlaylistEntity
import io.github.imaxray.arc.db.entities.PlaylistSong
import io.github.imaxray.arc.db.entities.PlaylistSongMap
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.reversed
import java.text.Collator
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface PlaylistDao {
    @Query(
        """
        SELECT songId FROM playlist_song_map
        WHERE playlistId = :playlistId
        ORDER BY position
        """,
    )
    suspend fun playlistSongIds(playlistId: String): List<String>

    @Query(
        """
        SELECT song.id FROM song
        JOIN playlist_song_map ON playlist_song_map.songId = song.id
        WHERE playlist_song_map.playlistId = :playlistId
          AND NOT EXISTS (
              SELECT 1 FROM song_artist_map WHERE song_artist_map.songId = song.id
          )
        """,
    )
    suspend fun playlistSongIdsWithoutArtists(playlistId: String): List<String>

    @Query("SELECT * FROM playlist ORDER BY name")
    suspend fun playlistEntitiesByNameAsc(): List<PlaylistEntity>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    fun playlistSongs(playlistId: String): Flow<List<PlaylistSong>>

    @Transaction
    @Query(
        "SELECT * FROM playlist_song_map WHERE playlistId = :playlistId " +
            "ORDER BY position, id LIMIT :limit OFFSET :offset",
    )
    suspend fun playlistSongs(playlistId: String, limit: Int, offset: Int): List<PlaylistSong>

    @Transaction
    @Query(
        """
        SELECT DISTINCT song.*
        FROM song
        JOIN playlist_song_map ON playlist_song_map.songId = song.id
        JOIN playlist ON playlist.id = playlist_song_map.playlistId
        WHERE playlist.bookmarkedAt IS NOT NULL
        """,
    )
    fun songsInBookmarkedPlaylists(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE dateDownload IS NOT NULL AND isDownloaded = 0")
    fun cachePlaylistSongs(): Flow<List<Song>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY rowId")
    fun playlistsByCreateDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount " +
            "FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY rowId LIMIT :limit OFFSET :offset",
    )
    suspend fun playlistsByCreateDateAsc(limit: Int, offset: Int): List<Playlist>

    @Query("SELECT browseId FROM playlist WHERE bookmarkedAt IS NOT NULL AND browseId IS NOT NULL")
    suspend fun bookmarkedPlaylistBrowseIds(): List<String>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY lastUpdateTime",
    )
    fun playlistsByUpdatedDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    fun playlistsByNameAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun playlistsBySongCountAsc(): Flow<List<Playlist>>

    fun playlists(
        sortType: PlaylistSortType,
        descending: Boolean,
    ) = when (sortType) {
        PlaylistSortType.CREATE_DATE -> playlistsByCreateDateAsc()
        PlaylistSortType.NAME ->
            playlistsByNameAsc().map { playlists ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                playlists.sortedWith(compareBy(collator) { it.playlist.name })
            }

        PlaylistSortType.SONG_COUNT -> playlistsBySongCountAsc()
        PlaylistSortType.LAST_UPDATED -> playlistsByUpdatedDateAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE id = :playlistId")
    fun playlist(playlistId: String): Flow<Playlist?>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE browseId = :browseId")
    fun playlistByBrowseId(browseId: String): Flow<Playlist?>

    @Query("SELECT songId from playlist_song_map WHERE playlistId = :playlistId AND songId IN (:songIds)")
    suspend fun playlistDuplicates(
        playlistId: String,
        songIds: List<String>,
    ): List<String>

    @Query("UPDATE playlist SET lastUpdateTime = :now WHERE id = :playlistId")
    fun updatePlaylistLastUpdated(
        playlistId: String,
        now: LocalDateTime = LocalDateTime.now(),
    )

    @Query("UPDATE playlist_song_map SET position = position + :delta WHERE playlistId = :playlistId")
    fun shiftPlaylistSongPositions(playlistId: String, delta: Int)

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_song_map WHERE playlistId = :playlistId")
    fun nextPlaylistSongPosition(playlistId: String): Int

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) " +
                "AS songCount FROM playlist WHERE id = :playlistId"
    )
    fun playlistBlocking(playlistId: String): Playlist?

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE name LIKE '%' || :query || '%' ORDER BY name LIKE :query DESC, name LIKE :query || '%' DESC LIMIT :previewSize",
    )
    fun searchPlaylists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Playlist>>

    @Transaction
    @Query(
        """
        UPDATE playlist_song_map SET position =
            CASE
                WHEN position < :fromPosition THEN position + 1
                WHEN position > :fromPosition THEN position - 1
                ELSE :toPosition
            END
        WHERE playlistId = :playlistId AND position BETWEEN MIN(:fromPosition, :toPosition) AND MAX(:fromPosition, :toPosition)
    """,
    )
    fun move(
        playlistId: String,
        fromPosition: Int,
        toPosition: Int,
    )

    @Transaction
    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId")
    fun clearPlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: PlaylistSongMap)

    @Update
    fun update(playlist: PlaylistEntity)

    @Update
    fun update(map: PlaylistSongMap)

    @Update
    fun update(playlistEntity: PlaylistEntity, playlistItem: PlaylistItem) {
        update(
            playlistEntity.copy(
                name = playlistItem.title,
                browseId = playlistItem.id,
                thumbnailUrl = playlistItem.thumbnail,
                isEditable = playlistItem.isEditable,
                remoteSongCount = playlistItem.songCountText?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() },
                playEndpointParams = playlistItem.playEndpoint?.params,
                shuffleEndpointParams = playlistItem.shuffleEndpoint?.params,
                radioEndpointParams = playlistItem.radioEndpoint?.params
            )
        )
    }

    @Delete
    fun delete(playlist: PlaylistEntity)

    @Delete
    fun delete(playlistSongMap: PlaylistSongMap)

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE songId = :songId")
    fun playlistSongMaps(songId: String): List<PlaylistSongMap>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId AND position >= :from ORDER BY position")
    fun playlistSongMaps(
        playlistId: String,
        from: Int,
    ): List<PlaylistSongMap>
}
