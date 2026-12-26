/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.library

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnItems
import io.github.imaxray.arc.arc.listRail
import io.github.imaxray.arc.arc.LibraryGridGap
import io.github.imaxray.arc.arc.RailHeader
import io.github.imaxray.arc.arc.railClearance
import io.github.imaxray.arc.arc.rememberSectioned
import io.github.imaxray.arc.arc.withRail
import io.github.imaxray.arc.ui.component.ScrollToTopButton
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AlbumFilter
import io.github.imaxray.arc.constants.AlbumFilterKey
import io.github.imaxray.arc.constants.AlbumSortDescendingKey
import io.github.imaxray.arc.constants.AlbumSortType
import io.github.imaxray.arc.constants.AlbumSortTypeKey
import io.github.imaxray.arc.constants.AlbumViewTypeKey
import io.github.imaxray.arc.constants.CONTENT_TYPE_ALBUM
import io.github.imaxray.arc.constants.CONTENT_TYPE_HEADER
import io.github.imaxray.arc.constants.GridItemSize
import io.github.imaxray.arc.constants.GridItemsSizeKey
import io.github.imaxray.arc.constants.GridThumbnailHeight
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.LibraryViewType
import io.github.imaxray.arc.constants.YtmSyncKey
import io.github.imaxray.arc.extensions.matchesNormalizedQuery
import io.github.imaxray.arc.extensions.normalizeForSearch
import io.github.imaxray.arc.ui.component.ChipsRow
import io.github.imaxray.arc.ui.component.withoutEmpty
import io.github.imaxray.arc.ui.component.EmptyPlaceholder
import io.github.imaxray.arc.ui.component.LibrarySearchEmptyPlaceholder
import io.github.imaxray.arc.ui.component.CountSearchHeader
import io.github.imaxray.arc.ui.component.ViewTypeButton
import io.github.imaxray.arc.ui.component.rememberShownCount
import io.github.imaxray.arc.ui.component.LibraryAlbumGridItem
import io.github.imaxray.arc.ui.component.LibraryAlbumListItem
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.SortHeader
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.LibraryAlbumsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryAlbumsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibraryAlbumsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    var viewType by rememberEnumPreference(AlbumViewTypeKey, LibraryViewType.GRID)
    var filter by rememberEnumPreference(AlbumFilterKey, AlbumFilter.LIKED)
    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            AlbumSortTypeKey,
            AlbumSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(AlbumSortDescendingKey, true)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    val filled by viewModel.filledFilters.collectAsStateWithLifecycle()
    val filterContent = @Composable {
        Row {
            Spacer(Modifier.width(12.dp))
            FilterChip(
                label = { Text(stringResource(R.string.albums)) },
                selected = true,
                colors = io.github.imaxray.arc.ui.component.arcChipColors(),
                onClick = onDeselect,
                border = null,
                shape = androidx.compose.foundation.shape.CircleShape,
                leadingIcon = {
                    Icon(painter = painterResource(R.drawable.close), contentDescription = "")
                },
            )
            ChipsRow(
                chips =
                    listOf(
                        AlbumFilter.LIKED to stringResource(R.string.arc_saved),
                        AlbumFilter.LIBRARY to stringResource(R.string.filter_library),
                        AlbumFilter.UPLOADED to stringResource(R.string.filter_uploaded),
                    ).withoutEmpty(filled, filter),
                currentValue = filter,
                onValueUpdate = {
                    filter = it
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    LaunchedEffect(Unit) {
        if (ytmSync) {
            withContext(Dispatchers.IO) {
                viewModel.sync()
            }
        }
    }

    val albums by viewModel.allAlbums.collectAsStateWithLifecycle()
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val normalizedQuery = remember(searchQuery) { searchQuery.normalizeForSearch() }

    val filteredAlbums = remember(albums, hideExplicit, normalizedQuery) {
        val visibleAlbums = albums.orEmpty().let { list -> if (hideExplicit) list.filter { !it.album.explicit } else list }
        visibleAlbums.filter { album ->
            val artistNames = album.artists.map { it.name }.toTypedArray()
            matchesNormalizedQuery(normalizedQuery, album.album.title, *artistNames)
        }.distinctBy { it.id }
    }

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsStateWithLifecycle()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            when (viewType) {
                LibraryViewType.LIST -> lazyListState.animateScrollToItem(0)
                LibraryViewType.GRID -> lazyGridState.animateScrollToItem(0)
            }
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val loaded = albums != null
    val shownCount = rememberShownCount("arcAlbumCount_${filter.name}", if (loaded) filteredAlbums.size else null, searchQuery.isNotBlank())
    val countContent = @Composable {
        CountSearchHeader(
            count = shownCount,
            label = pluralStringResource(R.plurals.arc_album_word, shownCount),
            isSearchActive = isSearchActive,
            searchQuery = searchQuery,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onOpen = { isSearchActive = true },
            onBack = {
                isSearchActive = false
                viewModel.updateSearchQuery("")
            },
            keyboardController = keyboardController,
        ) {
            ViewTypeButton(viewType) { viewType = viewType.toggle() }
        }
    }

    val headerContent = @Composable {
        Row(Modifier.padding(start = 16.dp)) {
            SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                    when (sortType) {
                        AlbumSortType.CREATE_DATE -> R.string.sort_by_create_date
                        AlbumSortType.NAME -> R.string.sort_by_name
                        AlbumSortType.ARTIST -> R.string.sort_by_artist
                        AlbumSortType.YEAR -> R.string.sort_by_year
                        AlbumSortType.SONG_COUNT -> R.string.sort_by_song_count
                        AlbumSortType.LENGTH -> R.string.sort_by_length
                        AlbumSortType.PLAY_TIME -> R.string.sort_by_play_time
                    }
                },
            )
        }
    }

    val pageColumns = LocalPageColumns.current
    val sectioned = rememberSectioned(
        filteredAlbums,
        sortType,
        sortDescending,
        name = { it.album.title },
        artist = { it.artists.firstOrNull()?.name },
        date = { it.album.bookmarkedAt ?: it.album.inLibrary },
        count = { it.album.songCount },
        seconds = { it.album.duration },
        year = { it.album.year },
    )

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        when (viewType) {
            LibraryViewType.LIST -> {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                    modifier = Modifier.listRail(lazyListState, LocalPlayerAwareWindowInsets.current.asPaddingValues(), sectioned, headers = false),
                ) {
                    item(
                        key = "filter",
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        filterContent()
                    }

                    item(key = "count", contentType = CONTENT_TYPE_HEADER) {
                        countContent()
                    }

                    item(
                        key = "header",
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        headerContent()
                    }

                    sectioned.items.let { albums ->
                        if (albums.isEmpty() && loaded) {
                            item(key = "empty_placeholder") {
                                if (searchQuery.isNotBlank()) {
                                    LibrarySearchEmptyPlaceholder(modifier = Modifier.animateItem())
                                } else {
                                    EmptyPlaceholder(
                                        icon = R.drawable.album,
                                        text = stringResource(R.string.library_album_empty),
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }
                        columnItems(
                            items = albums,
                            columns = pageColumns,
                            rail = sectioned,
                            key = { _, album -> album.id },
                            contentType = { CONTENT_TYPE_ALBUM },
                        ) { _, album ->
                            LibraryAlbumListItem(
                                menuState = menuState,
                                album = album,
                                isActive = album.id == mediaMetadata?.album?.id,
                                isPlaying = isPlaying,
                                modifier =
                                    Modifier
                                        .railClearance(sectioned)
                                        .animateItem(),
                            )
                        }
                    }
                }
            }

            LibraryViewType.GRID -> {
                LazyVerticalGrid(
                    state = lazyGridState,
                    modifier = Modifier.listRail(lazyGridState, LocalPlayerAwareWindowInsets.current.asPaddingValues(), sectioned),
                    columns =
                        GridCells.Adaptive(
                            minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp,
                        ),
                    contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues().withRail(),
                    horizontalArrangement = LibraryGridGap,
                ) {
                    item(
                        key = "filter",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        RailHeader { filterContent() }
                    }

                    item(key = "count", span = { GridItemSpan(maxLineSpan) }, contentType = CONTENT_TYPE_HEADER) {
                        RailHeader { countContent() }
                    }

                    item(
                        key = "header",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        RailHeader { headerContent() }
                    }

                    sectioned.items.let { albums ->
                        if (albums.isEmpty() && loaded) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                if (searchQuery.isNotBlank()) {
                                    LibrarySearchEmptyPlaceholder(modifier = Modifier.animateItem())
                                } else {
                                    EmptyPlaceholder(
                                        icon = R.drawable.album,
                                        text = stringResource(R.string.library_album_empty),
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }
                        items(
                            items = albums,
                            key = { it.id },
                            contentType = { CONTENT_TYPE_ALBUM },
                        ) { album ->
                            LibraryAlbumGridItem(
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                                album = album,
                                isActive = album.id == mediaMetadata?.album?.id,
                                isPlaying = isPlaying,
                                modifier =
                                    Modifier
                                        .animateItem(),
                            )
                        }
                    }
                }
            }
        }
        if (viewType == LibraryViewType.LIST) ScrollToTopButton(lazyListState) else ScrollToTopButton(lazyGridState)
    }
}
