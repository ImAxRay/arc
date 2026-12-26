/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.extensions

import java.text.Collator
import java.util.Locale
import io.github.imaxray.arc.db.entities.Album
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.Song

fun <T> List<T>.reversed(reversed: Boolean) = if (reversed) asReversed() else this

fun <T> MutableList<T>.move(
    fromIndex: Int,
    toIndex: Int,
): MutableList<T> {
    add(toIndex, removeAt(fromIndex))
    return this
}

// Extension function to filter explicit content for local Song entities
fun List<Song>.filterExplicit(enabled: Boolean = true) =
    if (enabled) {
        filter { !it.song.explicit }
    } else {
        this
    }

// Extension function to filter video songs for local Song entities
fun List<Song>.filterVideoSongs(enabled: Boolean = true) =
    if (enabled) {
        filter { !it.song.isVideo }
    } else {
        this
    }

// Extension function to filter explicit content for local Album entities
fun List<Album>.filterExplicitAlbums(enabled: Boolean = true) =
    if (enabled) {
        filter { !it.album.explicit }
    } else {
        this
    }

// Extension function to filter YouTube Shorts playlist
fun List<Playlist>.filterYoutubeShorts(enabled: Boolean = false) =
    if (enabled) {
        filterNot { it.playlist.browseId?.startsWith("SS") == true }
    } else {
        this
    }

/** By first artist, then album, so one artist's songs stay together. */
fun <T> List<T>.sortedByArtist(song: (T) -> Song): List<T> {
    val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
    fun key(text: String?) = collator.getCollationKey(text.orEmpty())
    return map { item -> Triple(key(song(item).orderedArtists.firstOrNull()?.name), key(song(item).album?.title), item) }
        .sortedWith(compareBy({ it.first }, { it.second }))
        .map { it.third }
}
