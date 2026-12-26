/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.playlist

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnRows
import io.github.imaxray.arc.extensions.sortedByArtist
import io.github.imaxray.arc.arc.ListSectionHeader
import io.github.imaxray.arc.arc.listRail
import io.github.imaxray.arc.arc.railClearance
import io.github.imaxray.arc.arc.rememberSongSections
import io.github.imaxray.arc.library.ListRow
import io.github.imaxray.arc.ui.component.ScrollToTopButton
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import io.github.imaxray.arc.arc.SongSelectionBar
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.selectableSong
import io.github.imaxray.arc.models.toMediaMetadata
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachReversed
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import io.github.imaxray.arc.LocalDownloadUtil
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.SongSortDescendingKey
import io.github.imaxray.arc.constants.SongSortType
import io.github.imaxray.arc.constants.SongSortTypeKey
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.ui.component.EmptyPlaceholder
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.SongListItem
import io.github.imaxray.arc.ui.component.SortHeader
import io.github.imaxray.arc.ui.menu.CachePlaylistMenu
import io.github.imaxray.arc.ui.menu.SelectionSongMenu
import io.github.imaxray.arc.ui.menu.SongMenu
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.CachePlaylistViewModel
import java.time.LocalDateTime

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CachePlaylistScreen(
    navController: NavController,
    viewModel: CachePlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val cachedSongs by viewModel.cachedSongs.collectAsStateWithLifecycle()

    val (sortType, onSortTypeChange) = rememberEnumPreference(
        SongSortTypeKey,
        SongSortType.CREATE_DATE
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    val sortedSongs = remember(cachedSongs, sortType, sortDescending) {
        val sorted = when (sortType) {
            SongSortType.CREATE_DATE -> cachedSongs.sortedBy { it.song.dateDownload ?: LocalDateTime.MIN }
            SongSortType.NAME -> cachedSongs.sortedBy { it.song.title }
            SongSortType.ARTIST -> cachedSongs.sortedByArtist { it }
            SongSortType.PLAY_TIME -> cachedSongs.sortedBy { it.song.totalPlayTime }
        }
        if (sortDescending) sorted.reversed() else sorted
    }

    var isSearching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(TextFieldValue()) }
    val focusRequester = remember { FocusRequester() }
    val lazyListState = rememberLazyListState()

    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    }

    val selection = rememberSongSelection()

    val filteredSongs = remember(sortedSongs, query) {
        if (query.text.isEmpty()) sortedSongs
        else sortedSongs.filter { song ->
            song.title.contains(query.text, true) ||
                song.artists.any { it.name.contains(query.text, true) }
        }
    }

    LaunchedEffect(filteredSongs) {
        selection.ids.fastForEachReversed { songId ->
            if (filteredSongs.find { it.id == songId } == null) {
                selection.ids.remove(songId)
            }
        }
    }

    val pageColumns = LocalPageColumns.current
    val sectioned = rememberSongSections(filteredSongs, sortType, sortDescending, date = { it.song.dateDownload }, song = { it })
    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.listRail(lazyListState, LocalPlayerAwareWindowInsets.current.asPaddingValues(), sectioned),
        ) {
            if (filteredSongs.isEmpty() && !isSearching) {
                item(key = "empty_placeholder") {
                    EmptyPlaceholder(
                        icon = R.drawable.music_note,
                        text = stringResource(R.string.playlist_is_empty),
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (filteredSongs.isEmpty() && isSearching) {
                item(key = "no_results") {
                    EmptyPlaceholder(
                        icon = R.drawable.search,
                        text = stringResource(R.string.no_results_found),
                        modifier = Modifier.animateItem()
                    )
                }
            } else {
                if (filteredSongs.isNotEmpty() && !isSearching) {
                    item(key = "playlist_header") {
                        CachePlaylistHeader(
                            songs = filteredSongs,
                            context = context,
                            menuState = menuState,
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                if (filteredSongs.isNotEmpty()) {
                    item(key = "sort_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(start = 16.dp)
                                .animateItem(),
                        ) {
                            SortHeader(
                                sortType = sortType,
                                sortDescending = sortDescending,
                                onSortTypeChange = onSortTypeChange,
                                onSortDescendingChange = onSortDescendingChange,
                                sortTypeText = { sortType ->
                                    when (sortType) {
                                        SongSortType.CREATE_DATE -> R.string.sort_by_create_date
                                        SongSortType.NAME -> R.string.sort_by_name
                                        SongSortType.ARTIST -> R.string.sort_by_artist
                                        SongSortType.PLAY_TIME -> R.string.sort_by_play_time
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                columnRows(
                    sectioned,
                    pageColumns,
                    key = { row -> when (row) { is ListRow.Header -> "section_${row.section.start}_${row.section.name}"; is ListRow.Item -> "${row.value.id}_${row.index}" } },
                ) { row ->
                    if (row is ListRow.Header) {
                        ListSectionHeader(row.section.name, Modifier.railClearance(sectioned).animateItem())
                        return@columnRows
                    }
                    val song = (row as ListRow.Item).value
                    SongListItem(
                        song = song,
                        isActive = song.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        showInLibraryIcon = true,
                        trailingContent = {
                            IconButton(onClick = {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        onDismiss = menuState::dismiss,
                                        isFromCache = true,
                                    )
                                }
                            }) {
                                Icon(
                                    painter = painterResource(R.drawable.more_vert),
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier
                            .railClearance(sectioned)
                            .fillMaxWidth()
                            .background(if (song.id in selection.ids) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                            .selectableSong(song.id, selection) {
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = "Cache Songs",
                                            items = cachedSongs.map { it.toMediaItem() },
                                            startIndex = cachedSongs.indexOfFirst { it.id == song.id }
                                        )
                                    )
                                }
                            }
                            .animateItem()
                    )
                }
            }
        }


        ScrollToTopButton(lazyListState, visible = !selection.active)

        val barTitleAlpha by io.github.imaxray.arc.arc.rememberBarTitleAlpha(lazyListState)
        TopAppBar(
            title = {
                if (isSearching) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search),
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                } else {
                    Text(
                        stringResource(R.string.cached_playlist),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.graphicsLayer { alpha = barTitleAlpha },
                    )
                }
            },
            navigationIcon = {
                IconButton(onClick = {
                    if (isSearching) {
                        isSearching = false
                        query = TextFieldValue()
                        focusManager.clearFocus()
                    } else {
                        navController.navigateUp()
                    }
                }, onLongClick = {
                    if (!isSearching) {
                        navController.backToMain()
                    }
                }) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null
                    )
                }
            },
            actions = {
                if (!isSearching) {
                    IconButton(onClick = { isSearching = true }) {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = null
                        )
                    }
                }
            }
        )

        SongSelectionBar(
            selection = selection,
            all = { filteredSongs.map { it.id } },
            picked = { filteredSongs.filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
            onMore = {
                val selectedSongs = filteredSongs.filter { it.id in selection.ids }
                menuState.show {
                    SelectionSongMenu(
                        songSelection = selectedSongs,
                        onDismiss = menuState::dismiss,
                        clearAction = selection::clear,
                        onRemoveFromCache = {
                            viewModel.removeSongsFromCache(selectedSongs.map { it.id })
                        },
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

@Composable
private fun CachePlaylistHeader(
    songs: List<Song>,
    context: android.content.Context,
    menuState: io.github.imaxray.arc.ui.component.MenuState,
    modifier: Modifier = Modifier
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val downloadUtil = LocalDownloadUtil.current

    val artists = remember(songs) { songs.flatMap { song -> song.artists.map { it.name } } }
    io.github.imaxray.arc.arc.ArcListHeader(
        title = stringResource(R.string.cached_playlist),
        covers = remember(songs) { io.github.imaxray.arc.arc.listCovers(null, songs.map { it.song.thumbnailUrl }) },
        count = songs.size,
        countLabel = pluralStringResource(R.plurals.arc_song_word, songs.size),
        line = io.github.imaxray.arc.arc.listLine(songs.sumOf { it.song.duration.coerceAtLeast(0) }, artists),
        onPlay = {
            playerConnection.playQueue(
                ListQueue(
                    title = "Cache Songs",
                    items = songs.map { it.toMediaItem() },
                )
            )
        },
        onShuffle = {
            playerConnection.playQueue(
                ListQueue(
                    title = "Cache Songs",
                    items = songs.shuffled().map { it.toMediaItem() },
                )
            )
        },
        onMore = {
            menuState.show {
                CachePlaylistMenu(
                    downloadState = Download.STATE_STOPPED,
                    onQueue = {
                        playerConnection.addToQueue(
                            songs.map { it.toMediaItem() }
                        )
                    },
                    onDownload = {
                        // Download all cached songs
                        songs.forEach { downloadUtil.download(it) }
                    },
                    onDismiss = { menuState.dismiss() }
                )
            }
        },
        modifier = modifier,
    )
}
