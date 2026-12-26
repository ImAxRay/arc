/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.YouTubeConstants
import io.github.imaxray.arc.innertube.models.AlbumItem
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.innertube.models.filterExplicit
import io.github.imaxray.arc.innertube.models.filterVideoSongs
import io.github.imaxray.arc.innertube.models.filterYoutubeShorts
import io.github.imaxray.arc.innertube.pages.SearchSummaryPage
import io.github.imaxray.arc.arc.parsePlayCount
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HideYoutubeShortsKey
import io.github.imaxray.arc.constants.PauseSearchHistoryKey
import io.github.imaxray.arc.match.SearchOrder
import io.github.imaxray.arc.models.ItemsPage
import io.github.imaxray.arc.utils.SearchRoutes
import io.github.imaxray.arc.extensions.normalizeForSearch
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val query = SearchRoutes.decodeQuery(savedStateHandle.get<String>("query").orEmpty())
    val filter = MutableStateFlow<YouTube.SearchFilter?>(SearchRoutes.decodeFilter(savedStateHandle.get<String>("filter")))
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
    var loadMoreFailed by mutableStateOf(false)
        private set
    private var loadingMore = false

    private suspend fun resolveSearchMetadata(items: List<YTItem>): List<YTItem> =
        coroutineScope {
            val knownDurations =
                items
                    .filterIsInstance<SongItem>()
                    .mapNotNull { song -> song.duration?.let { song.id to it } }
                    .toMap()
            val missingDurationIds =
                items
                    .filterIsInstance<SongItem>()
                    .filter { it.duration == null && it.id !in knownDurations }
                    .map { it.id }
                    .distinct()
            val resolvedArtists = async { YouTube.resolveArtistIds(items) }
            val fetchedDurations =
                async {
                    if (missingDurationIds.isEmpty()) {
                        emptyMap()
                    } else {
                        YouTube
                            .queue(videoIds = missingDurationIds)
                            .getOrDefault(emptyList())
                            .mapNotNull { song -> song.duration?.let { song.id to it } }
                            .toMap()
                    }
                }
            val durations = knownDurations + fetchedDurations.await()

            resolvedArtists.await().map { item ->
                // play counts only decide the order (see namedFirst), the rows don't show them
                if (item is SongItem) item.copy(duration = item.duration ?: durations[item.id], playsText = null) else item
            }
        }

    private suspend fun loadSummaryPage() = coroutineScope {
        if (summaryPage == null) {
            // The Songs tab's first song is the best match; YouTube's own top result is often a video (hidden here) or an album.
            val songs = async { loadFiltered(YouTube.SearchFilter.FILTER_SONG) }
            YouTube
                .searchSummary(query, recordSearchHistory = !(context.dataStore.data.first()[PauseSearchHistoryKey] ?: false))
                .onSuccess { page ->
                    val resolvedItems = resolveSearchMetadata(page.summaries.flatMap { it.items })
                    var offset = 0
                    val resolvedSummaries =
                        page.summaries.map { summary ->
                            val nextOffset = offset + summary.items.size
                            val resolvedSummary = summary.copy(items = resolvedItems.subList(offset, nextOffset))
                            offset = nextOffset
                            resolvedSummary
                        }
                    val resolvedPage = page.copy(summaries = resolvedSummaries)
                    val hideExplicit = context.dataStore.data.first()[HideExplicitKey] ?: false
                    val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
                    val hideYoutubeShorts = context.dataStore.data.first()[HideYoutubeShortsKey] ?: false
                    val filtered =
                        resolvedPage
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs || !(context.dataStore.data.first()[io.github.imaxray.arc.arc.ArcSearchVideosKey] ?: false))
                            .filterYoutubeShorts(hideYoutubeShorts)
                    // never holds All back for long: without the Songs answer it shows YouTube's order
                    kotlinx.coroutines.withTimeoutOrNull(1500) { songs.await() }
                    summaryPage = filtered.leadWith(viewStateMap[YouTube.SearchFilter.FILTER_SONG.value]?.items?.firstNotNullOfOrNull { it as? SongItem })
                }.onFailure {
                    reportException(it)
                }
        }
    }

    /** Puts [lead] at the top of the results (after an artist the search names), and nowhere else. A song YouTube put on top stays. */
    private fun SearchSummaryPage.leadWith(lead: SongItem?): SearchSummaryPage {
        if (lead == null) return this
        val top = summaries.firstOrNull()?.takeIf { it.title == YouTubeConstants.DEFAULT_TOP_RESULT }
        val first = top?.items?.firstOrNull()
        // The most played song of the searched name goes above everything. YouTube's own top song only gives way when it
        // has another name or is known to be played less.
        val byName = named(lead)
        val songs = viewStateMap[YouTube.SearchFilter.FILTER_SONG.value]?.items.orEmpty()
        if (first is SongItem && (!byName || (named(first) && songs.none { it.id == first.id }))) return this
        // "daft punk discovery" asks for the album, unless the song is named too
        if (first is AlbumItem && named(first.title) && !named(lead.title)) return this
        val rest = (if (top != null) summaries.drop(1) else summaries)
            .map { it.copy(items = it.items.filter { item -> item.id != lead.id }) }
            .filter { it.items.isNotEmpty() }
        val topItems = top?.items.orEmpty().filter { it.id != lead.id }
        val artist = (topItems.firstOrNull() as? io.github.imaxray.arc.innertube.models.ArtistItem)?.takeIf { !byName }
        val led = if (artist != null) listOf(artist, lead) + topItems.drop(1) else listOf(lead) + topItems
        return copy(summaries = listOf(io.github.imaxray.arc.innertube.pages.SearchSummary(YouTubeConstants.DEFAULT_TOP_RESULT, led)) + rest)
    }

    var loadFailed by mutableStateOf(false)

    private suspend fun load(filter: YouTube.SearchFilter?) {
        loadFailed = false
        if (filter == null) {
            loadSummaryPage()
        } else if (filter == YouTube.SearchFilter.FILTER_EPISODE) {
            // The FILTER_EPISODE API returns episodes in a format that differs from the
            // summary search: playlistItemData is absent and the subtitle structure is
            // different, making reliable isEpisode detection fail for many items.
            // Reuse the "Episodes" section from the summary page instead — it is already
            // parsed correctly by fromMusicResponsiveListItemRenderer and guaranteed to
            // show the same results as the episodes section in the "All" filter.
            if (viewStateMap[filter.value] == null) {
                loadSummaryPage()
                summaryPage?.let { page ->
                    val episodes = page.summaries
                        .firstOrNull { it.title == "Episodes" }
                        ?.items
                        .orEmpty()
                    viewStateMap[filter.value] = ItemsPage(episodes, null)
                }
            }
        } else {
            loadFiltered(filter)
        }
        loadFailed = if (filter == null) summaryPage == null else viewStateMap[filter.value] == null
        loadMoreFailed = false
    }

    private val spokenQuery = query.normalizeForSearch()

    /** Whether the search has this title in it, as whole words. */
    private fun named(title: String): Boolean = " ${title.normalizeForSearch()} " in " $spokenQuery "

    private fun named(song: SongItem): Boolean = SearchOrder.names(query, song.title, song.artists.map { it.name })

    /** YouTube's own playlists that have a word of the search in their name; the rest are filler. */
    private suspend fun ownPlaylists(): List<YTItem> {
        val words = spokenQuery.split(' ').filter { it.length > 2 }
        return YouTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST, recordSearchHistory = false)
            .getOrNull()?.items.orEmpty()
            .filter { item -> words.any { it in item.title.normalizeForSearch() } }
            .take(5)
    }

    private fun namedFirst(items: List<YTItem>): List<YTItem> =
        SearchOrder.namedFirst(query, items) { item ->
            val song = item as? SongItem
            SearchOrder.Facts(item.title, song?.artists.orEmpty().map { it.name }, parsePlayCount(song?.playsText))
        }

    private suspend fun loadFiltered(filter: YouTube.SearchFilter) {
        if (viewStateMap[filter.value] == null) {
            // What goes above the results: the artist, when the search is a name; YouTube's own playlists above people's.
            val first = when (filter) {
                YouTube.SearchFilter.FILTER_SONG -> viewModelScope.async {
                    YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST, recordSearchHistory = false)
                        .getOrNull()?.items.orEmpty().take(1).filter { it.title.normalizeForSearch() == spokenQuery }
                }
                YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST -> viewModelScope.async { ownPlaylists() }
                else -> null
            }
            YouTube
                .search(query, filter, recordSearchHistory = !(context.dataStore.data.first()[PauseSearchHistoryKey] ?: false))
                .onSuccess { result ->
                    // an extra, so the results never wait long for it
                    val lead = first?.let { kotlinx.coroutines.withTimeoutOrNull(1000) { it.await() } }.orEmpty()
                    val found = if (filter == YouTube.SearchFilter.FILTER_SONG) namedFirst(result.items) else result.items
                    val resolved = resolveSearchMetadata(found)
                    // the song the search names stays above an artist of the same name
                    val top = resolved.take(1).filter { it is SongItem && named(it) }
                    val resolvedItems = top + lead + resolved.drop(top.size)
                    val hideExplicit = context.dataStore.data.first()[HideExplicitKey] ?: false
                    val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
                    val hideYoutubeShorts = context.dataStore.data.first()[HideYoutubeShortsKey] ?: false
                    viewStateMap[filter.value] =
                        ItemsPage(
                            resolvedItems
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .filterYoutubeShorts(hideYoutubeShorts),
                            result.continuation,
                        )
                }.onFailure {
                    reportException(it)
                }
        }
    }

    init {
        viewModelScope.launch {
            filter.collect { load(it) }
        }
    }

    fun retry() {
        viewModelScope.launch { load(filter.value) }
    }

    fun loadMore() {
        val currentFilter = filter.value
        val filterValue = currentFilter?.value ?: return
        if (loadingMore) return
        loadingMore = true
        loadMoreFailed = false
        viewModelScope.launch {
            try {
                val viewState = viewStateMap[filterValue] ?: return@launch
                val continuation = viewState.continuation ?: return@launch
                val searchResult =
                    YouTube.searchContinuation(
                        continuation,
                        recordSearchHistory = !(context.dataStore.data.first()[PauseSearchHistoryKey] ?: false),
                    ).onFailure { reportException(it) }.getOrNull()
                if (searchResult == null) {
                    loadMoreFailed = true
                    return@launch
                }
                val resolvedItems = resolveSearchMetadata(searchResult.items)
                val prefs = context.dataStore.data.first()
                val hideExplicit = prefs[HideExplicitKey] ?: false
                val hideVideoSongs = prefs[HideVideoSongsKey] ?: false
                val hideYoutubeShorts = prefs[HideYoutubeShortsKey] ?: false
                val newItems = resolvedItems
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filterValue] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            } finally {
                loadingMore = false
            }
        }
    }
}
