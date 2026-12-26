/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.artist

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnItems
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import io.github.imaxray.arc.arc.arriveWhen
import io.github.imaxray.arc.arc.SongSelectionBar
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.selectableSong
import io.github.imaxray.arc.ui.menu.YouTubeSelectionSongMenu
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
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
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.GridItemSize
import io.github.imaxray.arc.constants.GridItemsSizeKey
import io.github.imaxray.arc.constants.GridThumbnailHeight
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.YouTubeGridItem
import io.github.imaxray.arc.ui.component.YouTubeListItem
import io.github.imaxray.arc.ui.component.shimmer.GridItemPlaceHolder
import io.github.imaxray.arc.ui.component.shimmer.ListItemPlaceHolder
import io.github.imaxray.arc.ui.component.shimmer.ShimmerHost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.arc.AlbumPeek
import io.github.imaxray.arc.arc.ArtistSongSort
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.playback.queues.ListQueue
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChipDefaults
import io.github.imaxray.arc.ui.menu.YouTubeAlbumMenu
import io.github.imaxray.arc.ui.menu.YouTubeArtistMenu
import io.github.imaxray.arc.ui.menu.YouTubePlaylistMenu
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.viewmodels.ArtistItemsViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArtistItemsScreen(
    navController: NavController,
    viewModel: ArtistItemsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

    val title by viewModel.title.collectAsStateWithLifecycle()
    val itemsPage by viewModel.itemsPage.collectAsStateWithLifecycle()
    val sortedItems by viewModel.sortedItems.collectAsStateWithLifecycle()
    val songSort by viewModel.songSort.collectAsStateWithLifecycle()
    val sortReversed by viewModel.sortReversed.collectAsStateWithLifecycle()
    var peekedAlbum by remember { mutableStateOf<AlbumItem?>(null) }
    val selection = rememberSongSelection()

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    LaunchedEffect(lazyGridState) {
        snapshotFlow {
            lazyGridState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    val arrival = Modifier.arriveWhen(itemsPage != null)
    if (itemsPage == null) {
        ShimmerHost(
            modifier = Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current),
        ) {
            repeat(8) {
                ListItemPlaceHolder()
            }
        }
    }

    if (itemsPage?.items?.firstOrNull() is SongItem) {
        val pageColumns = LocalPageColumns.current
        LazyColumn(
            state = lazyListState,
            modifier = arrival,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            item(key = "song_sort") {
                val hasPlays = itemsPage?.items.orEmpty().any { (it as? SongItem)?.playsText != null }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ArtistSongSort.entries.filter { it != ArtistSongSort.PLAYS || hasPlays }) { sort ->
                        FilterChip(
                            selected = sort == songSort,
                            onClick = { viewModel.sortSongsBy(sort) },
                            label = { Text(stringResource(sort.label)) },
                            trailingIcon =
                                if (sort == songSort) {
                                    {
                                        Icon(
                                            painterResource(if (sortReversed) R.drawable.arrow_upward else R.drawable.arrow_downward),
                                            null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                        )
                    }
                }
            }

            columnItems(
                items = sortedItems.distinctBy { it.id },
                columns = pageColumns,
                key = { _, item -> "artist_items_list_${item.id}" },
            ) { _, item ->
                val openMenu = {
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
                YouTubeListItem(
                    item = item,
                    isActive =
                        when (item) {
                            is SongItem -> mediaMetadata?.id == item.id
                            is AlbumItem -> mediaMetadata?.album?.id == item.id
                            else -> false
                        },
                    isPlaying = isPlaying,
                    trailingContent = {
                        IconButton(onClick = openMenu) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                            )
                        }
                    },
                    modifier =
                        if (item is SongItem) {
                            Modifier
                                .background(if (item.id in selection.ids) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                                .selectableSong(item.id, selection) {
                                    if (item.id == mediaMetadata?.id) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        playerConnection.playQueue(
                                            YouTubeQueue(
                                                item.endpoint ?: WatchEndpoint(videoId = item.id),
                                                item.toMediaMetadata(),
                                            ),
                                        )
                                    }
                                }
                        } else {
                            Modifier.combinedClickable(
                                onLongClick = openMenu,
                                onClick = {
                                    when (item) {
                                        is AlbumItem -> navController.navigate("album/${item.id}")
                                        is ArtistItem -> navController.navigate("artist/${item.id}")
                                        is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
                                        is PodcastItem -> navController.navigate("online_podcast/${item.id}")
                                        is EpisodeItem -> {
                                            if (item.id == mediaMetadata?.id) {
                                                playerConnection.togglePlayPause()
                                            } else {
                                                playerConnection.playQueue(
                                                    YouTubeQueue(
                                                        item.endpoint ?: WatchEndpoint(videoId = item.id),
                                                        item.toMediaMetadata(),
                                                    ),
                                                )
                                            }
                                        }
                                        is SongItem -> Unit
                                    }
                                },
                            )
                        },
                )
            }

            if (itemsPage?.continuation != null) {
                item(key = "loading") {
                    ShimmerHost {
                        repeat(3) {
                            ListItemPlaceHolder()
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            state = lazyGridState,
            modifier = arrival,
            columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            val gridItems = itemsPage?.items.orEmpty().distinctBy { it.id }
            val gridContent: @Composable LazyGridItemScope.(YTItem) -> Unit = { item ->
                YouTubeGridItem(
                    item = item,
                    isActive =
                        when (item) {
                            is SongItem -> mediaMetadata?.id == item.id
                            is AlbumItem -> mediaMetadata?.album?.id == item.id
                            else -> false
                        },
                    isPlaying = isPlaying,
                    fillMaxWidth = true,
                    coroutineScope = coroutineScope,
                    modifier =
                        Modifier
                            .combinedClickable(
                                onClick = {
                                    when (item) {
                                        is SongItem -> {
                                            playerConnection.playQueue(
                                                YouTubeQueue(
                                                    item.endpoint ?: WatchEndpoint(videoId = item.id),
                                                    item.toMediaMetadata(),
                                                ),
                                            )
                                        }

                                        is AlbumItem -> {
                                            peekedAlbum = if (peekedAlbum?.id == item.id) null else item
                                        }

                                        is ArtistItem -> {
                                            navController.navigate("artist/${item.id}")
                                        }

                                        is PlaylistItem -> {
                                            navController.navigate("online_playlist/${item.id}")
                                        }

                                        is PodcastItem -> {
                                            navController.navigate("online_podcast/${item.id}")
                                        }

                                        is EpisodeItem -> {
                                            playerConnection.playQueue(
                                                YouTubeQueue(
                                                    item.endpoint ?: WatchEndpoint(videoId = item.id),
                                                    item.toMediaMetadata(),
                                                ),
                                            )
                                        }
                                    }
                                },
                                onLongClick = {
                                    menuState.show {
                                        when (item) {
                                            is SongItem -> {
                                                YouTubeSongMenu(
                                                    song = item,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }

                                            is AlbumItem -> {
                                                YouTubeAlbumMenu(
                                                    albumItem = item,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }

                                            is ArtistItem -> {
                                                YouTubeArtistMenu(
                                                    artist = item,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }

                                            is PlaylistItem -> {
                                                YouTubePlaylistMenu(
                                                    playlist = item,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }

                                            is PodcastItem -> {
                                                YouTubePlaylistMenu(
                                                    playlist = item.asPlaylistItem(),
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }

                                            is EpisodeItem -> {
                                                YouTubeSongMenu(
                                                    song = item.asSongItem(),
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }
                                        }
                                    }
                                },
                            ).animateItem(),
                )
            }

            // The opened album gets its own full-width line right under the row it's in.
            val peeked = peekedAlbum
            val rowSize = lazyGridState.layoutInfo.maxSpan.coerceAtLeast(1)
            val peekIndex = gridItems.indexOfFirst { it.id == peeked?.id }
            val peekAfter = if (peekIndex < 0) gridItems.size else ((peekIndex / rowSize + 1) * rowSize).coerceAtMost(gridItems.size)
            items(gridItems.take(peekAfter), key = { "artist_items_grid_${it.id}" }) { gridContent(it) }
            if (peeked != null && peekIndex >= 0) {
                item(key = "album_peek_${peeked.id}", span = { GridItemSpan(maxLineSpan) }) {
                    AlbumPeek(
                        album = peeked,
                        currentSongId = mediaMetadata?.id,
                        onPlay = { songs, index ->
                            playerConnection.playQueue(
                                ListQueue(title = peeked.title, items = songs.map { it.toMediaItem() }, startIndex = index),
                            )
                        },
                        onOpenAlbum = { navController.navigate("album/${peeked.id}") },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            items(gridItems.drop(peekAfter), key = { "artist_items_grid_${it.id}" }) { gridContent(it) }

            if (itemsPage?.continuation != null) {
                item(key = "loading") {
                    ShimmerHost(Modifier.animateItem()) {
                        GridItemPlaceHolder(fillMaxWidth = true)
                    }
                }
            }
        }
    }

    TopAppBar(
        title = { Text(title) },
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

    Box(Modifier.fillMaxSize()) {
        val songItems = sortedItems.filterIsInstance<SongItem>().distinctBy { it.id }
        SongSelectionBar(
            selection = selection,
            all = { songItems.map { it.id } },
            picked = { songItems.filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
            onMore = {
                menuState.show {
                    YouTubeSelectionSongMenu(
                        songSelection = songItems.filter { it.id in selection.ids },
                        onDismiss = menuState::dismiss,
                        clearAction = selection::clear,
                        compact = true,
                    )
                }
            },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)),
        )
    }
}
