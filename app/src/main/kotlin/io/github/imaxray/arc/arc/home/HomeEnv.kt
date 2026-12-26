package io.github.imaxray.arc.arc.home

import io.github.imaxray.arc.arc.Usage
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController
import io.github.imaxray.arc.innertube.models.AlbumItem
import io.github.imaxray.arc.innertube.models.ArtistItem
import io.github.imaxray.arc.innertube.models.EpisodeItem
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.innertube.models.PodcastItem
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.arc.isOwnFile
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.PlayerConnection
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import io.github.imaxray.arc.ui.component.MenuState
import io.github.imaxray.arc.ui.menu.PlaylistMenu
import io.github.imaxray.arc.ui.menu.SongMenu
import io.github.imaxray.arc.ui.menu.YouTubeAlbumMenu
import io.github.imaxray.arc.ui.menu.YouTubeArtistMenu
import io.github.imaxray.arc.ui.menu.YouTubePlaylistMenu
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.viewmodels.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun shouldOpenLocalPlaylist(playlist: Playlist?): Boolean =
    playlist != null && (playlist.playlist.isEditable || playlist.songCount > 0)

internal fun resolveHomePlaylistRoute(
    itemId: String,
    isPinnedLocal: Boolean,
    localPlaylist: Playlist?,
): String {
    if (isPinnedLocal) return "local_playlist/$itemId"
    val normalized = itemId.removePrefix("VL")
    if (normalized == "LM") return "auto_playlist/liked"
    if (shouldOpenLocalPlaylist(localPlaylist)) return "local_playlist/${localPlaylist!!.id}"
    return "online_playlist/$normalized"
}

/** What every Home module needs from the screen around it. Built once per screen size. */
@Stable
class HomeEnv(
    val viewModel: HomeViewModel,
    val navController: NavController,
    val playerConnection: PlayerConnection,
    val menuState: MenuState,
    val haptic: HapticFeedback,
    val scope: CoroutineScope,
    val database: MusicDatabase,
    val isListenTogetherGuest: Boolean,
    val autoRadioQueue: Boolean,
    val mediaMetadata: State<MediaMetadata?>,
    val isPlaying: State<Boolean>,
    val pinnedTypes: State<Map<String, String>>,
    val listState: LazyListState,
    val width: Dp,
    val height: Dp,
) {
    /** Width of one column in the side-scrolling song grids: nearly the whole screen on phones, half on tablets. */
    val rowGridFactor: Float get() = if (width * 0.475f >= Dp(320f)) 0.475f else 0.9f

    fun isActive(id: String?): Boolean = id != null && id in listOf(mediaMetadata.value?.album?.id, mediaMetadata.value?.id)

    fun openYtItem(item: YTItem) {
        Usage.homeTap(
            when (item) {
                is SongItem, is EpisodeItem -> "song:${item.id}"
                is AlbumItem -> "album:${item.id}"
                is ArtistItem -> "artist:${item.id}"
                is PlaylistItem -> if (pinnedTypes.value[item.id] == "LOCAL_PLAYLIST") "local_playlist:${item.id}" else Usage.listKey(item.id)
                is PodcastItem -> "podcast:${item.id}"
            },
            item.title,
        )
        when (item) {
            is SongItem -> {
                if (!isListenTogetherGuest) {
                    playerConnection.playQueue(
                        if (autoRadioQueue && !isOwnFile(item.id)) {
                            YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata())
                        } else {
                            ListQueue(title = item.title, items = listOf(item.toMediaItem()))
                        },
                    )
                }
            }

            is AlbumItem -> navController.navigate("album/${item.id}")

            is ArtistItem -> navController.navigate("artist/${item.id}")

            is PlaylistItem -> {
                val isPinnedLocal = pinnedTypes.value[item.id] == "LOCAL_PLAYLIST"
                val normalized = item.id.removePrefix("VL")
                if (isPinnedLocal || normalized == "LM") {
                    navController.navigate(resolveHomePlaylistRoute(item.id, isPinnedLocal, null))
                } else {
                    scope.launch {
                        val local = withContext(Dispatchers.IO) { findLocalPlaylist(item.id, isPinnedLocal = false) }
                        navController.navigate(resolveHomePlaylistRoute(item.id, isPinnedLocal = false, localPlaylist = local))
                    }
                }
            }

            is PodcastItem -> navController.navigate("online_podcast/${item.id}")

            is EpisodeItem -> {
                if (!isListenTogetherGuest) {
                    playerConnection.playQueue(ListQueue(title = item.title, items = listOf(item.toMediaMetadata().toMediaItem())))
                }
            }
        }
    }

    private suspend fun findLocalPlaylist(itemId: String, isPinnedLocal: Boolean): Playlist? {
        if (isPinnedLocal) return database.playlist(itemId).first()
        val normalized = itemId.removePrefix("VL")
        return database.playlistByBrowseId(itemId).first()
            ?: normalized.takeIf { it != itemId }?.let { database.playlistByBrowseId(it).first() }
            ?: database.playlistByBrowseId("VL$normalized").first()
    }

    /** Opens an item's menu. A hold on a [homeTile] gives the haptic; rows and ⋮ buttons call [holdHaptic] themselves. */
    fun showYtItemMenu(item: YTItem) {
        if (item is PlaylistItem) {
            val isPinnedLocal = pinnedTypes.value[item.id] == "LOCAL_PLAYLIST"
            scope.launch {
                val local = withContext(Dispatchers.IO) { findLocalPlaylist(item.id, isPinnedLocal) }
                if (isPinnedLocal) {
                    if (local != null) {
                        menuState.show { PlaylistMenu(playlist = local, coroutineScope = scope, onDismiss = menuState::dismiss) }
                    }
                } else if (shouldOpenLocalPlaylist(local)) {
                    menuState.show { PlaylistMenu(playlist = local!!, coroutineScope = scope, onDismiss = menuState::dismiss) }
                } else {
                    menuState.show { YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss) }
                }
            }
            return
        }
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(song = item, onDismiss = menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(albumItem = item, onDismiss = menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                is PodcastItem -> YouTubePlaylistMenu(playlist = item.asPlaylistItem(), coroutineScope = scope, onDismiss = menuState::dismiss)
                is EpisodeItem -> YouTubeSongMenu(song = item.asSongItem(), onDismiss = menuState::dismiss)
                is PlaylistItem -> Unit
            }
        }
    }

    /** A library song tapped on Home: pause or resume it if it's playing, otherwise start it (with a radio if that's on). */
    fun playSong(song: Song) {
        if (isListenTogetherGuest) return
        Usage.homeTap("song:${song.id}", song.title)
        if (song.id == mediaMetadata.value?.id) {
            playerConnection.togglePlayPause()
        } else {
            playerConnection.playQueue(
                if (autoRadioQueue && !isOwnFile(song.id)) {
                    YouTubeQueue.radio(song.toMediaMetadata())
                } else {
                    ListQueue(title = song.title, items = listOf(song.toMediaItem()))
                },
            )
        }
    }

    fun holdHaptic() = haptic.performHapticFeedback(HapticFeedbackType.LongPress)

    fun showSongMenu(song: Song) {
        menuState.show { SongMenu(originalSong = song, onDismiss = menuState::dismiss) }
    }

    /** A YouTube song tapped on Home: start it, with its radio if that's on. */
    fun playYtSong(song: SongItem) {
        if (isListenTogetherGuest) return
        Usage.homeTap("song:${song.id}", song.title)
        playerConnection.playQueue(
            if (autoRadioQueue) {
                YouTubeQueue(song.endpoint ?: WatchEndpoint(videoId = song.id), song.toMediaMetadata())
            } else {
                ListQueue(title = song.title, items = listOf(song.toMediaItem()))
            },
        )
    }

    fun playAll(title: String, items: List<androidx.media3.common.MediaItem>) {
        if (isListenTogetherGuest || items.isEmpty()) return
        Usage.homeTap("module:$title", title)
        playerConnection.playQueue(ListQueue(title = title, items = items))
    }
}
