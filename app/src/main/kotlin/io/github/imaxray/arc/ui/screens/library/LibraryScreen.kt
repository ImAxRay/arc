/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.edit
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.imaxray.arc.LocalNavController
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AlbumFilter
import io.github.imaxray.arc.constants.AlbumFilterKey
import io.github.imaxray.arc.constants.AlbumViewTypeKey
import io.github.imaxray.arc.constants.ArtistFilter
import io.github.imaxray.arc.constants.ArtistFilterKey
import io.github.imaxray.arc.constants.ChipSortTypeKey
import io.github.imaxray.arc.constants.LibraryFilter
import io.github.imaxray.arc.constants.LibraryViewType
import io.github.imaxray.arc.constants.PlaylistViewTypeKey
import io.github.imaxray.arc.constants.PodcastFilter
import io.github.imaxray.arc.constants.PodcastFilterKey
import io.github.imaxray.arc.constants.SongFilter
import io.github.imaxray.arc.constants.SongFilterKey
import io.github.imaxray.arc.ui.component.ChipsRow
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.rememberEnumPreference
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current
    var filterType by rememberEnumPreference(ChipSortTypeKey, LibraryFilter.LIBRARY)
    var libraryViewType by rememberEnumPreference(AlbumViewTypeKey, LibraryViewType.GRID)
    var playlistViewType by rememberEnumPreference(PlaylistViewTypeKey, LibraryViewType.GRID)
    val newSongs by io.github.imaxray.arc.arc.NewSongs.entries.collectAsStateWithLifecycle()
    val songsDot = remember(newSongs) { io.github.imaxray.arc.arc.NewSongs.dotted(newSongs) }

    fun resetAllFilters() {
        filterType = LibraryFilter.LIBRARY
        scope.launch {
            context.dataStore.edit { prefs ->
                prefs[SongFilterKey] = SongFilter.LIBRARY.name
                prefs[AlbumFilterKey] = AlbumFilter.LIKED.name
                prefs[ArtistFilterKey] = ArtistFilter.LIKED.name
                prefs[PodcastFilterKey] = PodcastFilter.EPISODES.name
            }
        }
    }

    // Re-tapping the Library tab while a filter (e.g. Songs) is open clears all filters back to the default state.
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop = backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsStateWithLifecycle()
    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true && filterType != LibraryFilter.LIBRARY) {
            resetAllFilters()
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    // composed before the pages, so an open search or selection still takes Back first
    BackHandler(enabled = filterType != LibraryFilter.LIBRARY) { resetAllFilters() }

    val filterContent = @Composable {
        Row {
            ChipsRow(
                chips = listOf(
                    LibraryFilter.PLAYLISTS to stringResource(R.string.filter_playlists),
                    LibraryFilter.SONGS to stringResource(R.string.filter_songs),
                    LibraryFilter.ALBUMS to stringResource(R.string.filter_albums),
                    LibraryFilter.ARTISTS to stringResource(R.string.filter_artists),
                    LibraryFilter.PODCASTS to stringResource(R.string.filter_podcasts),
                ),
                currentValue = filterType,
                onValueUpdate = {
                    if (filterType == it) resetAllFilters() else filterType = it
                },
                marked = if (songsDot) setOf(LibraryFilter.SONGS) else emptySet(),
                modifier = Modifier.weight(1f),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (filterType) {
            LibraryFilter.LIBRARY -> LibraryMixScreen(
                navController = navController,
                filterContent = filterContent,
                viewType = libraryViewType,
                onViewTypeChange = { libraryViewType = it },
            )
            LibraryFilter.PLAYLISTS -> LibraryPlaylistsScreen(
                navController = navController,
                filterContent = filterContent,
                viewType = playlistViewType,
                onViewTypeChange = { playlistViewType = it },
            )
            LibraryFilter.SONGS -> LibrarySongsScreen(
                navController,
                ::resetAllFilters,
            )
            LibraryFilter.ALBUMS -> LibraryAlbumsScreen(
                navController,
                ::resetAllFilters,
            )
            LibraryFilter.ARTISTS -> LibraryArtistsScreen(
                navController,
                ::resetAllFilters,
            )
            LibraryFilter.PODCASTS -> LibraryPodcastsScreen(
                navController,
                ::resetAllFilters,
            )
        }
    }
}
