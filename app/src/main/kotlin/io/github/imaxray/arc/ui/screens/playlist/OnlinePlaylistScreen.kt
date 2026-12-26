/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.playlist

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnItems
import io.github.imaxray.arc.arc.arriveWhen
import io.github.imaxray.arc.arc.listRail
import io.github.imaxray.arc.arc.railClearance
import io.github.imaxray.arc.library.ListSections
import io.github.imaxray.arc.arc.SongSelectionBar
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.selectableSong
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEachReversed
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.LocalSyncUtils
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.PlaylistEntity
import io.github.imaxray.arc.db.entities.PlaylistSongMap
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.queues.YouTubePlaylistQueue
import io.github.imaxray.arc.ui.component.ExpandableText
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.YouTubeListItem
import io.github.imaxray.arc.ui.menu.YouTubePlaylistMenu
import io.github.imaxray.arc.ui.menu.YouTubeSelectionSongMenu
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.OnlinePlaylistViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnlinePlaylistScreen(
    navController: NavController,
    viewModel: OnlinePlaylistViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = LocalListenTogetherManager.current
    val isListenTogetherGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false
    val coroutineScope = rememberCoroutineScope()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.playlistSongs.collectAsStateWithLifecycle()
    val dbPlaylist by viewModel.dbPlaylist.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val isPodcastPlaylist = viewModel.isPodcastPlaylist

    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    val lazyListState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

    val filteredSongs =
        remember(songs, query) {
            if (query.text.isEmpty()) {
                songs.mapIndexed { i, s -> i to s }
            } else {
                songs.mapIndexed { i, s -> i to s }.filter {
                    it.second.title.contains(query.text, true) ||
                        it.second.artists.fastAny { a -> a.name.contains(query.text, true) }
                }
            }
        }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    }

    val selection = rememberSongSelection()

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) { if (isSearching) focusRequester.requestFocus() }

    LaunchedEffect(filteredSongs) {
        selection.ids.fastForEachReversed { songId ->
            if (filteredSongs.find { it.second.id == songId } == null) {
                selection.ids.remove(songId)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val pageColumns = LocalPageColumns.current
        val insets = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
        val numbered = remember(filteredSongs) { ListSections.byPosition(filteredSongs) }
        val onlineSongIds = remember(filteredSongs) { filteredSongs.map { it.second.id } }
        io.github.imaxray.arc.arc.WarmVisibleSongs(lazyListState, byKey = true, all = onlineSongIds) { key -> key.toString().substringBeforeLast('_').takeIf { it in onlineSongIds } }
        LazyColumn(
            state = lazyListState,
            contentPadding = insets,
            modifier =
                Modifier
                    .arriveWhen(!isLoading || (playlist != null && songs.isNotEmpty()))
                    .listRail(lazyListState, insets, numbered, columns = pageColumns, after = if (isLoadingMore) 1 else 0),
        ) {
            if (playlist == null || songs.isEmpty()) {
                if (isLoading) {
                    item(key = "loading_placeholder") {
                        Box(
                            modifier =
                                Modifier
                                    .fillParentMaxSize()
                                    .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ContainedLoadingIndicator()
                        }
                    }
                } else if (error != null) {
                    item(key = "error_placeholder") {
                        Column(
                            modifier =
                                Modifier
                                    .fillParentMaxSize()
                                    .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = error ?: stringResource(R.string.error_unknown),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            androidx.compose.material3.TextButton(onClick = { viewModel.retry() }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                } else if (!isLoading && songs.isEmpty()) {
                    item(key = "empty_placeholder") {
                        Box(
                            modifier =
                                Modifier
                                    .fillParentMaxSize()
                                    .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.playlist_is_empty),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            } else {
                playlist?.let { playlist ->
                    if (!isSearching) {
                        item(key = "playlist_header") {
                            OnlinePlaylistHeader(
                                playlist = playlist,
                                songs = songs,
                                dbPlaylist = dbPlaylist,
                                coroutineScope = coroutineScope,
                                continuation = viewModel.continuation,
                                isPodcastPlaylist = isPodcastPlaylist,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    columnItems(filteredSongs, pageColumns, key = { index, (_, songItem) -> "${songItem.id}_$index" }, rail = numbered) { index, (_, songItem) ->
                        val songEnabled = !hideExplicit || !songItem.explicit
                        YouTubeListItem(
                            item = songItem,
                            isActive = mediaMetadata?.id == songItem.id,
                            isPlaying = isPlaying,
                            modifier =
                                Modifier
                                    .railClearance(numbered)
                                    .background(if (songItem.id in selection.ids) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                                    .then(
                                        if (songEnabled) {
                                            Modifier.selectableSong(songItem.id, selection) {
                                                if (songItem.id == mediaMetadata?.id) {
                                                    playerConnection.togglePlayPause()
                                                } else {
                                                    playerConnection.playQueue(
                                                        YouTubePlaylistQueue(
                                                            playlistId = playlist.id,
                                                            playlistTitle = playlist.title,
                                                            initialSongs = filteredSongs.map { it.second },
                                                            initialContinuation = viewModel.continuation,
                                                            startIndex = index,
                                                        ),
                                                    )
                                                }
                                            }
                                        } else {
                                            Modifier
                                        },
                                    ).animateItem(),
                            trailingContent = {
                                IconButton(onClick = {
                                    menuState.show {
                                        YouTubeSongMenu(songItem, menuState::dismiss)
                                    }
                                }) {
                                    Icon(painterResource(R.drawable.more_vert), null)
                                }
                            },
                        )
                    }

                    if (isLoadingMore) {
                        item(key = "loading_more") {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ContainedLoadingIndicator()
                            }
                        }
                    }
                }
            }
        }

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
                                style = MaterialTheme.typography.titleLarge,
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                    )
                } else {
                    Text(playlist?.title ?: "", modifier = Modifier.graphicsLayer { alpha = barTitleAlpha })
                }
            },
            navigationIcon = {
                IconButton(
                    onClick = {
                        if (isSearching) {
                            isSearching = false
                            query = TextFieldValue()
                        } else {
                            navController.navigateUp()
                        }
                    },
                    onLongClick = {
                        if (!isSearching) {
                            navController.backToMain()
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null,
                    )
                }
            },
            actions = {
                if (!isSearching) {
                    IconButton(
                        onClick = { isSearching = true },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = null,
                        )
                    }
                }
            },
        )

        SongSelectionBar(
            selection = selection,
            all = { filteredSongs.map { it.second.id }.distinct() },
            picked = { filteredSongs.map { it.second }.distinctBy { it.id }.filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
            onMore = {
                menuState.show {
                    YouTubeSelectionSongMenu(
                        songSelection = filteredSongs.map { it.second }.distinctBy { it.id }.filter { it.id in selection.ids },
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun OnlinePlaylistHeader(
    playlist: PlaylistItem,
    songs: List<SongItem>,
    dbPlaylist: Playlist?,
    coroutineScope: CoroutineScope,
    continuation: String?,
    isPodcastPlaylist: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = LocalListenTogetherManager.current
    val isListenTogetherGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val syncUtils = LocalSyncUtils.current

    val artists = remember(songs) { songs.flatMap { song -> song.artists.map { it.name } } }
    io.github.imaxray.arc.arc.ArcListHeader(
        title = playlist.title,
        covers = remember(playlist.thumbnail, songs) { io.github.imaxray.arc.arc.listCovers(playlist.thumbnail, songs.map { it.thumbnail }) },
        count = songs.size,
        countLabel = pluralStringResource(if (isPodcastPlaylist) R.plurals.arc_episode_word else R.plurals.arc_song_word, songs.size),
        line = io.github.imaxray.arc.arc.listLine(songs.sumOf { it.duration ?: 0 }, artists),
        onPlay = {
            if (!isListenTogetherGuest && songs.isNotEmpty()) {
                playerConnection.playQueue(
                    YouTubePlaylistQueue(
                        playlistId = playlist.id,
                        playlistTitle = playlist.title,
                        initialSongs = songs,
                        initialContinuation = continuation,
                    ),
                )
            }
        },
        saved = dbPlaylist?.playlist?.bookmarkedAt != null,
        onSave = {
            if (dbPlaylist != null) {
                database.transaction {
                    val currentPlaylist = dbPlaylist.playlist
                    update(currentPlaylist, playlist)
                    update(currentPlaylist.toggleLike())
                }
            } else {
                coroutineScope.launch(Dispatchers.IO) {
                    val playlistEntity =
                        PlaylistEntity(
                            name = playlist.title,
                            browseId = playlist.id,
                            thumbnailUrl = playlist.thumbnail,
                            isEditable = playlist.isEditable,
                            remoteSongCount =
                                playlist.songCountText?.let {
                                    Regex("""\d+""").find(it)?.value?.toIntOrNull()
                                },
                            playEndpointParams = playlist.playEndpoint?.params,
                            shuffleEndpointParams = playlist.shuffleEndpoint?.params,
                            radioEndpointParams = playlist.radioEndpoint?.params,
                        ).toggleLike()
                    val songMetadata = songs.map { it.toMediaMetadata() }
                    database.withTransaction {
                        insert(playlistEntity)
                        songMetadata.onEach { insert(it) }
                        val songIds = songMetadata.map { it.id to it.setVideoId }
                        val createdPlaylist =
                            database.playlistBlocking(playlistEntity.id)
                                ?: throw IllegalStateException("Failed to create playlist")
                        database.addSongsToPlaylist(createdPlaylist, songIds)
                    }
                }
            }
        },
        onMore = {
            menuState.show {
                YouTubePlaylistMenu(
                    playlist = playlist,
                    songs = songs,
                    coroutineScope = coroutineScope,
                    onDismiss = menuState::dismiss,
                    fromHeader = true,
                )
            }
        },
        byline = playlist.author?.let { { io.github.imaxray.arc.arc.PlaylistByline(playlist) } },
        description = playlist.description?.takeIf { it.isNotBlank() }?.let { text -> { ExpandableText(text = text, collapsedMaxLines = 3) } },
        modifier = modifier,
    )
}
