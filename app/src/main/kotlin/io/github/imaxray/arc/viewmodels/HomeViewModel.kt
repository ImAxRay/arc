/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.AlbumItem
import io.github.imaxray.arc.innertube.models.Artist
import io.github.imaxray.arc.innertube.models.ArtistItem
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.innertube.models.SongItem
import kotlinx.coroutines.flow.combine
import io.github.imaxray.arc.arc.home.ArcLastPlayedKey
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.innertube.models.BrowseEndpoint
import io.github.imaxray.arc.innertube.models.EpisodeItem
import io.github.imaxray.arc.innertube.models.PodcastItem
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.innertube.models.filterExplicit
import io.github.imaxray.arc.innertube.models.filterVideoSongs
import io.github.imaxray.arc.innertube.models.filterYoutubeShorts
import io.github.imaxray.arc.innertube.pages.ExplorePage
import io.github.imaxray.arc.innertube.pages.HomePage
import io.github.imaxray.arc.innertube.utils.completed
import io.github.imaxray.arc.constants.AccountNameKey
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HideYoutubeShortsKey
import io.github.imaxray.arc.constants.InnerTubeCookieKey
import io.github.imaxray.arc.constants.WrappedSeenKey
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.Album
import io.github.imaxray.arc.db.entities.LocalItem
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.arc.BundledTracks
import io.github.imaxray.arc.db.entities.SpeedDialItem
import io.github.imaxray.arc.extensions.filterVideoSongs
import io.github.imaxray.arc.extensions.toEnum
import io.github.imaxray.arc.models.SimilarRecommendation
import io.github.imaxray.arc.ui.screens.wrapped.WrappedAudioService
import io.github.imaxray.arc.ui.screens.wrapped.WrappedManager
import io.github.imaxray.arc.utils.NetworkConnectivityObserver
import io.github.imaxray.arc.utils.SyncUtils
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.safeDataStoreEdit
import io.github.imaxray.arc.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.imaxray.arc.ui.utils.resize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import io.github.imaxray.arc.arc.home.DialPanel
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.random.Random

data class DailyDiscoverItem(
    val seed: Song,
    val recommendation: YTItem,
    val relatedEndpoint: BrowseEndpoint?
)

data class CommunityPlaylistItem(
    val playlist: PlaylistItem,
    val songs: List<SongItem>
)

/** Most speed dial can hold: three full pages of the biggest grid. The screen trims it to whole pages. */
internal const val SPEED_DIAL_MAX = 45

/**
 * The die's faces as energy, calm to wild, like the arousal axis of Russell's circumplex (tempo and loudness drive how
 * stirring music is). Each face lists chip titles to try in order, as accounts get different chips.
 */
internal val DICE_MOODS = listOf(
    listOf("Sleep", "Relax"),
    listOf("Relax", "Chill"),
    listOf("Focus", "Commute"),
    listOf("Feel good", "Romance"),
    listOf("Energize", "Workout"),
    listOf("Party", "Workout", "Energize"),
)
private const val MAX_HOME_PAGES = 6

/** Fewer songs than this and Quick picks or Forgotten favourites get topped up with liked songs. */
private const val MIN_PICKS = 10

private val bracketed = Regex("""\s*[(\[][^)\]]*[)\]]""")
private val nonWord = Regex("""[^\p{L}\p{N}]+""")

/**
 * What makes two dial items the same thing: a song uploaded as a song and again as a video has two ids, so
 * songs also match on title and first artist, without "(Official Video)" tails or an "Artist - " prefix.
 */
internal fun speedDialKey(item: YTItem): String {
    val artist = (item as? SongItem)?.artists?.firstOrNull()?.name ?: (item as? AlbumItem)?.artists?.firstOrNull()?.name
    if (item !is SongItem && item !is AlbumItem) return item.id
    fun norm(text: String) = text.lowercase().replace(bracketed, "").replace(nonWord, " ").trim()
    val a = artist?.let(::norm).orEmpty()
    val title = norm(item.title).removePrefix("$a ").trim().ifEmpty { return item.id }
    return "${if (item is SongItem) "song" else "album"}:$title|$a"
}

internal fun buildSpeedDialItems(
    pinned: List<YTItem>,
    keepListening: List<YTItem>,
    quickPicks: List<YTItem>,
    home: List<YTItem>,
    library: List<YTItem> = emptyList(),
): List<YTItem> {
    val seenIds = HashSet<String>()
    val seenKeys = HashSet<String>()
    val items = mutableListOf<YTItem>()
    // pinned ones are the user's own choice and stay even if they're videos
    pinned.forEach { if (seenIds.add(it.id)) items += it.also { item -> seenKeys += speedDialKey(item) } }
    for (item in keepListening + quickPicks + home + library) {
        if (items.size >= SPEED_DIAL_MAX) break
        if (item is SongItem && item.isVideoSong) continue
        if (item.id in seenIds || !seenKeys.add(speedDialKey(item))) continue
        seenIds += item.id
        items += item
    }
    val bundled = items.indexOfFirst { item -> BundledTracks.isBundled(item.id) && pinned.any { it.id == item.id } }
    if (bundled >= 0) items.add(minOf(BundledTracks.DIAL_SLOT, items.size - 1), items.removeAt(bundled))
    return items
}

/**
 * The dial as it stays between refreshes: every tile keeps its item while plays and history change underneath.
 * An unpinned item gives its tile to the next new one, a new pin joins the pins at the front, and only empty
 * slots at the end take items from [fresh].
 */
internal fun keepDialInPlace(
    shown: List<YTItem>,
    fresh: List<YTItem>,
    pinnedBefore: Set<String>,
    pinnedNow: Set<String>,
): List<YTItem> {
    val unpinned = pinnedBefore - pinnedNow
    val used = HashSet<String>()
    shown.forEach { if (it.id !in unpinned) used += speedDialKey(it) }
    val spare = fresh.filter { it.id !in pinnedNow && it.id !in unpinned && speedDialKey(it) !in used }.iterator()
    fun nextSpare(): YTItem? {
        while (spare.hasNext()) {
            val item = spare.next()
            if (used.add(speedDialKey(item))) return item
        }
        return null
    }
    val result = shown.mapNotNull { if (it.id in unpinned) nextSpare() else it }.toMutableList()
    val newPins = fresh.filter { it.id in pinnedNow && it.id !in pinnedBefore && used.add(speedDialKey(it)) }
    result.addAll(result.indexOfLast { it.id in pinnedNow } + 1, newPins)
    while (result.size < fresh.size) result += nextSpare() ?: break
    return result.take(SPEED_DIAL_MAX)
}

private val dialCacheJson = Json { ignoreUnknownKeys = true }

/** The dial as saved for the next cold start, in the form pinned tiles are already stored in. */
internal fun encodeDialCache(items: List<YTItem>): String =
    dialCacheJson.encodeToString(ListSerializer(SpeedDialItem.serializer()), items.filterNot { it is PodcastItem || it is EpisodeItem }.map(SpeedDialItem::fromYTItem))

internal fun decodeDialCache(text: String): List<YTItem> =
    runCatching { dialCacheJson.decodeFromString(ListSerializer(SpeedDialItem.serializer()), text).map { it.toYTItem() } }.getOrDefault(emptyList())

/** Cached speed dial; a backup restore deletes it so the old library's tiles never show. */
const val HOME_DIAL_FILE = "arc-home-dial.json"

/** Cached speed dial mood mixes by mood key, so mood tiles and flips are instant after a restart. */
const val HOME_DIAL_MOODS_FILE = "arc-home-dial-moods.json"

@Serializable
private data class CachedMoodMix(
    val item: SpeedDialItem,
    val playEndpoint: WatchEndpoint? = null,
)

internal fun encodeDialMoodCache(moods: Map<String, List<YTItem>>): String =
    dialCacheJson.encodeToString(
        MapSerializer(String.serializer(), ListSerializer(CachedMoodMix.serializer())),
        moods.mapValues { (_, items) ->
            items.filterNot { it is PodcastItem || it is EpisodeItem }.map { item ->
                CachedMoodMix(
                    item = SpeedDialItem.fromYTItem(item),
                    playEndpoint = (item as? PlaylistItem)?.playEndpoint,
                )
            }
        },
    )

internal fun decodeDialMoodCache(text: String): Map<String, List<YTItem>> =
    runCatching {
        dialCacheJson.decodeFromString(
            MapSerializer(String.serializer(), ListSerializer(CachedMoodMix.serializer())),
            text,
        ).mapValues { (_, entries) ->
            entries.map { cached ->
                val item = cached.item.toYTItem()
                if (item is PlaylistItem && cached.playEndpoint != null) {
                    item.copy(playEndpoint = cached.playEndpoint)
                } else {
                    item
                }
            }
        }.filterValues { it.isNotEmpty() }
    }.getOrDefault(emptyMap())

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val syncUtils: SyncUtils,
    val wrappedManager: WrappedManager,
    private val wrappedAudioService: WrappedAudioService,
    private val networkConnectivity: NetworkConnectivityObserver,
) : ViewModel() {
    val isRefreshing = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)
    val isRandomizing = MutableStateFlow(false)

    val quickPicks = MutableStateFlow<List<Song>?>(null)

    /** Quick picks without the liked-song filler, for the dial, which shows what is played. */
    private val quickPicksForDial = MutableStateFlow<List<Song>?>(null)
    val dailyDiscover = MutableStateFlow<List<DailyDiscoverItem>?>(null)
    val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
    val keepListening = MutableStateFlow<List<LocalItem>?>(null)
    val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
    val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    val homePage = MutableStateFlow<HomePage?>(null)
    val explorePage = MutableStateFlow<ExplorePage?>(null)
    val communityPlaylists = MutableStateFlow<List<CommunityPlaylistItem>?>(null)
    val selectedChip = MutableStateFlow<HomePage.Chip?>(null)

    /** The chosen mood's mixes; [homePage] stays unfiltered, since its rows are modules of their own. */
    val chipMixes = MutableStateFlow<List<YTItem>?>(null)

    val allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
    val allYtItems = MutableStateFlow<List<YTItem>>(emptyList())

    /** The song the dial's Continue tile falls back to when the player is empty: the last one the player had, else history's last, else the bundled song. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val continueSong: StateFlow<Song?> =
        combine(
            context.dataStore.data.map { it[ArcLastPlayedKey] }.distinctUntilChanged().flatMapLatest { id -> if (id == null) flowOf(null) else database.song(id) },
            database.latestEvent(),
            database.song(BundledTracks.firstSongId),
        ) { played, last, bundled -> played ?: last?.song ?: bundled }
            .distinctUntilChanged()
            .onEach { continueReady.value = true }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** What the speed dial shows right now, so the modules under it skip those. */
    val dialShownIds = MutableStateFlow<Set<String>>(emptySet())

    /** Recently played songs for Home's Recents; more than it shows, since the ones on the dial are skipped. */
    val recentSongs: StateFlow<List<Song>> =
        database.recentSongs(40).distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val pinnedSpeedDialItems: StateFlow<List<SpeedDialItem>> =
        database.speedDialDao.getAll()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The library's most played songs, so speed dial never has empty slots. */
    private val speedDialTopUp =
        database.mostPlayedSongs(fromTimeStamp = LocalDateTime.now().minusYears(30), limit = SPEED_DIAL_MAX)
            .map { songs -> songs.filterNot { it.song.isVideo }.map { it.toSpeedDialSong() } }
            .distinctUntilChanged()

    /** Bumped once when Home's first load is in (or took too long) and on every pull to refresh; only then is the dial rebuilt. */
    private val dialGeneration = MutableStateFlow(0)
    private var dialShown: List<YTItem> = emptyList()
    private var dialPinned: Set<String> = emptySet()
    private var dialBuiltFor = 0

    /** Next cold start's dial: the latest full build, so Home opens with tiles at once and they still change per launch. */
    private val dialCache = File(context.filesDir, HOME_DIAL_FILE)
    private var dialCacheJob: Job? = null
    private val homeLoaded = MutableStateFlow(false)

    /** Whether the Continue tile's song lookup has answered once; until then page 1 can't be laid out. */
    val continueReady = MutableStateFlow(false)

    /**
     * The song the dial leaves out because the Continue tile shows it, fixed when the dial is built, so a tile tapped
     * later stays put. Kept here, as the dial's own state is lost whenever Home scrolls it away or another tab opens.
     */
    var dialHiddenId: String? = null

    private val freshSpeedDial =
        combine(
            database.speedDialDao.getAll(),
            keepListening,
            quickPicksForDial,
            homePage,
            speedDialTopUp,
        ) { pinned, keepListening, quick, home, library ->
            pinned.mapTo(HashSet()) { it.id } to buildSpeedDialItems(
                pinned = pinned.map { it.toYTItem() },
                keepListening =
                    keepListening.orEmpty().mapNotNull { item ->
                        when (item) {
                            is Song -> item.takeUnless { it.song.isVideo }?.toSpeedDialSong()

                            is Album ->
                                AlbumItem(
                                    browseId = item.id,
                                    playlistId = item.album.playlistId ?: "",
                                    title = item.title,
                                    artists = item.artists.map { Artist(name = it.name, id = it.id) },
                                    year = item.album.year,
                                    thumbnail = item.thumbnailUrl ?: "",
                                )

                            is io.github.imaxray.arc.db.entities.Artist ->
                                ArtistItem(
                                    id = item.id,
                                    title = item.title,
                                    thumbnail = item.thumbnailUrl,
                                    shuffleEndpoint = null,
                                    radioEndpoint = null,
                                )

                            else -> null
                        }
                    },
                quickPicks = quick.orEmpty().filterNot { it.song.isVideo }.map { it.toSpeedDialSong() },
                home = home?.sections.orEmpty().flatMap { it.items },
                library = library,
            )
        }

    /**
     * Speed dial's items. Its sources arrive one by one and reshuffle on every play, so the dial waits for the first
     * load (a skeleton holds its place), then keeps each tile's item until the user refreshes or Arc restarts.
     */
    val speedDialItems: StateFlow<List<YTItem>> =
        combine(freshSpeedDial, dialGeneration, homeLoaded) { (pinned, fresh), generation, loaded ->
            if (generation == 0) return@combine emptyList()
            dialShown =
                if (generation != dialBuiltFor) {
                    dialHiddenId = null
                    fresh
                } else {
                    keepDialInPlace(dialShown, fresh, dialPinned, pinned)
                }
            dialBuiltFor = generation
            dialPinned = pinned
            if (loaded) saveDialCache(fresh)
            dialShown
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private fun saveDialCache(fresh: List<YTItem>) {
        dialCacheJob?.cancel()
        dialCacheJob =
            viewModelScope.launch(Dispatchers.IO) {
                delay(3_000L)
                val part = File(dialCache.path + ".part")
                runCatching {
                    part.writeText(encodeDialCache(fresh))
                    part.renameTo(dialCache)
                }
            }
    }

    private fun Song.toSpeedDialSong() =
        SongItem(
            id = id,
            title = title,
            artists = artists.map { Artist(name = it.name, id = it.id) },
            thumbnail = thumbnailUrl ?: "",
        )

    suspend fun getRandomItem(): YTItem? {
        try {
            isRandomizing.value = true

            val userSongs = mutableListOf<YTItem>()
            val otherSources = mutableListOf<YTItem>()

            quickPicks.value?.let { songs ->
                userSongs.addAll(songs.map { song ->
                    SongItem(
                        id = song.id,
                        title = song.title,
                        artists = song.artists.map { Artist(name = it.name, id = it.id) },
                        thumbnail = song.thumbnailUrl ?: "",
                        explicit = false
                    )
                })
            }

            keepListening.value?.let { items ->
                items.forEach { item ->
                    when (item) {
                        is Song -> userSongs.add(SongItem(
                            id = item.id,
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            thumbnail = item.thumbnailUrl ?: "",
                            explicit = false
                        ))
                        is Album -> otherSources.add(AlbumItem(
                            browseId = item.id,
                            playlistId = item.album.playlistId ?: "",
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            year = item.album.year,
                            thumbnail = item.thumbnailUrl ?: ""
                        ))
                        is io.github.imaxray.arc.db.entities.Artist -> otherSources.add(ArtistItem(
                            id = item.id,
                            title = item.title,
                            thumbnail = item.thumbnailUrl,
                            shuffleEndpoint = null,
                            radioEndpoint = null
                        ))
                        else -> {}
                    }
                }
            }

            otherSources.addAll(allYtItems.value)

            // Probability: 80% User Songs, 20% Other Sources
            val item = if (userSongs.isNotEmpty() && (otherSources.isEmpty() || Random.nextFloat() < 0.8f)) {
                userSongs.distinctBy { it.id }.shuffled().firstOrNull()
            } else {
                otherSources.distinctBy { it.id }.shuffled().firstOrNull()
            } ?: userSongs.firstOrNull() ?: otherSources.firstOrNull()

            return item
        } finally {
            isRandomizing.value = false
        }
    }

    val accountName = MutableStateFlow("Guest")
    val accountImageUrl = MutableStateFlow<String?>(null)

	val showWrappedCard: StateFlow<Boolean> = context.dataStore.data.map { prefs ->
        val seen = prefs[WrappedSeenKey] ?: false
        val isBeforeDate = LocalDate.now().isBefore(LocalDate.of(2026, 2, 1))

        isBeforeDate && !seen
    }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    val wrappedSeen: StateFlow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[WrappedSeenKey] ?: false
    }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    fun markWrappedAsSeen() {
        viewModelScope.launch(Dispatchers.IO) {
            context.safeDataStoreEdit {
                it[WrappedSeenKey] = true
            }
        }
    }
    private suspend fun getDailyDiscover() {
        val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
        val hideExplicit = context.dataStore.data.first()[HideExplicitKey] ?: false
        // own files have no YouTube id, so they can't seed related songs
        val likedSongs = database.likedSongsByCreateDateAsc().first().filterNot { it.song.isLocal }
        // few online likes: the most played online songs seed the rest
        val played = database.mostPlayedSongs(LocalDateTime.now().minusMonths(3), limit = 30).first().filterNot { it.song.isLocal }
        val seeds = (likedSongs.shuffled() + played.shuffled()).distinctBy { it.id }.take(5)
        if (seeds.isEmpty()) return
        
        // Use a synchronized list to collect results safely from concurrent coroutines
        val items = java.util.Collections.synchronizedList(mutableListOf<DailyDiscoverItem>())

        kotlinx.coroutines.coroutineScope {
            seeds.map { seed ->
                launch(Dispatchers.IO) {
                    val endpoint = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                    if (endpoint != null) {
                        YouTube.related(endpoint).onSuccess { page ->
                            val recommendations = page.songs
                                .filter { item ->
                                    if (hideVideoSongs && item.isVideoSong) return@filter false
                                    if (hideExplicit && item.explicit) return@filter false
                                    true
                                }
                                .shuffled()

                            // Simple check to avoid immediate duplicate of seed
                            val recommendation = recommendations.firstOrNull { rec ->
                                rec.id != seed.id
                            }

                            if (recommendation != null) {
                                items.add(
                                    DailyDiscoverItem(
                                        seed = seed,
                                        recommendation = recommendation,
                                        relatedEndpoint = endpoint
                                    )
                                )
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }
        
        // Final deduplication just in case multiple seeds recommended the same song
        dailyDiscover.value = items.toList().distinctBy { it.recommendation.id }.shuffled()
    }

    private suspend fun getQuickPicks() {
        val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
        val relatedSongs = database.quickPicks().first().filterVideoSongs(hideVideoSongs)
            .filterNot { io.github.imaxray.arc.arc.SongTriage.isLeftOut(context, it) }
        val forgotten = database.forgottenFavorites().first().filterVideoSongs(hideVideoSongs)
            .filterNot { io.github.imaxray.arc.arc.SongTriage.isLeftOut(context, it) }
            .take(8)

        // Gently surface up to 3 kept ("In") local/Drive songs in Quick Picks without pushing them into queues,
        // favoring tracks that match recently listened artists or haven't been played much yet.
        val keptOwn = io.github.imaxray.arc.arc.SongTriage.keptOwnSongs(context, database)
        val keptPicks =
            if (keptOwn.isNotEmpty()) {
                val recentArtistIds =
                    (relatedSongs + forgotten)
                        .flatMap { s -> s.artists.map { it.id } }
                        .toHashSet()
                val (artistMatched, otherKept) = keptOwn.partition { s -> s.artists.any { it.id in recentArtistIds } }
                val ordered = artistMatched.shuffled() + otherKept.sortedBy { it.song.totalPlayTime }.take(12).shuffled()
                ordered.take(3)
            } else {
                emptyList()
            }

        // Get similar songs from YouTube based on recent listening
        val recentSong = database.latestEvent().first()?.song
        val ytSimilarSongs = mutableListOf<Song>()

        if (recentSong != null && !recentSong.song.isLocal) {
            val endpoint = YouTube.next(WatchEndpoint(videoId = recentSong.id)).getOrNull()?.relatedEndpoint
            if (endpoint != null) {
                YouTube.related(endpoint).onSuccess { page ->
                    // Convert YouTube songs to local Song format if they exist in database
                    page.songs.take(10).forEach { ytSong ->
                        database.song(ytSong.id).first()?.let { localSong ->
                            if (!hideVideoSongs || !localSong.song.isVideo) {
                                ytSimilarSongs.add(localSong)
                            }
                        }
                    }
                }
            }
        }

        // Combine all sources and remove duplicates
        val combined = (relatedSongs + forgotten + ytSimilarSongs + keptPicks)
            .distinctBy { it.id }
            .shuffled()
            .take(20)

        quickPicksForDial.value = combined
        // related songs build up as songs play; until there are enough, liked songs fill the row (not the dial)
        quickPicks.value =
            if (combined.size >= MIN_PICKS) combined
            else (combined + database.likedSongsByCreateDateAsc().first().filterVideoSongs(hideVideoSongs).shuffled()).distinctBy { it.id }.take(20)
    }

    private suspend fun getCommunityPlaylists() {
        val fresh = communityPlaylists.value == null
        val fromTimeStamp = LocalDateTime.now().minusWeeks(4)
        val artistSeeds = database.mostPlayedArtists(fromTimeStamp, limit = 10).first()
            .filter { it.artist.isYouTubeArtist }
            .shuffled().take(3)
        val songSeeds = database.mostPlayedSongs(fromTimeStamp = fromTimeStamp, limit = 5, offset = 0, toTimeStamp = LocalDateTime.now()).first()
            .shuffled().take(2)

        val candidatePlaylists = java.util.Collections.synchronizedList(mutableListOf<PlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            artistSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    YouTube.artist(seed.id).onSuccess { page ->
                        page.sections.forEach { section ->
                            section.items.filterIsInstance<PlaylistItem>().forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" && 
                                    playlist.author?.name != "YouTube" && 
                                    playlist.author?.name != "Playlist" &&
                                    playlist.author?.name != seed.artist.name &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }
            
            songSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    val endpoint = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                    if (endpoint != null) {
                        YouTube.related(endpoint).onSuccess { page ->
                            page.playlists.forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" && 
                                    playlist.author?.name != "YouTube" && 
                                    playlist.author?.name != "Playlist" &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }
        }

        val uniqueCandidates = candidatePlaylists.distinctBy { it.id }.shuffled().take(5)

        val playlists = java.util.Collections.synchronizedList(mutableListOf<CommunityPlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            uniqueCandidates.map { playlist ->
                launch(Dispatchers.IO) {
                    YouTube.playlist(playlist.id).onSuccess { page ->
                        val songs = page.songs.take(10)
                        if (songs.isNotEmpty()) {
                            // Use song count from the playlist page if available, otherwise use original
                            val songCountText = page.playlist.songCountText ?: playlist.songCountText
                            val updatedPlaylist = playlist.copy(songCountText = songCountText)
                            playlists.add(CommunityPlaylistItem(updatedPlaylist, songs))
                            // on the first load each card shows as soon as it's in, instead of all after the slowest
                            if (fresh) communityPlaylists.value = playlists.toList()
                        }
                    }
                }
            }.forEach { it.join() }
        }

        communityPlaylists.value = playlists.toList()
    }

    private suspend fun load() {
        isLoading.value = true
        val hideExplicit = context.dataStore.data.first()[HideExplicitKey] ?: false
        val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
        val hideYoutubeShorts = context.dataStore.data.first()[HideYoutubeShortsKey] ?: false
        val fromTimeStamp = LocalDateTime.now().minusWeeks(2)

        // Phase 1: Load essential sections in parallel — local DB (fast) + YouTube home page.
        // isLoading is set to false as soon as all Phase 1 tasks complete so the UI appears quickly.
        // its own chain of requests, so it starts now rather than after YouTube's home
        viewModelScope.launch(Dispatchers.IO) { getCommunityPlaylists() }
        coroutineScope {
            launch(Dispatchers.IO) { getQuickPicks() }

            launch(Dispatchers.IO) {
                // the query needs a month of history; until it finds enough, liked songs not heard in two weeks fill in
                val found = database.forgottenFavorites().first()
                    .filterNot { io.github.imaxray.arc.arc.SongTriage.isLeftOut(context, it) }
                val forgotten =
                    if (found.size >= MIN_PICKS) found
                    else {
                        val recent = database.mostPlayedSongs(LocalDateTime.now().minusWeeks(2), limit = 500).first().mapTo(HashSet()) { it.id }
                        found + database.likedSongsByCreateDateAsc().first().filterNot { it.id in recent }.shuffled().take(40)
                    }
                forgottenFavorites.value = forgotten.filterVideoSongs(hideVideoSongs).shuffled().take(20)
            }

            launch(Dispatchers.IO) {
                val songs = database.mostPlayedSongs(fromTimeStamp = fromTimeStamp, limit = 15, offset = 5, toTimeStamp = LocalDateTime.now()).first()
                    .filterVideoSongs(hideVideoSongs)
                    .filterNot { io.github.imaxray.arc.arc.SongTriage.isLeftOut(context, it) }
                    .shuffled().take(10)
                val albums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2).first()
                    .filter { it.album.thumbnailUrl != null }.shuffled().take(5)
                val artists = database.mostPlayedArtists(fromTimeStamp).first()
                    .filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null }.shuffled().take(5)
                keepListening.value = (songs + albums + artists).shuffled()
            }

            launch(Dispatchers.IO) {
                YouTube.home().onSuccess { page ->
                    val first = page.copy(sections = page.sections.filtered(hideExplicit, hideVideoSongs, hideYoutubeShorts))
                    // on a refresh the old full page stays until the new one is whole, so rows further down don't blink out
                    if (homePage.value == null) homePage.value = first
                    viewModelScope.launch(Dispatchers.IO) { loadRestOfHome(first, hideExplicit, hideVideoSongs, hideYoutubeShorts) }
                }.onFailure { reportException(it) }
            }

            if (YouTube.cookie != null) {
                launch(Dispatchers.IO) { loadAccountInfo() }
                launch(Dispatchers.IO) { loadAccountPlaylists() }
            }
        }

        allLocalItems.value = (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
            .filter { it is Song || it is Album }
        isLoading.value = false
        homeLoaded.value = true
        dialGeneration.compareAndSet(0, 1)

        // Phase 2: Heavy multi-request operations — run in background without blocking the UI.
        viewModelScope.launch(Dispatchers.IO) { getDailyDiscover() }

        viewModelScope.launch(Dispatchers.IO) {
            YouTube.explore().onSuccess { page ->
                explorePage.value = page.copy(
                    newReleaseAlbums = page.newReleaseAlbums.filterOutNulls().filterExplicit(hideExplicit),
                    moodAndGenres = page.moodAndGenres.filterOutNulls()
                )
            }.onFailure { reportException(it) }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val artistRecommendations = database.mostPlayedArtists(fromTimeStamp, limit = 15).first()
                .filter { it.artist.isYouTubeArtist }
                .shuffled().take(4)
                .mapNotNull {
                    val items = mutableListOf<YTItem>()
                    YouTube.artist(it.id).onSuccess { page ->
                        page.sections.takeLast(3).forEach { section -> items += section.items }
                    }
                    SimilarRecommendation(
                        title = it,
                        items = items
                            .distinctBy { item -> item.id }
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .shuffled().take(12)
                            .ifEmpty { return@mapNotNull null }
                    )
                }

            val songRecommendations = database.mostPlayedSongs(fromTimeStamp = fromTimeStamp, limit = 15, offset = 0, toTimeStamp = LocalDateTime.now()).first()
                .filter { it.album != null }
                .shuffled().take(3)
                .mapNotNull { song ->
                    val endpoint = YouTube.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint
                        ?: return@mapNotNull null
                    val page = YouTube.related(endpoint).getOrNull() ?: return@mapNotNull null
                    SimilarRecommendation(
                        title = song,
                        items = (page.songs.shuffled().take(10) +
                                page.albums.shuffled().take(5) +
                                page.artists.shuffled().take(3) +
                                page.playlists.shuffled().take(3))
                            .distinctBy { it.id }
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .shuffled()
                            .ifEmpty { return@mapNotNull null }
                    )
                }

            val albumRecommendations = database.mostPlayedAlbums(fromTimeStamp, limit = 10).first()
                .filter { it.album.thumbnailUrl != null }
                .shuffled().take(2)
                .mapNotNull { album ->
                    val items = mutableListOf<YTItem>()
                    YouTube.album(album.id).onSuccess { page ->
                        page.otherVersions.let { items += it }
                    }
                    album.artists.firstOrNull()?.id?.let { artistId ->
                        YouTube.artist(artistId).onSuccess { page ->
                            page.sections.lastOrNull()?.items?.let { items += it }
                        }
                    }
                    SimilarRecommendation(
                        title = album,
                        items = items
                            .distinctBy { it.id }
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .shuffled().take(10)
                            .ifEmpty { return@mapNotNull null }
                    )
                }

            similarRecommendations.value = (artistRecommendations + songRecommendations + albumRecommendations).shuffled()
            allYtItems.value = similarRecommendations.value?.flatMap { it.items }.orEmpty() +
                    homePage.value?.sections?.flatMap { it.items }.orEmpty()
        }
    }

    /** YouTube's home comes in pages (five on a signed-in account); every row is a module, so all of them are fetched. */
    private suspend fun loadRestOfHome(first: HomePage, hideExplicit: Boolean, hideVideoSongs: Boolean, hideYoutubeShorts: Boolean) {
        val fresh = homePage.value === first
        var page = first
        repeat(MAX_HOME_PAGES) {
            val next = page.continuation?.let { YouTube.home(it).getOrNull() } ?: return@repeat
            page = HomePage(first.chips, page.sections + next.sections.filtered(hideExplicit, hideVideoSongs, hideYoutubeShorts), next.continuation)
            if (fresh) homePage.value = page
        }
        homePage.value = page
    }

    private fun List<HomePage.Section>.filtered(hideExplicit: Boolean, hideVideoSongs: Boolean, hideYoutubeShorts: Boolean) =
        mapNotNull { section ->
            val items = section.items.filterOutNulls().filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)
            if (items.isEmpty()) null else section.copy(items = items)
        }

    fun toggleChip(chip: HomePage.Chip?) {
        chipMixes.value = null
        if (chip == null || chip == selectedChip.value) {
            selectedChip.value = null
            return
        }
        selectedChip.value = chip
        viewModelScope.launch(Dispatchers.IO) { loadChip(chip) }
    }

    private suspend fun loadChip(chip: HomePage.Chip) {
        val mixes = moodMixes(chip.endpoint?.params)
        if (selectedChip.value != chip) return
        // nothing to show, so the chip lets go rather than leave a shimmer up
        if (mixes.isEmpty()) selectedChip.compareAndSet(chip, null) else chipMixes.value = mixes
    }

    /** One mood's mixes: its page's Mixed for you, else the page's first row of playlists. */
    private suspend fun moodMixes(params: String?): List<YTItem> {
        val hideExplicit = context.dataStore.data.first()[HideExplicitKey] ?: false
        val hideVideoSongs = context.dataStore.data.first()[HideVideoSongsKey] ?: false
        val hideYoutubeShorts = context.dataStore.data.first()[HideYoutubeShortsKey] ?: false
        var page = YouTube.home(params = params).getOrNull()
        val sections = page?.sections.orEmpty().toMutableList()
        fun mixed() = sections.firstOrNull { it.endpoint?.browseId == "FEmusic_mixed_for_you" }
        // Mixed for you can sit further down the mood's page than its first batch of rows
        repeat(2) {
            val more = page?.continuation?.takeIf { mixed() == null } ?: return@repeat
            page = YouTube.home(continuation = more).getOrNull()
            sections += page?.sections.orEmpty()
        }
        val shown = sections.filtered(hideExplicit, hideVideoSongs, hideYoutubeShorts)
        // only the account's own mixes: editorial playlists (RDCLAK…) also sit on the mood's pages
        fun personal(items: List<YTItem>) = items.filter { it is PlaylistItem && it.id.removePrefix("VL").let { id -> id.startsWith("RD") && !id.startsWith("RDCLAK") } }
        mixed()?.let { row ->
            // the row shows a handful; its own page holds every mix, Supermix included
            val all = row.endpoint?.let { YouTube.browse(it.browseId, it.params).getOrNull() }?.items.orEmpty().flatMap { it.items }
            val mixes = personal(all).ifEmpty { personal(shown.firstOrNull { it.endpoint?.browseId == "FEmusic_mixed_for_you" }?.items.orEmpty()) }
            if (mixes.isNotEmpty()) return mixes.distinctBy { it.id }
        }
        // the mood's page also repeats Listen again, Song mixes and so on, which aren't about the mood; accounts with
        // little history get no Mixed for you, so the mood's first row of playlists stands in
        return shown.firstOrNull { section -> section.items.all { it is PlaylistItem } }?.items.orEmpty().distinctBy { it.id }
    }

    /** The account's mood chips, Podcasts left out (it isn't a mood). */
    fun moodChips(): List<HomePage.Chip> = homePage.value?.chips.orEmpty().filterNot { it.title.equals("Podcasts", ignoreCase = true) }

    /** A mood panel on the dial that is switched on: the tiles nearest it show [dialMoodMixes] until it's tapped again. */
    val dialMood = MutableStateFlow<DialPanel.Mood?>(null)
    val dialMoodMixes = MutableStateFlow<List<YTItem>?>(null)

    /** First mix cover per dial mood, by [moodKey], for the mood's own tile. */
    val moodCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    private val dialMoodCache = java.util.concurrent.ConcurrentHashMap<String, List<YTItem>>()
    private val dialMoodsCacheFile = File(context.filesDir, HOME_DIAL_MOODS_FILE)
    private val dialMoodsCacheLoaded = CompletableDeferred<Unit>()
    private val cookieReady = CompletableDeferred<Unit>()
    private var dialMoodsCacheJob: Job? = null
    private val inFlightDialMoods = java.util.concurrent.ConcurrentHashMap<String, Deferred<List<YTItem>>>()

    private fun moodKey(mood: DialPanel.Mood) = mood.params ?: mood.title

    private fun saveDialMoodCache() {
        dialMoodsCacheJob?.cancel()
        dialMoodsCacheJob =
            viewModelScope.launch(Dispatchers.IO) {
                delay(500L)
                val snapshot = dialMoodCache.toMap()
                if (snapshot.isEmpty()) return@launch
                val part = File(dialMoodsCacheFile.path + ".part")
                runCatching {
                    part.writeText(encodeDialMoodCache(snapshot))
                    part.renameTo(dialMoodsCacheFile)
                }
            }
    }

    private fun prefetchMoodCovers(items: List<YTItem>) {
        val loader = context.imageLoader
        items.firstNotNullOfOrNull { it.thumbnail }?.let { cover ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(cover.resize(360, 360))
                    .size(360, 360)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
            )
        }
        items.take(8).forEach { mix ->
            val url = mix.thumbnail ?: return@forEach
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(url.resize(200, 200))
                    .size(200, 200)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
            )
        }
    }

    /** A dial mood's mixes, cached on disk and deduplicated across concurrent cover/tap requests. */
    private suspend fun fetchDialMood(mood: DialPanel.Mood, forceRefresh: Boolean = false): List<YTItem> {
        dialMoodsCacheLoaded.await()
        val key = moodKey(mood)
        if (!forceRefresh) dialMoodCache[key]?.let { return it }
        val deferred =
            inFlightDialMoods.computeIfAbsent(key) {
                viewModelScope.async(Dispatchers.IO) {
                    try {
                        cookieReady.await()
                        val params = resolveMood(mood.title, mood.params)?.endpoint?.params ?: mood.params
                        moodMixes(params).also {
                            if (it.isNotEmpty()) {
                                dialMoodCache[key] = it
                                saveDialMoodCache()
                                prefetchMoodCovers(it)
                                it.firstNotNullOfOrNull { item -> item.thumbnail }?.let { cover ->
                                    moodCovers.update { map -> map + (key to cover) }
                                }
                            }
                        }
                    } finally {
                        inFlightDialMoods.remove(key)
                    }
                }
            }
        return deferred.await()
    }

    fun loadMoodCover(mood: DialPanel.Mood) {
        val key = moodKey(mood)
        if (key in moodCovers.value) return
        dialMoodCache[key]?.firstNotNullOfOrNull { it.thumbnail }?.let { cachedCover ->
            moodCovers.update { it + (key to cachedCover) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val cover = fetchDialMood(mood).firstNotNullOfOrNull { it.thumbnail } ?: return@launch
            moodCovers.update { it + (key to cover) }
        }
    }

    fun toggleDialMood(mood: DialPanel.Mood) {
        if (dialMood.value == mood) {
            dialMood.value = null
            dialMoodMixes.value = null
            return
        }
        val cached = dialMoodCache[moodKey(mood)]
        if (cached != null) {
            dialMood.value = mood
            dialMoodMixes.value = cached
            return
        }
        dialMoodMixes.value = null
        dialMood.value = mood
        viewModelScope.launch(Dispatchers.IO) {
            val mixes = fetchDialMood(mood)
            if (dialMood.value != mood) return@launch
            if (mixes.isEmpty()) dialMood.compareAndSet(mood, null) else dialMoodMixes.value = mixes
        }
    }

    /** A stored mood found again among today's chips: by params, then by title. */
    fun resolveMood(title: String, params: String?): HomePage.Chip? {
        val chips = moodChips()
        return chips.firstOrNull { params != null && it.endpoint?.params == params } ?: chips.firstOrNull { it.title.equals(title, ignoreCase = true) }
    }

    private var lastDiceMix: String? = null

    /** A mix for the die's [face]: each face is a step up in energy (see [DICE_MOODS]); never the same mix twice in a row. */
    suspend fun diceMix(face: Int): PlaylistItem? {
        val titles = DICE_MOODS.getOrNull(face - 1) ?: return null
        val chips = moodChips()
        val chip = titles.firstNotNullOfOrNull { title -> chips.firstOrNull { it.title.equals(title, ignoreCase = true) } } ?: chips.randomOrNull() ?: return null
        val mixes = moodMixes(chip.endpoint?.params).filterIsInstance<PlaylistItem>()
        return (mixes.filterNot { it.id == lastDiceMix }.randomOrNull() ?: mixes.randomOrNull())?.also { lastDiceMix = it.id }
    }

    private suspend fun loadAccountInfo() {
        YouTube.accountInfo().onSuccess { info ->
            accountName.value = info.name
            accountImageUrl.value = info.thumbnailUrl
            io.github.imaxray.arc.arc.SignedOut.youTube.value = false
        }.onFailure {
            // a saved cookie that no longer opens the account menu means Google ended the session
            if (YouTube.cookie != null && it is NullPointerException) io.github.imaxray.arc.arc.SignedOut.youTube.value = true
            reportException(it)
        }
    }

    private suspend fun loadAccountPlaylists() {
        val hideYoutubeShorts = context.dataStore.data.first()[HideYoutubeShortsKey] ?: false
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            accountPlaylists.value = it.items.filterIsInstance<PlaylistItem>()
                .filterOutNulls()
                .filterNot { it.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts)
        }.onFailure {
            reportException(it)
        }
    }

    /**
     * Safely filters out null items from a list whose type says non-null
     * but may contain nulls at runtime due to JSON parsing.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> List<T>.filterOutNulls(): List<T> =
        (this as List<T?>).filterNotNull()

    /** [fromUser] is a pull to refresh, the one time besides a restart that the dial gets new items. */
    fun refresh(fromUser: Boolean = true) {
        if (isRefreshing.value) return
        isRefreshing.value = true
        viewModelScope.launch(Dispatchers.IO) { io.github.imaxray.arc.arc.OwnMusicSync.onPullToRefresh(context, database) }
        viewModelScope.launch(Dispatchers.IO) {
            selectedChip.value?.let { launch { loadChip(it) } }
            load()
            if (fromUser) {
                dialGeneration.value++
                dialMood.value?.let { activeMood ->
                    launch {
                        val fresh = fetchDialMood(activeMood, forceRefresh = true)
                        if (dialMood.value == activeMood && fresh.isNotEmpty()) dialMoodMixes.value = fresh
                    }
                }
            }
            isRefreshing.value = false
        }
        // Run sync when user manually refreshes
        viewModelScope.launch(Dispatchers.IO) {
            syncUtils.tryAutoSync()
        }
    }

    override fun onCleared() {
        super.onCleared()
        wrappedManager.dispose()
    }

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { if (dialCache.exists()) decodeDialCache(dialCache.readText()) else emptyList() }
            if (cached.isNotEmpty() && dialGeneration.value == 0) {
                dialShown = cached
                dialBuiltFor = 1
                dialGeneration.value = 1
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cachedMoods = if (dialMoodsCacheFile.exists()) decodeDialMoodCache(dialMoodsCacheFile.readText()) else emptyMap()
                if (cachedMoods.isNotEmpty()) {
                    dialMoodCache.putAll(cachedMoods)
                    val covers =
                        cachedMoods.mapNotNull { (key, items) ->
                            items.firstNotNullOfOrNull { it.thumbnail }?.let { key to it }
                        }.toMap()
                    if (covers.isNotEmpty()) moodCovers.update { covers + it }
                    cachedMoods.values.forEach { prefetchMoodCovers(it) }
                }
            } finally {
                dialMoodsCacheLoaded.complete(Unit)
            }
        }
        // a slow network must not keep the dial a skeleton
        viewModelScope.launch {
            delay(2_500L)
            dialGeneration.compareAndSet(0, 1)
        }

        // Run sync in separate coroutine with cooldown to avoid blocking UI
        viewModelScope.launch(Dispatchers.IO) {
            syncUtils.tryAutoSync()
        }

        var wasOffline = !networkConnectivity.networkStatus.value
        viewModelScope.launch(Dispatchers.IO) {
            networkConnectivity.networkStatus.collect { isConnected ->
                if (!isConnected) {
                    wasOffline = true
                } else if (wasOffline) {
                    wasOffline = false
                    refresh(fromUser = false)
                }
            }
        }

        // Prepare wrapped data in background
        viewModelScope.launch(Dispatchers.IO) {
            showWrappedCard.collect { shouldShow ->
                if (shouldShow && !wrappedManager.state.value.isDataReady) {
                    try {
                        wrappedManager.prepare()
                        val state = wrappedManager.state.first { it.isDataReady }
                        val trackMap = state.trackMap
                        if (trackMap.isNotEmpty()) {
                            val firstTrackId = trackMap.entries.first().value
                            wrappedAudioService.prepareTrack(firstTrackId)
                        }
                    } catch (e: Exception) {
                        reportException(e)
                    }
                }
            }
        }

        // Listen for cookie changes and reload account data
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[InnerTubeCookieKey] to it[AccountNameKey] }
                .distinctUntilChanged()
                .collect { (cookie, savedAccountName) ->
                    if (!cookie.isNullOrEmpty()) {
                        YouTube.cookie = cookie
                        cookieReady.complete(Unit)
                        accountName.value = savedAccountName.orEmpty().ifBlank { "Guest" }
                        loadAccountInfo()
                    } else {
                        cookieReady.complete(Unit)
                        accountName.value = "Guest"
                        accountImageUrl.value = null
                        accountPlaylists.value = null
                    }
                }
        }

        // Listen for HideYoutubeShorts preference changes and reload account playlists instantly
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: false }
                .distinctUntilChanged()
                .collect {
                    if (YouTube.cookie != null && accountPlaylists.value != null) {
                        loadAccountPlaylists()
                    }
                }
        }
    }

    private var isHomeDataLoaded = false

    fun loadHomeData() {
        if (isHomeDataLoaded) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cookie = context.dataStore.data
                    .map { it[InnerTubeCookieKey] }
                    .distinctUntilChanged()
                    .first()

                if (!cookie.isNullOrEmpty()) {
                    YouTube.cookie = cookie
                }

                isHomeDataLoaded = true
                load()
            } catch (e: Exception) {
                isHomeDataLoaded = false
                Timber.e(e, "Failed to load home data")
            }
        }
    }
}
