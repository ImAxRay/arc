/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback.queues

import androidx.media3.common.MediaItem
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.models.MediaMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import java.io.IOException

class YouTubeQueue(
    private var endpoint: WatchEndpoint,
    override val preloadItem: MediaMetadata? = null,
    /** Shown as the queue's name in place of YouTube's own (the die's mixes stay a mystery). */
    private val titleOverride: String? = null,
) : Queue {
    // a song's own radio (RDAMVM) is counted as the song, not as a list
    override val sourceId = endpoint.playlistId?.takeUnless { it.startsWith("RDAMVM") }
    private var continuation: String? = null
    private val maxRetries = 3
    private var keepClips = false

    private class EmptyRadioQueueException : IllegalStateException()

    override suspend fun getInitialStatus(): Queue.Status {
        return withContext(IO) {
            var lastException: Throwable? = null

            if (endpoint.videoId != null && endpoint.playlistId == null) {
                endpoint = WatchEndpoint(
                    videoId = endpoint.videoId,
                    playlistId = "RDAMVM${endpoint.videoId}"
                )
            }

            val isRadioRequest =
                endpoint.playlistId?.startsWith("RDAMVM") == true ||
                (endpoint.videoId != null && endpoint.playlistId == null)

            for (attempt in 0..maxRetries) {
                try {
                    val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
                    
                    var items = nextResult.items
                    val relEndpoint = nextResult.relatedEndpoint
                    
                    if (isRadioRequest && continuation == null && items.size <= 1) {
                        if (endpoint.playlistId?.startsWith("RDAMVM") == true) {
                            throw EmptyRadioQueueException()
                        } else if (relEndpoint != null) {
                            val relatedPage = YouTube.related(relEndpoint).getOrNull()
                            if (relatedPage != null && relatedPage.songs.isNotEmpty()) {
                                val relatedSongs = relatedPage.songs.filter { it.id != endpoint.videoId }
                                items = items + relatedSongs
                            }
                        }
                    }

                    val selected = items.getOrNull(nextResult.currentIndex ?: 0)
                    if (songsOnly()) {
                        val songs = items.filter { it === selected || !it.isClip() }
                        // A radio seeded from a music video is almost all videos: dropping them would leave one song.
                        if (songs.size >= minOf(MIN_SONGS, items.size)) items = songs else keepClips = true
                    }
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    return@withContext Queue.Status(
                        title = titleOverride ?: nextResult.title,
                        items = items.map { it.toMediaItem() },
                        mediaItemIndex = items.indexOf(selected).coerceAtLeast(0),
                    )
                } catch (e: Exception) {
                    lastException = e
                    if (
                        e is EmptyRadioQueueException &&
                        endpoint.playlistId?.startsWith("RDAMVM") == true &&
                        endpoint.videoId != null
                    ) {
                        endpoint = WatchEndpoint(videoId = endpoint.videoId)
                        // It will loop again and try with just videoId
                    }
                }
            }
            throw lastException ?: Exception("Failed to get initial status")
        }
    }

    private fun songsOnly(): Boolean {
        val playlist = endpoint.playlistId
        val radio = playlist == null || (playlist.startsWith("RD") && !playlist.startsWith("RDCLAK"))
        return radio && io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly
    }

    private fun io.github.imaxray.arc.innertube.models.SongItem.isClip() =
        musicVideoType != null && musicVideoType != io.github.imaxray.arc.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_ATV

    override fun hasNextPage(): Boolean = continuation != null

    override suspend fun nextPage(): List<MediaItem> {
        return withContext(IO) {
            var lastException: Throwable? = null

            for (attempt in 0..maxRetries) {
                try {
                    val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    return@withContext nextResult.items
                        .filter { keepClips || !songsOnly() || !it.isClip() }
                        .map { it.toMediaItem() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastException = e
                }
            }
            // Offline: keep the place, so the next song change tries again.
            if (lastException !is IOException) continuation = null
            throw lastException ?: Exception("Failed to get next page")
        }
    }

    companion object {
        private const val MIN_SONGS = 5

        /**
         * Creates a radio queue based on a song.
         * Explicitly requests the RDAMVM playlist to trigger automotive/radio mixing.
         */
        fun radio(song: MediaMetadata): YouTubeQueue {
            return YouTubeQueue(
                WatchEndpoint(
                    videoId = song.id,
                    playlistId = "RDAMVM${song.id}"
                ),
                song
            )
        }
    }
}
