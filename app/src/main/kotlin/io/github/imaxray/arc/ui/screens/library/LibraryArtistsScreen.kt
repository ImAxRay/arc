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
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.ArtistFilter
import io.github.imaxray.arc.constants.ArtistFilterKey
import io.github.imaxray.arc.constants.ArtistSortDescendingKey
import io.github.imaxray.arc.constants.ArtistSortType
import io.github.imaxray.arc.constants.ArtistSortTypeKey
import io.github.imaxray.arc.constants.ArtistViewTypeKey
import io.github.imaxray.arc.constants.CONTENT_TYPE_ARTIST
import io.github.imaxray.arc.constants.CONTENT_TYPE_HEADER
import io.github.imaxray.arc.constants.GridItemSize
import io.github.imaxray.arc.constants.GridItemsSizeKey
import io.github.imaxray.arc.constants.GridThumbnailHeight
import io.github.imaxray.arc.constants.LibraryViewType
import io.github.imaxray.arc.constants.YtmSyncKey
import io.github.imaxray.arc.ui.component.ChipsRow
import io.github.imaxray.arc.ui.component.withoutEmpty
import io.github.imaxray.arc.ui.component.LibraryArtistGridItem
import io.github.imaxray.arc.ui.component.LibraryArtistListItem
import io.github.imaxray.arc.ui.component.LibrarySearchEmptyPlaceholder
import io.github.imaxray.arc.ui.component.CountSearchHeader
import io.github.imaxray.arc.ui.component.ViewTypeButton
import io.github.imaxray.arc.ui.component.rememberShownCount
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.SortHeader
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.LibraryArtistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryArtistsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibraryArtistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    var viewType by rememberEnumPreference(ArtistViewTypeKey, LibraryViewType.GRID)

    var filter by rememberEnumPreference(ArtistFilterKey, ArtistFilter.LIKED)
    val (sortType, onSortTypeChange) = rememberEnumPreference(
        ArtistSortTypeKey,
        ArtistSortType.CREATE_DATE
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(ArtistSortDescendingKey, true)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)

    val filled by viewModel.filledFilters.collectAsStateWithLifecycle()
    val filterContent = @Composable {
        Row {
            Spacer(Modifier.width(12.dp))
            FilterChip(
                label = { Text(stringResource(R.string.artists)) },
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
                    ArtistFilter.LIKED to stringResource(R.string.filter_liked),
                    ArtistFilter.LIBRARY to stringResource(R.string.filter_library)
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

    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val artistsOrNull by viewModel.filteredArtists.collectAsStateWithLifecycle()
    val filteredArtists = artistsOrNull.orEmpty()
    val loaded = artistsOrNull != null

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

    val shownCount = rememberShownCount("arcArtistCount_${filter.name}", if (loaded) filteredArtists.size else null, searchQuery.isNotBlank())
    val countContent = @Composable {
        CountSearchHeader(
            count = shownCount,
            label = pluralStringResource(R.plurals.arc_artist_word, shownCount),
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
                        ArtistSortType.CREATE_DATE -> R.string.sort_by_create_date
                        ArtistSortType.NAME -> R.string.sort_by_name
                        ArtistSortType.SONG_COUNT -> R.string.sort_by_song_count
                        ArtistSortType.PLAY_TIME -> R.string.sort_by_play_time
                    }
                },
            )
        }
    }

    val pageColumns = LocalPageColumns.current
    val sectioned = rememberSectioned(
        filteredArtists,
        sortType,
        sortDescending,
        name = { it.artist.name },
        date = { it.artist.bookmarkedAt },
        count = { it.songCount },
    )

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        when (viewType) {
            LibraryViewType.LIST ->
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

                    item(key = "ignored", contentType = CONTENT_TYPE_HEADER) {
                        io.github.imaxray.arc.arc.IgnoredLink(navController)
                    }

                    sectioned.items.let { artists ->
                        if (artists.isEmpty() && loaded) {
                            item(key = "empty_placeholder") {
                                if (searchQuery.isNotBlank()) {
                                    LibrarySearchEmptyPlaceholder(
                                        icon = R.drawable.search,
                                        text = stringResource(R.string.no_results_found),
                                        modifier = Modifier.animateItem(),
                                    )
                                } else {
                                    LibrarySearchEmptyPlaceholder(
                                        icon = R.drawable.artist,
                                        text = stringResource(R.string.library_artist_empty),
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }

                        columnItems(
                            items = artists,
                            columns = pageColumns,
                            rail = sectioned,
                            key = { _, artist -> artist.id },
                            contentType = { CONTENT_TYPE_ARTIST },
                        ) { _, artist ->
                            LibraryArtistListItem(
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                                modifier = Modifier.railClearance(sectioned).animateItem(),
                                artist = artist
                            )
                        }
                    }
                }

            LibraryViewType.GRID ->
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

                    item(key = "ignored", span = { GridItemSpan(maxLineSpan) }, contentType = CONTENT_TYPE_HEADER) {
                        RailHeader { io.github.imaxray.arc.arc.IgnoredLink(navController) }
                    }

                    sectioned.items.let { artists ->
                        if (artists.isEmpty() && loaded) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                if (searchQuery.isNotBlank()) {
                                    LibrarySearchEmptyPlaceholder(
                                        icon = R.drawable.search,
                                        text = stringResource(R.string.no_results_found),
                                        modifier = Modifier.animateItem(),
                                    )
                                } else {
                                    LibrarySearchEmptyPlaceholder(
                                        icon = R.drawable.artist,
                                        text = stringResource(R.string.library_artist_empty),
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }

                        items(
                            items = artists,
                            key = { it.id },
                            contentType = { CONTENT_TYPE_ARTIST },
                        ) { artist ->
                            LibraryArtistGridItem(
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                                modifier = Modifier.animateItem(),
                                artist = artist
                            )
                        }
                    }
                }
        }
        if (viewType == LibraryViewType.LIST) ScrollToTopButton(lazyListState) else ScrollToTopButton(lazyGridState)
    }
}
