/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.extensions

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC
import androidx.media3.session.MediaConstants.EXTRAS_KEY_IS_EXPLICIT
import androidx.media3.session.MediaConstants.EXTRAS_VALUE_ATTRIBUTE_PRESENT
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.arc.ArtProvider
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.utils.ArtistNameAliases

val MediaItem.metadata: MediaMetadata?
    get() = localConfiguration?.tag as? MediaMetadata

fun Song.toMediaItem() = toMediaMetadata().toMediaItem()

fun SongItem.toMediaItem() = toMediaMetadata().toMediaItem()

fun MediaMetadata.toMediaItem(): MediaItem {
    val resolvedMetadata = withResolvedArtistNameAliases()
    val artistNames = resolvedMetadata.artists.joinToString { it.name }
    return MediaItem.Builder()
        .setMediaId(resolvedMetadata.id)
        .setUri(resolvedMetadata.id)
        .setCustomCacheKey(resolvedMetadata.id)
        .setTag(resolvedMetadata)
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(resolvedMetadata.title)
                .setSubtitle(artistNames)
                .setArtist(artistNames)
                .setArtworkUri(ArtProvider.sharedUri(resolvedMetadata.thumbnailUrl))
                .setAlbumTitle(resolvedMetadata.album?.title)
                .setAlbumArtist(resolvedMetadata.artists.firstOrNull()?.name)
                .setDisplayTitle(resolvedMetadata.title)
                .setMediaType(MEDIA_TYPE_MUSIC)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(Bundle().apply {
                    resolvedMetadata.thumbnailUrl?.let { putString("artwork_uri", it) }
                    if (resolvedMetadata.explicit) putLong(EXTRAS_KEY_IS_EXPLICIT, EXTRAS_VALUE_ATTRIBUTE_PRESENT)
                })
                .build(),
        ).build()
}

fun MediaMetadata.withResolvedArtistNameAliases(): MediaMetadata {
    val resolvedArtists =
        artists.map { artist ->
            artist.copy(name = ArtistNameAliases.resolve(artist.id, artist.name))
        }
    return if (resolvedArtists == artists) this else copy(artists = resolvedArtists)
}

fun MediaItem.withUpdatedMetadata(updatedMetadata: MediaMetadata): MediaItem {
    val resolvedMetadata = updatedMetadata.withResolvedArtistNameAliases()
    val artistNames = resolvedMetadata.artists.joinToString { it.name }
    return buildUpon()
        .setTag(resolvedMetadata)
        .setMediaMetadata(
            mediaMetadata.buildUpon()
                .setTitle(resolvedMetadata.title)
                .setDisplayTitle(resolvedMetadata.title)
                .setSubtitle(artistNames)
                .setArtist(artistNames)
                .setArtworkUri(ArtProvider.sharedUri(resolvedMetadata.thumbnailUrl))
                .setAlbumTitle(resolvedMetadata.album?.title)
                .setAlbumArtist(resolvedMetadata.artists.firstOrNull()?.name)
                .setExtras(Bundle().apply {
                    resolvedMetadata.thumbnailUrl?.let { putString("artwork_uri", it) }
                    if (resolvedMetadata.explicit) putLong(EXTRAS_KEY_IS_EXPLICIT, EXTRAS_VALUE_ATTRIBUTE_PRESENT)
                })
                .build(),
        ).build()
}
