/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.ui.platform.LocalConfiguration
import io.github.imaxray.arc.arc.arriveWhen
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.constants.ListItemHeight
import io.github.imaxray.arc.ui.component.NavigationTitle
import io.github.imaxray.arc.ui.component.YouTubeListItem
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import io.github.imaxray.arc.innertube.models.AlbumItem
import io.github.imaxray.arc.innertube.models.ArtistItem
import io.github.imaxray.arc.innertube.models.EpisodeItem
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.innertube.models.PodcastItem
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.GridItemSize
import io.github.imaxray.arc.constants.GridItemsSizeKey
import io.github.imaxray.arc.constants.GridThumbnailHeight
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.LoadErrorCard
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.YouTubeGridItem
import io.github.imaxray.arc.ui.component.shimmer.GridItemPlaceHolder
import io.github.imaxray.arc.ui.component.shimmer.ShimmerHost
import io.github.imaxray.arc.ui.menu.YouTubeAlbumMenu
import io.github.imaxray.arc.ui.menu.YouTubeArtistMenu
import io.github.imaxray.arc.ui.menu.YouTubePlaylistMenu
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.viewmodels.YouTubeBrowseViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun YouTubeBrowseScreen(
    navController: NavController,
    viewModel: YouTubeBrowseViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val browseResult by viewModel.result.collectAsStateWithLifecycle()
    val loadFailed by viewModel.loadFailed.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

    val sections = browseResult?.items.orEmpty().filter { it.items.isNotEmpty() }

    val onClick: (YTItem) -> Unit = { item ->
        when (item) {
            is SongItem, is EpisodeItem -> {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.togglePlayPause()
                } else {
                    val metadata = if (item is SongItem) item.toMediaMetadata() else (item as EpisodeItem).toMediaMetadata()
                    playerConnection.playQueue(YouTubeQueue.radio(metadata))
                }
            }

            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
            is PodcastItem -> navController.navigate("online_podcast/${item.id}")
        }
    }
    val onLongClick: (YTItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(song = item, onDismiss = menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(albumItem = item, onDismiss = menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                is PlaylistItem -> YouTubePlaylistMenu(playlist = item, coroutineScope = coroutineScope, onDismiss = menuState::dismiss)
                is PodcastItem -> YouTubePlaylistMenu(playlist = item.asPlaylistItem(), coroutineScope = coroutineScope, onDismiss = menuState::dismiss)
                is EpisodeItem -> YouTubeSongMenu(song = item.asSongItem(), onDismiss = menuState::dismiss)
            }
        }
    }
    val isActive: (YTItem) -> Boolean = { item ->
        when (item) {
            is SongItem -> mediaMetadata?.id == item.id
            is AlbumItem -> mediaMetadata?.album?.id == item.id
            else -> false
        }
    }

    // Mood and genre pages come in titled sections (songs, playlists, videos, albums); "see all" pages are one long section.
    val arrival = Modifier.arriveWhen(browseResult != null || loadFailed)
    if (sections.size > 1) {
        val rowWidth = LocalConfiguration.current.screenWidthDp.dp * 0.9f
        LazyColumn(modifier = arrival, contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()) {
            sections.forEachIndexed { index, section ->
                section.title?.let { title -> item(key = "yt_browse_title_$index") { NavigationTitle(title = title) } }
                item(key = "yt_browse_section_$index") {
                    if (section.items.all { it is SongItem }) {
                        val songs = section.items.distinctBy { it.id }
                        LazyHorizontalGrid(
                            rows = GridCells.Fixed(minOf(4, songs.size)),
                            modifier = Modifier.fillMaxWidth().height(ListItemHeight * minOf(4, songs.size)),
                        ) {
                            items(songs, key = { it.id }) { song ->
                                YouTubeListItem(
                                    item = song,
                                    isActive = isActive(song),
                                    isPlaying = isPlaying,
                                    isSwipeable = false,
                                    modifier = Modifier.width(rowWidth).combinedClickable(onClick = { onClick(song) }, onLongClick = { onLongClick(song) }),
                                )
                            }
                        }
                    } else {
                        LazyRow {
                            items(section.items.distinctBy { it.id }, key = { it.id }) { item ->
                                YouTubeGridItem(
                                    item = item,
                                    isActive = isActive(item),
                                    isPlaying = isPlaying,
                                    coroutineScope = coroutineScope,
                                    modifier = Modifier.combinedClickable(onClick = { onClick(item) }, onLongClick = { onLongClick(item) }),
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = arrival,
        ) {
            if (browseResult == null && loadFailed) {
                item(span = { GridItemSpan(maxLineSpan) }) { LoadErrorCard(onRetry = viewModel::load) }
            } else if (browseResult == null) {
                items(8) {
                    ShimmerHost {
                        GridItemPlaceHolder(fillMaxWidth = true)
                    }
                }
            }

            items(
                items = sections.flatMap { it.items }.distinctBy { it.id },
                key = { "yt_browse_${it.id}" },
            ) { item ->
                YouTubeGridItem(
                    item = item,
                    isActive = isActive(item),
                    isPlaying = isPlaying,
                    fillMaxWidth = true,
                    coroutineScope = coroutineScope,
                    modifier = Modifier.combinedClickable(onClick = { onClick(item) }, onLongClick = { onLongClick(item) }).animateItem(),
                )
            }
        }
    }

    TopAppBar(
        title = { Text(browseResult?.title.orEmpty()) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        },
    )
}
