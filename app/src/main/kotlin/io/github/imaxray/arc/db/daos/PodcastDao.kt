/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.db.daos

import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomWarnings
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import io.github.imaxray.arc.constants.SongSortType
import io.github.imaxray.arc.db.entities.Artist
import io.github.imaxray.arc.db.entities.PodcastEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.extensions.reversed
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface PodcastDao {
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND inLibrary IS NOT NULL ORDER BY inLibrary")
    suspend fun savedEpisodeEntitiesByCreateDateAsc(): List<SongEntity>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 ORDER BY inLibrary")
    fun podcastEpisodesByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND isDownloaded = 1 ORDER BY dateDownload")
    fun downloadedPodcastEpisodesByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND isDownloaded = 1 ORDER BY title")
    fun downloadedPodcastEpisodesByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND isDownloaded = 1 ORDER BY totalPlayTime")
    fun downloadedPodcastEpisodesByPlayTimeAsc(): Flow<List<Song>>

    // Saved episodes (in library but not necessarily downloaded)
    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND inLibrary IS NOT NULL ORDER BY inLibrary DESC")
    fun savedPodcastEpisodesByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND inLibrary IS NOT NULL ORDER BY title")
    fun savedPodcastEpisodesByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isEpisode = 1 AND inLibrary IS NOT NULL ORDER BY totalPlayTime")
    fun savedPodcastEpisodesByPlayTimeAsc(): Flow<List<Song>>

    fun savedPodcastEpisodes(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> savedPodcastEpisodesByCreateDateAsc()
        SongSortType.NAME ->
            savedPodcastEpisodesByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }
        SongSortType.ARTIST ->
            savedPodcastEpisodesByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { song ->
                    song.orderedArtists.joinToString("") { it.name }
                })
            }
        SongSortType.PLAY_TIME -> savedPodcastEpisodesByPlayTimeAsc()
    }.map { it.reversed(descending) }

    fun downloadedPodcastEpisodes(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> downloadedPodcastEpisodesByCreateDateAsc()
        SongSortType.NAME ->
            downloadedPodcastEpisodesByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }
        SongSortType.ARTIST ->
            downloadedPodcastEpisodesByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { song ->
                    song.orderedArtists.joinToString("") { it.name }
                })
            }
        SongSortType.PLAY_TIME -> downloadedPodcastEpisodesByPlayTimeAsc()
    }.map { it.reversed(descending) }

    // Podcast methods

    @Query("SELECT * FROM podcast WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt DESC")
    fun subscribedPodcasts(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcast WHERE id = :id")
    fun podcast(id: String): Flow<PodcastEntity?>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("""
        SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount
        FROM artist
        WHERE artist.bookmarkedAt IS NOT NULL
        AND artist.isPodcastChannel = 1
        ORDER BY artist.name COLLATE NOCASE ASC
    """)
    fun bookmarkedPodcastChannels(): Flow<List<Artist>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(podcast: PodcastEntity): Long

    @Update
    fun update(podcast: PodcastEntity)

    @Upsert
    fun upsert(podcast: PodcastEntity)

    @Delete
    fun delete(podcast: PodcastEntity)
}
