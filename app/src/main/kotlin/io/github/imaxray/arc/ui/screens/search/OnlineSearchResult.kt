/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.search

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnItems
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import io.github.imaxray.arc.arc.arriveWhen
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.arc.ArcHints
import io.github.imaxray.arc.arc.SearchMicKey
import io.github.imaxray.arc.arc.SongSelectionBar
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.selectableSong
import io.github.imaxray.arc.ui.menu.YouTubeSelectionSongMenu
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import io.github.imaxray.arc.LocalNavController
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_EPISODE
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_PODCAST
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_PROFILE
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import io.github.imaxray.arc.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import io.github.imaxray.arc.innertube.YouTubeConstants
import io.github.imaxray.arc.innertube.models.AlbumItem
import io.github.imaxray.arc.innertube.models.ArtistItem
import io.github.imaxray.arc.innertube.models.EpisodeItem
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.innertube.models.PodcastItem
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AutoRadioQueueKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.MiniPlayerBottomSpacing
import io.github.imaxray.arc.constants.MiniPlayerHeight
import io.github.imaxray.arc.constants.NavigationBarHeight
import io.github.imaxray.arc.constants.PauseSearchHistoryKey
import io.github.imaxray.arc.db.entities.SearchHistory
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import io.github.imaxray.arc.ui.component.ChipsRow
import io.github.imaxray.arc.ui.component.EmptyPlaceholder
import io.github.imaxray.arc.ui.component.LoadErrorCard
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.NavigationTitle
import io.github.imaxray.arc.ui.component.YouTubeListItem
import io.github.imaxray.arc.ui.component.shimmer.ListItemPlaceHolder
import io.github.imaxray.arc.ui.component.shimmer.ShimmerHost
import io.github.imaxray.arc.ui.menu.YouTubeAlbumMenu
import io.github.imaxray.arc.ui.menu.YouTubeArtistMenu
import io.github.imaxray.arc.ui.menu.YouTubePlaylistMenu
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.utils.SearchRoutes
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.OnlineSearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchResult(
    viewModel: OnlineSearchViewModel = hiltViewModel(),
    pureBlack: Boolean = false,
    savedStateHandle: SavedStateHandle? = null
) {
    val navController = LocalNavController.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scrollToTopCount by savedStateHandle
        ?.getStateFlow("scrollToTopCount", 0)
        ?.collectAsStateWithLifecycle(initialValue = 0) ?: remember { mutableIntStateOf(0) }

    var lastHandledCount by rememberSaveable { mutableIntStateOf(0) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(scrollToTopCount) {
        if (scrollToTopCount > lastHandledCount) {
            lastHandledCount = scrollToTopCount
            kotlinx.coroutines.delay(100)
            try {
                focusRequester.requestFocus()
                keyboardController?.show()
            } catch (e: Exception) {
            }
            // Set focused AFTER requesting focus, not before

            isSearchFocused = true
        }
    }

    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    val hideVideoSongs by rememberPreference(HideVideoSongsKey, defaultValue = false)
    val searchMic by rememberPreference(SearchMicKey, defaultValue = true)
    val autoRadioQueue by rememberPreference(AutoRadioQueueKey, defaultValue = true)

    BackHandler(enabled = isSearchFocused) {
        isSearchFocused = false
        focusManager.clearFocus()
    }

    // Extract query from navigation arguments
    val encodedQuery = navController.currentBackStackEntry?.arguments?.getString("query") ?: ""
    val decodedQuery = remember(encodedQuery) { SearchRoutes.decodeQuery(encodedQuery) }

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(decodedQuery, TextRange(decodedQuery.length)))
    }

    val onSearch: (String) -> Unit =
        remember {
            { searchQuery ->
                if (searchQuery.isNotEmpty()) {
                    isSearchFocused = false
                    focusManager.clearFocus()

                    navController.navigate(SearchRoutes.resultRoute(searchQuery)) {
                        popUpTo(SearchRoutes.ROUTE) {
                            inclusive = true
                        }

                        if (!pauseSearchHistory) {
                            coroutineScope.launch(Dispatchers.IO) {
                                database.query {
                                    insert(SearchHistory(query = searchQuery))
                                }
                            }
                        }
                    }
                }
            }
        }

    // Update query when decodedQuery changes
    LaunchedEffect(decodedQuery) {
        query = TextFieldValue(decodedQuery, TextRange(decodedQuery.length))
    }

    // Clear video filter if hideVideoSongs setting is enabled and filter is set to FILTER_VIDEO
    LaunchedEffect(hideVideoSongs) {
        if (hideVideoSongs && viewModel.filter.value == FILTER_VIDEO) {
            viewModel.filter.value = FILTER_SONG
        }
    }

    val searchFilter by viewModel.filter.collectAsStateWithLifecycle()
    val searchSummary = viewModel.summaryPage
    val itemsPage by remember(searchFilter) {
        derivedStateOf {
            searchFilter?.value?.let {
                viewModel.viewStateMap[it]
            }
        }
    }

    val topSongs = (if (searchFilter == null) searchSummary?.summaries.orEmpty().flatMap { it.items } else itemsPage?.items.orEmpty())
        .filterIsInstance<SongItem>().take(3).map { it.id }
    LaunchedEffect(topSongs) {
        if (topSongs.isNotEmpty()) playerConnection.service.warmStreams(topSongs, "search")
    }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    val selection = rememberSongSelection()
    val shownSongs = {
        if (searchFilter == null) {
            searchSummary?.summaries.orEmpty().flatMap { it.items }
        } else {
            itemsPage?.items.orEmpty()
        }.filterIsInstance<SongItem>().distinctBy { it.id }
    }
    val playSong = { item: SongItem ->
        if (item.id == mediaMetadata?.id) {
            playerConnection.togglePlayPause()
        } else {
            playerConnection.playQueue(
                if (autoRadioQueue) {
                    YouTubeQueue(WatchEndpoint(videoId = item.id), item.toMediaMetadata())
                } else {
                    ListQueue(title = item.title, items = listOf(item.toMediaItem()))
                },
            )
        }
    }
    LaunchedEffect(selection.active) { if (selection.active) focusManager.clearFocus() }

    val ytItemContent: @Composable LazyItemScope.(YTItem) -> Unit = { item: YTItem ->
        val longClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
        }
        YouTubeListItem(
            item = item,
            isActive =
                when (item) {
                    is SongItem -> mediaMetadata?.id == item.id
                    is AlbumItem -> mediaMetadata?.album?.id == item.id
                    is EpisodeItem -> mediaMetadata?.id == item.id
                    else -> false
                },
            isPlaying = isPlaying,
            trailingContent = {
                IconButton(
                    onClick = longClick,
                ) {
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
                        .selectableSong(item.id, selection) { playSong(item) }
                        .animateItem()
                } else {
                Modifier
                    .alpha(if (selection.active) 0.4f else 1f)
                    .combinedClickable(
                        enabled = !selection.active,
                        onClick = {
                            when (item) {
                                is SongItem -> playSong(item)

                                is AlbumItem -> {
                                    navController.navigate("album/${item.id}")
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
                                    if (item.id == mediaMetadata?.id) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        playerConnection.playQueue(
                                            YouTubeQueue(
                                                WatchEndpoint(videoId = item.id),
                                                item.toMediaMetadata(),
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                        onLongClick = longClick,
                    ).animateItem()
                },
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
    ) {
        // Google-style SearchBar with Material 3 design
        OutlinedTextField(
            value = query,
            onValueChange = { newQuery ->
                query = newQuery
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.search_yt_music),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingIcon = {
                IconButton(
                    onClick = { navController.navigateUp() },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.dismiss),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            trailingIcon = {
                if (query.text.isEmpty() && searchMic) {
                    IconButton(
                        onClick = {
                            ArcHints.recognitionFromMic = true
                            navController.navigate("recognition")
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arc_recognize),
                            contentDescription = stringResource(R.string.arc_search_mic),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (query.text.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            query = TextFieldValue("")
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            keyboardOptions =
                KeyboardOptions(
                    imeAction = ImeAction.Search,
                ),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        onSearch(query.text)
                    },
                ),
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor =
                        if (pureBlack) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    unfocusedContainerColor =
                        if (pureBlack) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            isSearchFocused = true
                        }
                    },
        )

        // Main content area below search bar
        Box(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
            ) {
                val visibleChips =
                    listOfNotNull(
                        FILTER_SONG to stringResource(R.string.filter_songs),
                        null to stringResource(R.string.filter_all),
                        FILTER_ALBUM to stringResource(R.string.filter_albums),
                        FILTER_ARTIST to stringResource(R.string.filter_artists),
                        // YouTube's own playlists lead this one, see the view model
                        FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_playlists),
                        if (hideVideoSongs) null else FILTER_VIDEO to stringResource(R.string.filter_videos),
                        FILTER_PODCAST to stringResource(R.string.filter_podcasts),
                        FILTER_EPISODE to stringResource(R.string.filter_episodes),
                        FILTER_PROFILE to stringResource(R.string.filter_profiles),
                    )

                ChipsRow(
                    chips = visibleChips,
                    currentValue = searchFilter,
                    onValueUpdate = {
                        if (viewModel.filter.value != it) {
                            viewModel.filter.value = it
                        }
                        coroutineScope.launch {
                            lazyListState.animateScrollToItem(0)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                val pageColumns = LocalPageColumns.current
                LazyColumn(
                    state = lazyListState,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .arriveWhen(viewModel.loadFailed || if (searchFilter == null) searchSummary != null else itemsPage != null),
                ) {
                    if (searchFilter == null) {
                        searchSummary?.summaries?.forEach { summary ->
                            item {
                                NavigationTitle(summary.title.toLocalizedSearchSection())
                            }

                            columnItems(summary.items, pageColumns, key = { index, item -> "${summary.title}/${item.id}/$index" }) { _, item -> ytItemContent(item) }
                        }

                        if (searchSummary?.summaries?.isEmpty() == true) {
                            item {
                                EmptyPlaceholder(
                                    icon = R.drawable.search,
                                    text = stringResource(R.string.no_results_found),
                                )
                            }
                        }
                    } else {
                        columnItems(itemsPage?.items.orEmpty().distinctBy { it.id }, pageColumns, key = { _, item -> "filtered_${item.id}" }) { _, item -> ytItemContent(item) }

                        if (itemsPage?.continuation != null) {
                            if (viewModel.loadMoreFailed) {
                                item(key = "load_more_error") {
                                    LoadErrorCard(onRetry = viewModel::loadMore)
                                }
                            } else {
                                item(key = "loading") {
                                    ShimmerHost {
                                        repeat(3) {
                                            ListItemPlaceHolder()
                                        }
                                    }
                                }
                            }
                        }

                        if (itemsPage?.items?.isEmpty() == true) {
                            item {
                                EmptyPlaceholder(
                                    icon = R.drawable.search,
                                    text = stringResource(R.string.no_results_found),
                                )
                            }
                        }
                    }

                    if (searchFilter == null && searchSummary == null || searchFilter != null && itemsPage == null) {
                        item {
                            if (viewModel.loadFailed) {
                                LoadErrorCard(onRetry = viewModel::retry)
                            } else {
                                ShimmerHost {
                                    repeat(8) {
                                        ListItemPlaceHolder()
                                    }
                                }
                            }
                        }
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(MiniPlayerHeight + MiniPlayerBottomSpacing + NavigationBarHeight))
                    }
                }
            }
            if (isSearchFocused) {
                OnlineSearchScreen(
                    query = query.text,
                    onQueryChange = { query = it },
                    onSearch = onSearch,
                    onDismiss = {
                        isSearchFocused = false
                        focusManager.clearFocus()
                    },
                    pureBlack = pureBlack,
                )
            }
            SongSelectionBar(
                selection = selection,
                all = { shownSongs().map { it.id } },
                picked = { shownSongs().filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
                onMore = {
                    menuState.show {
                        YouTubeSelectionSongMenu(
                            songSelection = shownSongs().filter { it.id in selection.ids },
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
}

@Composable
private fun String.toLocalizedSearchSection(): String =
    when (this) {
        YouTubeConstants.DEFAULT_TOP_RESULT -> stringResource(R.string.top_result)
        YouTubeConstants.DEFAULT_OTHER_RESULTS -> stringResource(R.string.other)
        "Songs" -> stringResource(R.string.songs)
        "Videos" -> stringResource(R.string.filter_videos)
        "Albums" -> stringResource(R.string.albums)
        "Artists" -> stringResource(R.string.artists)
        "Playlists" -> stringResource(R.string.playlists)
        "Podcasts" -> stringResource(R.string.filter_podcasts)
        "Episodes" -> stringResource(R.string.filter_episodes)
        "Profiles" -> stringResource(R.string.filter_profiles)
        else -> this
    }