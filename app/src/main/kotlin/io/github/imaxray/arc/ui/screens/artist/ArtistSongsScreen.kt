/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.artist

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnRows
import androidx.compose.foundation.lazy.items
import io.github.imaxray.arc.arc.ListSectionHeader
import io.github.imaxray.arc.arc.listRail
import io.github.imaxray.arc.arc.railClearance
import io.github.imaxray.arc.arc.rememberSongSections
import io.github.imaxray.arc.library.ListRow
import io.github.imaxray.arc.ui.component.ScrollToTopButton
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.Color
import io.github.imaxray.arc.arc.SongSelectionBar
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.selectableSong
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.ui.menu.SelectionSongMenu
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.ArtistSongSortDescendingKey
import io.github.imaxray.arc.constants.ArtistSongSortType
import io.github.imaxray.arc.constants.ArtistSongSortTypeKey
import io.github.imaxray.arc.constants.CONTENT_TYPE_HEADER
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.SongListItem
import io.github.imaxray.arc.ui.component.SortHeader
import io.github.imaxray.arc.ui.menu.SongMenu
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.ArtistSongsViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArtistSongsScreen(
    navController: NavController,
    viewModel: ArtistSongsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val queueAllSongsStr = stringResource(R.string.queue_all_songs)
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            ArtistSongSortTypeKey,
            ArtistSongSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) =
        rememberPreference(
            ArtistSongSortDescendingKey,
            true,
        )
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    val artist by viewModel.artist.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val lazyListState = rememberLazyListState()
    val selection = rememberSongSelection()
    val pageColumns = LocalPageColumns.current
    val sectioned = rememberSongSections(songs, sortType, sortDescending, date = { it.song.inLibrary }, song = { it })

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        val artistSongIds = androidx.compose.runtime.remember(songs) { songs.map { it.id } }
        io.github.imaxray.arc.arc.WarmVisibleSongs(lazyListState, byKey = true, all = artistSongIds) { key -> key.toString().substringBeforeLast('_').takeIf { it in artistSongIds } }
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.listRail(lazyListState, LocalPlayerAwareWindowInsets.current.asPaddingValues(), sectioned),
        ) {
            item(
                key = "header",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SortHeader(
                        sortType = sortType,
                        sortDescending = sortDescending,
                        onSortTypeChange = onSortTypeChange,
                        onSortDescendingChange = onSortDescendingChange,
                        sortTypeText = { sortType ->
                            when (sortType) {
                                ArtistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
                                ArtistSongSortType.NAME -> R.string.sort_by_name
                                ArtistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
                            }
                        },
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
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
                    showInLibraryIcon = true,
                    isActive = song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    trailingContent = {
                        IconButton(
                            onClick = {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .railClearance(sectioned)
                            .fillMaxWidth()
                            .background(if (song.id in selection.ids) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                            .selectableSong(song.id, selection) {
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = queueAllSongsStr,
                                            items = sectioned.items.map { it.toMediaItem() },
                                            startIndex = row.index,
                                        ),
                                    )
                                }
                            }.animateItem(),
                )
            }
        }

        ScrollToTopButton(lazyListState, visible = !selection.active)

        TopAppBar(
            title = { Text(artist?.artist?.name.orEmpty()) },
            actions = {
                if (!selection.active && songs.isNotEmpty()) {
                    androidx.compose.material3.IconButton(
                        onClick = {
                            playerConnection.playQueue(
                                ListQueue(
                                    title = artist?.artist?.name,
                                    items = songs.shuffled().map { it.toMediaItem() },
                                ),
                            )
                        },
                    ) {
                        Icon(painterResource(R.drawable.shuffle), contentDescription = stringResource(R.string.shuffle))
                    }
                }
            },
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


        SongSelectionBar(
            selection = selection,
            all = { songs.map { it.id } },
            picked = { songs.filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
            onMore = {
                menuState.show {
                    SelectionSongMenu(
                        songSelection = songs.filter { it.id in selection.ids },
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
