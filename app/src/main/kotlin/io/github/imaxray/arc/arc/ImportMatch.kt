package io.github.imaxray.arc.arc

import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import io.github.imaxray.arc.match.SongMatch

/** Finds an imported song (Spotify, CSV, M3U) on YouTube Music; [SongMatch] picks among the results. */
object ImportMatch {
    /** Null when YouTube has nothing; search errors are retried, since a lost song is never noticed in a long playlist. */
    suspend fun find(title: String, artists: List<String>, seconds: Int, album: String = ""): SongItem? {
        val query = "$title - ${artists.joinToString(" ")}"
        repeat(3) { attempt ->
            try {
                val items = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items
                return SongMatch.best(title, artists, seconds, items.filterIsInstance<SongItem>().distinctBy { it.id }, album) {
                    SongMatch.Facts(it.title, it.artists.map { a -> a.name }, it.duration, it.album?.name)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(500L * (attempt + 1))
            }
        }
        return null
    }
}
