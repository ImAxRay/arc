/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:Suppress("DEPRECATION")

package io.github.imaxray.arc.playback

import io.github.imaxray.arc.constants.AudioQualityMobileKey
import io.github.imaxray.arc.arc.dislikedSongs
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.SQLException
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import io.github.imaxray.arc.playback.audio.VolumeNormalizationAudioProcessor
import io.github.imaxray.arc.utils.safeDataStoreEdit
import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.Preferences
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import com.metrolist.innertubex.extraction.ContentHints
import io.github.imaxray.arc.lastfm.LastFM
import io.github.imaxray.arc.MainActivity
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AddToPlaylistPosition
import io.github.imaxray.arc.constants.AddToPlaylistPositionKey
import io.github.imaxray.arc.constants.AndroidAutoTargetPlaylistKey
import io.github.imaxray.arc.constants.AudioNormalizationKey
import io.github.imaxray.arc.constants.AudioQualityKey
import io.github.imaxray.arc.constants.AutoLoadMoreKey
import io.github.imaxray.arc.constants.AutoSkipNextOnErrorKey
import io.github.imaxray.arc.constants.CrossfadeDurationKey
import io.github.imaxray.arc.constants.CrossfadeEnabledKey
import io.github.imaxray.arc.arc.NewSongs
import io.github.imaxray.arc.arc.ArcSkipOfftopicKey
import io.github.imaxray.arc.arc.SponsorSkip
import io.github.imaxray.arc.constants.EnableLastFMScrobblingKey
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HistoryDuration
import io.github.imaxray.arc.constants.LastFMUseNowPlaying
import io.github.imaxray.arc.constants.MediaSessionConstants
import io.github.imaxray.arc.constants.MediaSessionConstants.CommandAddToTargetPlaylist
import io.github.imaxray.arc.constants.MediaSessionConstants.CommandToggleLike
import io.github.imaxray.arc.constants.MediaSessionConstants.CommandToggleRepeatMode
import io.github.imaxray.arc.constants.MediaSessionConstants.CommandToggleShuffle
import io.github.imaxray.arc.constants.MediaSessionConstants.CommandToggleStartRadio
import io.github.imaxray.arc.constants.PauseListenHistoryKey
import io.github.imaxray.arc.arc.home.ArcLastPlayedKey
import io.github.imaxray.arc.arc.Usage
import io.github.imaxray.arc.constants.PauseOnMute
import io.github.imaxray.arc.constants.PersistentShuffleAcrossQueuesKey
import io.github.imaxray.arc.constants.PlayerVolumeKey
import io.github.imaxray.arc.constants.PreventDuplicateTracksInQueueKey
import io.github.imaxray.arc.constants.ArcRepeatOnePersistsKey
import io.github.imaxray.arc.constants.ArcUsbBitPerfectKey
import io.github.imaxray.arc.constants.CrossfadeKeepAlbumsGaplessKey
import io.github.imaxray.arc.arc.AlbumCrossfade
import io.github.imaxray.arc.arc.UsbDacAudio
import io.github.imaxray.arc.playback.AlbumTransition
import io.github.imaxray.arc.playback.CrossfadePolicy
import androidx.media3.common.Tracks
import kotlinx.coroutines.flow.StateFlow
import io.github.imaxray.arc.constants.RepeatModeKey
import io.github.imaxray.arc.constants.ResumeOnBluetoothConnectKey
import io.github.imaxray.arc.constants.ScrobbleDelayPercentKey
import io.github.imaxray.arc.constants.ScrobbleDelaySecondsKey
import io.github.imaxray.arc.constants.ScrobbleMinSongDurationKey
import io.github.imaxray.arc.constants.ShowLyricsKey
import io.github.imaxray.arc.constants.ShuffleModeKey
import io.github.imaxray.arc.constants.ShufflePlaylistFirstKey
import io.github.imaxray.arc.constants.SimilarContent
import io.github.imaxray.arc.constants.SkipSilenceInstantKey
import io.github.imaxray.arc.constants.SkipSilenceKey
import io.github.imaxray.arc.constants.StopMusicOnTaskClearKey
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.arc.StreamReadAhead
import io.github.imaxray.arc.db.entities.Event
import io.github.imaxray.arc.db.entities.LyricsEntity
import io.github.imaxray.arc.db.entities.RelatedSongMap
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.di.DownloadCache
import io.github.imaxray.arc.di.PlayerCache
import io.github.imaxray.arc.eq.EqualizerService
import io.github.imaxray.arc.eq.audio.CustomEqualizerAudioProcessor
import io.github.imaxray.arc.eq.data.EQProfileRepository
import io.github.imaxray.arc.extensions.SilentHandler
import io.github.imaxray.arc.extensions.collect
import io.github.imaxray.arc.extensions.collectLatest
import io.github.imaxray.arc.extensions.currentMetadata
import io.github.imaxray.arc.extensions.findNextMediaItemById
import io.github.imaxray.arc.extensions.mediaItems
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.extensions.toEnum
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.extensions.toPersistQueue
import io.github.imaxray.arc.extensions.togglePlayPause
import io.github.imaxray.arc.extensions.toQueue
import io.github.imaxray.arc.lyrics.LyricsHelper
import io.github.imaxray.arc.models.PersistPlayerState
import io.github.imaxray.arc.models.PersistQueue
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.playback.audio.SilenceDetectorAudioProcessor
import io.github.imaxray.arc.arc.AddonLists
import io.github.imaxray.arc.arc.AddonStreams
import io.github.imaxray.arc.arc.useSavedNames
import io.github.imaxray.arc.arc.vinyl.VinylTapProcessor
import io.github.imaxray.arc.playback.queues.EmptyQueue
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.playback.queues.Queue
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import io.github.imaxray.arc.playback.queues.filterExplicit
import io.github.imaxray.arc.playback.queues.filterVideoSongs
import io.github.imaxray.arc.constants.LoudnessLevel
import io.github.imaxray.arc.constants.LoudnessLevelKey
import io.github.imaxray.arc.utils.CoilBitmapLoader
import io.github.imaxray.arc.utils.NetworkConnectivityObserver
import io.github.imaxray.arc.utils.ScrobbleManager
import io.github.imaxray.arc.utils.SyncUtils
import io.github.imaxray.arc.utils.InnerTubeXPlayer
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.audio.normalizationGainMb
import io.github.imaxray.arc.queue.appendedOrder
import io.github.imaxray.arc.queue.shuffledOrder
import io.github.imaxray.arc.utils.reportException
import io.github.imaxray.arc.widget.ArcWidgetManager
import io.github.imaxray.arc.widget.WidgetUpdates
import io.github.imaxray.arc.widget.MusicWidgetReceiver
import dagger.hilt.android.AndroidEntryPoint
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.ObjectOutputStream
import java.time.LocalDateTime
import javax.inject.Inject
import java.util.Collections

private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L
private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@androidx.annotation.OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicService :
    MediaLibraryService(),
    Player.Listener,
    PlaybackStatsListener.Callback {
    @Inject
    @io.github.imaxray.arc.di.ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var lyricsHelper: LyricsHelper

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

    @Inject
    lateinit var equalizerService: EqualizerService

    @Inject
    lateinit var eqProfileRepository: EQProfileRepository

    @Inject
    lateinit var widgetManager: ArcWidgetManager

    @Inject
    lateinit var listenTogetherManager: io.github.imaxray.arc.listentogether.ListenTogetherManager

    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
    private var wasPlayingBeforeAudioFocusLoss = false
    private var wasReverseLoopPlayingBeforeAudioFocusLoss = false
    private var hasAudioFocus = false
    private var reentrantFocusGain = false
    private var wasPlayingBeforeVolumeMute = false
    private var isPausedByVolumeMute = false

    private var crossfadeEnabled = false
    private var crossfadeDuration = 5000f
    private var crossfadeGapless = true
    private var albumCrossfadeOverrides: Map<String, AlbumTransition> = emptyMap()
    private var holdCurrentTrack = false

    /**
     * Prevents advancing or crossfading into the next track (e.g. while editing lyrics).
     * Cancels any scheduled crossfade and pauses cleanly at the end of the current item.
     */
    fun setHoldCurrentTrack(hold: Boolean) {
        if (holdCurrentTrack == hold) return
        holdCurrentTrack = hold
        if (::player.isInitialized) {
            player.pauseAtEndOfMediaItems = hold
        }
        if (hold) {
            crossfade.cancel()
        } else {
            crossfade.schedule()
        }
    }
    private var usbBitPerfectEnabled = false
    private var skipOfftopic = true
    private var offtopicJob: Job? = null
    internal val abLoops by lazy {
        AbLoopController(
            context = this,
            scope = scope,
            currentPlayer = { if (::player.isInitialized) player else null },
            effectiveVolume = { if (::playerVolume.isInitialized) calculateEffectiveVolume() else 1f },
            requestAudioFocus = { requestAudioFocus() },
        ) { crossfade.schedule() }
    }
    @Volatile
    var triageLooping = false
    private var lastPausedAtMs = 0L

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var savedNamesJob: Job? = null

    @Volatile
    private var dislikedSongIds: Set<String> = emptySet()

    /** A disliked song never plays: it's skipped as soon as it comes up, or playback stops if nothing follows. */
    private fun skipIfDisliked() {
        val id = player.currentMediaItem?.mediaId ?: return
        if (id !in dislikedSongIds) return
        if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.pause()
    }

    private val binder = MusicBinder()

    inner class MusicBinder : Binder() {
        val service: MusicService
            get() = this@MusicService
    }

    private lateinit var connectivityManager: ConnectivityManager
    lateinit var connectivityObserver: NetworkConnectivityObserver
    val waitingForNetworkConnection = MutableStateFlow(false)
    private val isNetworkConnected = MutableStateFlow(false)
    val currentStreamClient = MutableStateFlow<String?>(null)

    private lateinit var audioQuality: io.github.imaxray.arc.constants.AudioQuality

    @Volatile
    private var mobileAudioQuality = io.github.imaxray.arc.constants.AudioQuality.LOW

    private var currentQueue: Queue = EmptyQueue
    private var loadMoreJob: Job? = null
    private var loadMoreQueue: Queue? = null
    var queueTitle: String? = null

    val currentMediaMetadata = MutableStateFlow<io.github.imaxray.arc.models.MediaMetadata?>(null)
    private val currentSong =
        currentMediaMetadata
            .flatMapLatest { mediaMetadata ->
                database.song(mediaMetadata?.id)
            }.stateIn(scope, SharingStarted.Lazily, null)
    private val currentFormat =
        currentMediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    lateinit var playerVolume: MutableStateFlow<Float>
    val isMuted = MutableStateFlow(false)
    private val sleepTimerVolumeMultiplier = MutableStateFlow(1f)
    private val audioFocusVolumeMultiplier = MutableStateFlow(1f)

    fun toggleMute() {
        val newMutedState = !isMuted.value
        isMuted.value = newMutedState
        applyEffectiveVolume()
    }

    fun setMuted(muted: Boolean) {
        isMuted.value = muted
        applyEffectiveVolume()
    }

    private fun calculateEffectiveVolume(
        volume: Float = playerVolume.value,
        muted: Boolean = isMuted.value,
        sleepTimerMultiplier: Float = sleepTimerVolumeMultiplier.value,
        focusMultiplier: Float = audioFocusVolumeMultiplier.value,
    ): Float {
        if (muted) return 0f
        return (volume * sleepTimerMultiplier * focusMultiplier).coerceIn(0f, 1f)
    }

    private fun applyEffectiveVolume() {
        if (!::playerVolume.isInitialized) return
        val effective = calculateEffectiveVolume()
        abLoops.setVolume(effective)
        if (!::player.isInitialized || crossfade.isCrossfading) return
        player.volume = effective
    }

    var sleepTimer: SleepTimer? = null

    @Inject
    @PlayerCache
    lateinit var playerCache: Cache

    @Inject
    @DownloadCache
    lateinit var downloadCache: Cache

    lateinit var player: ExoPlayer
        private set
    private val crossfade by lazy { CrossfadeController(scope, CrossfadeHost()) }
    private val errors by lazy {
        PlaybackErrorHandler(scope, songUrlCache, playerCache, waitingForNetworkConnection, isNetworkConnected, ErrorHost())
    }
    private val addonStreams by lazy { AddonStreams(this, database) }
    private val mediaFactories by lazy {
        PlaybackMediaFactories(
            this, database, downloadCache, playerCache, songUrlCache,
            bypassCacheForQualityChange, loudnessByMediaId, currentStreamClient, addonStreams, MediaFactoriesHost(),
        )
    }
    private var taskCleared = false
    @Volatile
    private var lastSavedPlayerState: PersistPlayerState? = null
    private var mediaSession: MediaLibrarySession? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private val playerInitialized = MutableStateFlow(false)
    val isPlayerReady: kotlinx.coroutines.flow.StateFlow<Boolean> = playerInitialized.asStateFlow()

    // Single batch-read of all DataStore preferences needed during onCreate().
    // Populated once at the very top of onCreate() to replace 15+ individual
    // runBlocking reads that were each blocking the main thread.
    @Volatile
    private var startupPrefs: Preferences? = null

    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow = _playerFlow.asStateFlow()

    private val playerSilenceProcessors = HashMap<Player, SilenceDetectorAudioProcessor>()

    private val instantSilenceSkipEnabled = MutableStateFlow(false)

    private var isAudioEffectSessionOpened = false
    private var openedAudioEffectSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private val historyReporters = HashMap<Player, YouTubeHistoryReporter>()
    private val playerNormalizationProcessors = HashMap<Player, VolumeNormalizationAudioProcessor>()
    private val playerEqualizerProcessors = HashMap<Player, CustomEqualizerAudioProcessor>()

    @Volatile
    private var normalizationEnabledCached: Boolean = false

    @Volatile
    private var loudnessLevelCached: LoudnessLevel = LoudnessLevel.BALANCED

    // (loudnessDb, perceptualLoudnessDb) per song, filled by the stream resolvers before the song's audio is decoded
    private val loudnessByMediaId = android.util.LruCache<String, Pair<Double?, Double?>>(256)

    @Volatile private var isScreenOff = false
    private val discord by lazy { DiscordPresence(this, scope, database) { player } }


    @Volatile
    private var latestMediaNotification: Notification? = null

    private var scrobbleManager: ScrobbleManager? = null

    val automixItems = MutableStateFlow<List<MediaItem>>(emptyList())

    // Tracks the original queue size to distinguish original items from auto-added ones
    private var originalQueueSize: Int = 0

    private var silenceSkipJob: Job? = null

    @Volatile
    private var historyPaused = true
    private var historyDurationMs = 30_000L

    // Cached preferences to avoid runBlocking DataStore reads in hot paths
    @Volatile
    private var cachedHideExplicit = false
    @Volatile
    private var cachedHideVideoSongs = false
    @Volatile
    private var cachedShufflePlaylistFirst = false
    @Volatile
    private var cachedPersistShuffleAcrossQueues = false
    @Volatile
    private var cachedAutoLoadMore = true
    @Volatile
    private var cachedResumeOnBluetoothConnect = true
    @Volatile
    private var cachedSimilarContent = true
    @Volatile
    private var cachedPreventDuplicateTracksInQueue = false
    @Volatile
    private var cachedRepeatOnePersists = true
    @Volatile
    private var cachedPauseOnMute = true
    @Volatile
    private var cachedStopMusicOnTaskClear = true
    @Volatile
    private var cachedAutoSkipNextOnError = false
    @Volatile
    private var isMainPlayerBuffering = false
    private val isPlayingFlow = MutableStateFlow(false)
    private val diskWriteLock = Any()

    // URL cache for stream URLs - class-level so it can be invalidated on errors
    private val songUrlCache = StreamUrlCache()

    // Tracks mediaIds for which a recoverSong() coroutine is currently in flight.
    //
    // resolveDataSpec() (createDataSourceFactory()) calls recoverSong() on every
    // dataSpec/chunk resolution, not just once per song. For a song cached a long
    // time ago the cache index can be fragmented into many small CacheSpans
    // (interrupted downloads, LeastRecentlyUsedCacheEvictor reclaiming arbitrary
    // spans), so a single playback can re-resolve dozens or hundreds of times in a
    // very short window. Without this guard, every single resolve would launch its
    // own coroutine doing a Room read + a hop to Dispatchers.Main + a Room
    // transaction — all redundant, since they all converge on the same mediaId and
    // mostly no-op. If those launches outpace how fast they can drain (e.g. the
    // Main thread is busy with playback/UI work), dozens of them pile up in memory
    // at once, which is enough to blow past this app's heap limit on low-RAM
    // devices and surface as an OutOfMemoryError that looks like a leak.
    //
    // This set makes recoverSong() effectively a no-op while a call for the same
    // mediaId is already running, so at most one is ever in flight per song.
    private val recoveringSongs = Collections.synchronizedSet(mutableSetOf<String>())

    // Flag to bypass cache when quality changes - forces fresh stream fetch
    private val bypassCacheForQualityChange: MutableSet<String> =
        java.util.concurrent.ConcurrentHashMap.newKeySet()

    var castConnectionHandler: CastConnectionHandler? = null
        private set

    private val screenStateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        isScreenOff = true
                        widgetUpdates.stopProgress()
                        discord.onScreenOff()
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        isScreenOff = false
                        if (::player.isInitialized && player.isPlaying) {
                            widgetUpdates.startProgress(isScreenOff)
                        }
                        discord.onScreenOn()
                    }

                    AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                        if (abLoops.isReverseLoopPlaying.value) {
                            abLoops.setReverseLoopPaused(true)
                        }
                    }
                }
            }
        }

    private val audioDeviceCallback =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                super.onAudioDevicesAdded(addedDevices)
                val hasBluetooth =
                    addedDevices?.any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    } == true

                if (hasBluetooth) {
                    if (cachedResumeOnBluetoothConnect) {
                        if (player.playbackState == Player.STATE_READY && !player.isPlaying) {
                            player.play()
                        }
                    }
                }
                if (::player.isInitialized) updateUsbBitPerfectRouting()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                super.onAudioDevicesRemoved(removedDevices)
                if (::player.isInitialized) updateUsbBitPerfectRouting()
            }
        }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        shutdownDeferred = kotlinx.coroutines.CompletableDeferred<Unit>()

        setListener(
            object : MediaSessionService.Listener {
                override fun onForegroundServiceStartNotAllowedException() {
                    handleForegroundServiceStartNotAllowed(null)
                }
            },
        )

        playerInitialized.value = false

        // Call startForeground() as early as possible to satisfy the
        // 5-second timeout imposed by Context.startForegroundService().
        // On some OEMs (e.g. MIUI), even a DataStore read can be slow
        // enough to miss the window, so we promote before any I/O.
        ensureForegroundChannelExists()
        // Refused when the system binds this service in the background (Android 17, media resume
        // after a reboot). Setup must still finish: the app reuses this instance for playback.
        ensureStartedAsForegroundOrStop()

        // Read ALL startup preferences in one shot so that subsequent code
        // never calls dataStore.get() (which does runBlocking internally).
        // This consolidates ~15 main-thread-blocking DataStore reads into 1.
        startupPrefs = runBlocking(Dispatchers.IO) { dataStore.data.first() }
        startupPrefs!!.let { prefs ->
            historyPaused = prefs[PauseListenHistoryKey] ?: false
            historyDurationMs = ((prefs[HistoryDuration] ?: 30f) * 1000).toLong()
            cachedHideExplicit = prefs[HideExplicitKey] ?: false
            cachedHideVideoSongs = prefs[HideVideoSongsKey] ?: false
            cachedShufflePlaylistFirst = prefs[ShufflePlaylistFirstKey] ?: false
            cachedPersistShuffleAcrossQueues = prefs[PersistentShuffleAcrossQueuesKey] ?: false
            cachedAutoLoadMore = prefs[AutoLoadMoreKey] ?: true
            cachedResumeOnBluetoothConnect = prefs[ResumeOnBluetoothConnectKey] ?: true
            cachedSimilarContent = prefs[SimilarContent] ?: true
            cachedPreventDuplicateTracksInQueue = prefs[PreventDuplicateTracksInQueueKey] ?: false
            cachedRepeatOnePersists = prefs[ArcRepeatOnePersistsKey] ?: true
            cachedPauseOnMute = prefs[PauseOnMute] ?: true
            cachedStopMusicOnTaskClear = prefs[StopMusicOnTaskClearKey] ?: true
            cachedAutoSkipNextOnError = prefs[AutoSkipNextOnErrorKey] ?: false
        }

        seedLoudnessCacheFromPrefs()

        val defaultMediaNotificationProvider =
            DefaultMediaNotificationProvider(
                this,
                { NOTIFICATION_ID },
                CHANNEL_ID,
                R.string.music_player,
            ).apply {
                setSmallIcon(R.drawable.small_icon)
            }

        setMediaNotificationProvider(
            object : MediaNotification.Provider {
                override fun createNotification(
                    mediaSession: MediaSession,
                    mediaButtonPreferences: ImmutableList<CommandButton>,
                    actionFactory: MediaNotification.ActionFactory,
                    onNotificationChangedCallback: MediaNotification.Provider.Callback,
                ): MediaNotification {
                    val trackingCallback =
                        MediaNotification.Provider.Callback { notification ->
                            if (taskCleared) return@Callback
                            latestMediaNotification = notification.notification
                            onNotificationChangedCallback.onNotificationChanged(notification)
                        }

                    return defaultMediaNotificationProvider
                        .createNotification(
                            mediaSession,
                            mediaButtonPreferences,
                            actionFactory,
                            trackingCallback,
                        ).also { mediaNotification ->
                            latestMediaNotification = mediaNotification.notification
                        }
                }

                override fun handleCustomCommand(
                    session: MediaSession,
                    action: String,
                    extras: Bundle,
                ): Boolean = defaultMediaNotificationProvider.handleCustomCommand(session, action, extras)

                override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
                    defaultMediaNotificationProvider.notificationChannelInfo
            },
        )
        player = createExoPlayer(prefs = startupPrefs!!)
        _playerFlow.value = player
        player.addListener(this@MusicService)
        sleepTimer =
            SleepTimer(
                scope = scope,
                player = player,
                onVolumeMultiplierChanged = { multiplier ->
                    sleepTimerVolumeMultiplier.value = multiplier
                },
                onPauseRequested = {
                    abLoops.setReverseLoopPaused(true)
                },
            )
        player.addListener(sleepTimer!!)

        playerInitialized.value = true
        Timber.tag(TAG).d("Player successfully initialized")

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        setupAudioFocusRequest()

        mediaLibrarySessionCallback.apply {
            service = this@MusicService
            toggleLike = ::toggleLike
            toggleStartRadio = ::toggleStartRadio
            toggleLibrary = ::toggleLibrary
            addToTargetPlaylist = ::addToTargetPlaylist
        }
        mediaSession =
            MediaLibrarySession
                .Builder(this, player, mediaLibrarySessionCallback)
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).setBitmapLoader(CoilBitmapLoader(this, scope))
                .build()
        player.repeatMode = startupPrefs!![RepeatModeKey] ?: REPEAT_MODE_OFF

        player.shuffleModeEnabled = startupPrefs!![ShuffleModeKey] ?: false

        // Keep a connected controller so that notification works
        val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
        controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture?.addListener({
            try {
                controllerFuture?.get()
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to initialize MediaController")
                controllerFuture = null
                stopSelf()
            }
        }, MoreExecutors.directExecutor())

        connectivityManager = getSystemService()!!
        connectivityObserver = NetworkConnectivityObserver(this)

        isScreenOff = getSystemService<PowerManager>()?.isInteractive == false
        val screenStateFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            }
        registerReceiver(screenStateReceiver, screenStateFilter)

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)

        audioQuality = startupPrefs!![AudioQualityKey]?.let { value ->
            if (value == "VERY_HIGH") io.github.imaxray.arc.constants.AudioQuality.HIGH
            else io.github.imaxray.arc.constants.AudioQuality.entries.find { it.name == value }
        } ?: io.github.imaxray.arc.constants.AudioQuality.AUTO
        playerVolume = MutableStateFlow((startupPrefs!![PlayerVolumeKey] ?: 1f).coerceIn(0f, 1f))

        initializeCast(startupPrefs!![io.github.imaxray.arc.constants.EnableGoogleCastKey] ?: true)

        // Collecting this flow activates the internal map that updates lyricsProviders in LyricsHelper
        lyricsHelper.preferred.collectLatest(scope) {}

        scope.launch {
            dislikedSongs(this@MusicService).collect {
                dislikedSongIds = it
                skipIfDisliked()
            }
        }

        scope.launch {
            eqProfileRepository.activeProfile.collect { profile ->
                // Holding play to try presets already applied this one live.
                if (equalizerService.isApplied(profile)) return@collect
                if (profile != null) {
                    val result = equalizerService.applyProfile(profile)
                    if (result.isSuccess && player.playbackState == Player.STATE_READY && player.isPlaying) {
                        // Instant update: flush buffers and seek slightly to re-process audio
                        player.seekTo(player.currentPosition)
                    }
                } else {
                    equalizerService.disable()
                    if (player.playbackState == Player.STATE_READY && player.isPlaying) {
                        player.seekTo(player.currentPosition)
                    }
                }
            }
        }

        scope.launch {
            var wasConnected: Boolean? = null
            connectivityObserver.networkStatus.collect { isConnected ->
                isNetworkConnected.value = isConnected
                if (isConnected && wasConnected == false) {
                    // Drop IP/session-bound stream URLs after network handoff while keeping disk audio cache.
                    songUrlCache.clear()
                }
                if (isConnected && (waitingForNetworkConnection.value || (::player.isInitialized && player.playerError != null))) {
                    errors.triggerRetry()
                }
                wasConnected = isConnected
                discord.onNetwork(isConnected)
            }
        }

        scope.launch {
            dataStore.data
                .map { prefs ->
                    prefs[AudioQualityMobileKey]?.let { value -> io.github.imaxray.arc.constants.AudioQuality.entries.find { it.name == value } }
                        ?: io.github.imaxray.arc.constants.AudioQuality.LOW
                }.distinctUntilChanged()
                .collect { mobileAudioQuality = it }
        }

        var isFirstQualityEmit = true
        scope.launch {
            dataStore.data
                .map {
                    it[AudioQualityKey]?.let { value ->
                        if (value == "VERY_HIGH") io.github.imaxray.arc.constants.AudioQuality.HIGH
                        else io.github.imaxray.arc.constants.AudioQuality.entries.find { it.name == value }
                    } ?: io.github.imaxray.arc.constants.AudioQuality.AUTO
                }.distinctUntilChanged()
                .collect { newQuality ->
                    val oldQuality = audioQuality
                    audioQuality = newQuality

                    if (isFirstQualityEmit) {
                        isFirstQualityEmit = false
                        Timber.tag(TAG).i("QUALITY INIT: $newQuality")
                        return@collect
                    }

                    Timber.tag(TAG).i("QUALITY CHANGED: $oldQuality -> $newQuality")

                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    // Own files and downloads don't come from YouTube, so there is no other quality to fetch.
                    if (!io.github.imaxray.arc.arc.isYouTubeSong(mediaId)) return@collect
                    if (withContext(Dispatchers.IO) { downloadCache.getCachedSpans(mediaId).isNotEmpty() }) return@collect
                    if (player.currentMediaItem?.mediaId != mediaId) return@collect
                    val currentPosition = player.currentPosition
                    val wasPlaying = player.isPlaying
                    val currentIndex = player.currentMediaItemIndex

                    Timber.tag(TAG).i("RELOADING STREAM: $mediaId at position ${currentPosition}ms")

                    songUrlCache.invalidate(mediaId)

                    // Clear caches before re-preparing to prevent format parsing errors
                    withContext(Dispatchers.IO) {
                        try {
                            playerCache.removeResource(mediaId)
                            Timber.tag(TAG).d("Cleared player cache for $mediaId")
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Failed to clear cache for $mediaId")
                        }
                    }

                    // Set bypass flag so resolver skips cache checks
                    bypassCacheForQualityChange.add(mediaId)
                    Timber.tag(TAG).d("Set bypass cache flag for $mediaId")

                    player.stop()
                    player.seekTo(currentIndex, currentPosition)
                    player.prepare()
                    if (wasPlaying) {
                        player.play()
                    }
                }
        }

        combine(
            playerVolume,
            isMuted,
            sleepTimerVolumeMultiplier,
            audioFocusVolumeMultiplier,
        ) { volume, muted, timerMultiplier, focusMultiplier ->
            calculateEffectiveVolume(
                volume = volume,
                muted = muted,
                sleepTimerMultiplier = timerMultiplier,
                focusMultiplier = focusMultiplier,
            )
        }.collectLatest(scope) {
            abLoops.setVolume(it)
            if (!crossfade.isCrossfading) {
                player.volume = it
            }
        }

        playerVolume.debounce(1000).collect(scope) { volume ->
            safeDataStoreEdit { settings ->
                settings[PlayerVolumeKey] = volume
            }
        }

        // Home's Continue tile picks up the last song that played at all; history only gets songs heard 30 s or more
        currentMediaMetadata.distinctUntilChangedBy { it?.id }.collect(scope) { meta ->
            val id = meta?.id ?: return@collect
            if (!(dataStore.data.first()[PauseListenHistoryKey] ?: false)) safeDataStoreEdit { it[ArcLastPlayedKey] = id }
        }

        currentSong.debounce(1000).collect(scope) { song ->
            updateNotification()
        }

        // The player's own metadata is there the moment a track starts, unlike its database row.
        currentMediaMetadata.collect(scope) { widgetUpdates.update() }
        currentSong.map { it?.song?.liked }.distinctUntilChanged().collect(scope) { widgetUpdates.update() }
        abLoops.isReverseLoopPlaying.collect(scope) { widgetUpdates.update() }

        combine(
            currentMediaMetadata.distinctUntilChangedBy { it?.id },
            dataStore.data.map { it[ShowLyricsKey] ?: false }.distinctUntilChanged(),
            connectivityObserver.networkStatus,
        ) { mediaMetadata, showLyrics, online ->
            mediaMetadata.takeIf { showLyrics && online }
        }.collectLatest(scope) { mediaMetadata ->
            if (mediaMetadata != null && database
                    .lyrics(mediaMetadata.id)
                    .first() == null
            ) {
                val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
                if (lyricsWithProvider.offline) return@collectLatest
                database.query {
                    upsert(
                        LyricsEntity(
                            id = mediaMetadata.id,
                            lyrics = lyricsWithProvider.lyrics,
                            provider = lyricsWithProvider.provider,
                        ),
                    )
                }
            }
        }

        dataStore.data
            .map { (it[SkipSilenceKey] ?: false) to (it[SkipSilenceInstantKey] ?: false) }
            .distinctUntilChanged()
            .collectLatest(scope) { (skipSilence, instantSkip) ->
                player.skipSilenceEnabled = skipSilence
                crossfade.secondaryPlayer?.skipSilenceEnabled = skipSilence

                val enableInstant = skipSilence && instantSkip
                instantSilenceSkipEnabled.value = enableInstant

                playerSilenceProcessors.values.forEach { processor ->
                    processor.instantModeEnabled = enableInstant
                    if (!enableInstant) {
                        processor.resetTracking()
                    }
                }

                if (!enableInstant) {
                    silenceSkipJob?.cancel()
                }
            }

        combine(
            currentFormat,
            dataStore.data
                .map { it[AudioNormalizationKey] ?: true }
                .distinctUntilChanged(),
            dataStore.data
                .map { prefs -> prefs[LoudnessLevelKey].toEnum(LoudnessLevel.BALANCED) }
                .distinctUntilChanged(),
        ) { format, normalizeAudio, loudnessLevel ->
            Triple(format, normalizeAudio, loudnessLevel)
        }.collectLatest(scope) { (_, normalizeAudio, loudnessLevel) ->
            normalizationEnabledCached = normalizeAudio
            loudnessLevelCached = loudnessLevel
            setupAudioNormalization()
        }

        dataStore.data
            .map { (it[PauseListenHistoryKey] ?: false) to ((it[HistoryDuration] ?: 30f) * 1000).toLong() }
            .distinctUntilChanged()
            .collectLatest(scope) { (paused, durationMs) ->
                historyPaused = paused
                historyDurationMs = durationMs
                historyReporters.values.forEach { it.refresh() }
            }

        discord.start()

        dataStore.data
            .map { it[EnableLastFMScrobblingKey] ?: false }
            .debounce(300)
            .distinctUntilChanged()
            .collect(scope) { enabled ->
                if (enabled && scrobbleManager == null) {
                    val delayPercent = dataStore.data.first()[ScrobbleDelayPercentKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT
                    val minSongDuration =
                        dataStore.data.first()[ScrobbleMinSongDurationKey] ?: LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION
                    val delaySeconds = dataStore.data.first()[ScrobbleDelaySecondsKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS
                    scrobbleManager =
                        ScrobbleManager(
                            scope,
                            minSongDuration = minSongDuration,
                            scrobbleDelayPercent = delayPercent,
                            scrobbleDelaySeconds = delaySeconds,
                        )
                    scrobbleManager?.useNowPlaying = dataStore.data.first()[LastFMUseNowPlaying] ?: false
                } else if (!enabled && scrobbleManager != null) {
                    scrobbleManager?.destroy()
                    scrobbleManager = null
                }
            }

        dataStore.data
            .map { it[LastFMUseNowPlaying] ?: false }
            .distinctUntilChanged()
            .collectLatest(scope) {
                scrobbleManager?.useNowPlaying = it
            }

        dataStore.data
            .map { prefs ->
                Triple(
                    prefs[ScrobbleDelayPercentKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT,
                    prefs[ScrobbleMinSongDurationKey] ?: LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION,
                    prefs[ScrobbleDelaySecondsKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS,
                )
            }.distinctUntilChanged()
            .collect(scope) { (delayPercent, minSongDuration, delaySeconds) ->
                scrobbleManager?.let {
                    it.scrobbleDelayPercent = delayPercent
                    it.minSongDuration = minSongDuration
                    it.scrobbleDelaySeconds = delaySeconds
                }
            }

        scope.launch(Dispatchers.IO) { AlbumCrossfade.ensureLoaded(this@MusicService) }
        combine(
            dataStore.data.map { prefs ->
                Triple(
                    prefs[CrossfadeEnabledKey] ?: false,
                    prefs[CrossfadeDurationKey] ?: 5f,
                    prefs[CrossfadeKeepAlbumsGaplessKey] ?: true,
                )
            },
            AlbumCrossfade.overrides,
            listenTogetherManager.roomState,
        ) { (enabled, duration, gapless), overrides, roomState ->
            Triple(enabled && roomState == null, duration, gapless) to (if (roomState == null) overrides else emptyMap())
        }.distinctUntilChanged()
            .collect(scope) { (triple, overrides) ->
                val (enabled, duration, gapless) = triple
                crossfadeEnabled = enabled
                crossfadeDuration = duration * 1000f // Convert to ms
                crossfadeGapless = gapless
                albumCrossfadeOverrides = overrides
                if (::player.isInitialized && player.playbackState == Player.STATE_READY) {
                    crossfade.schedule()
                }
            }

        scope.launch {
            dataStore.data.map { it[ArcUsbBitPerfectKey] ?: false }.distinctUntilChanged().collect { enabled ->
                usbBitPerfectEnabled = enabled
                if (::player.isInitialized) updateUsbBitPerfectRouting()
            }
        }

        scope.launch {
            dataStore.data.map { it[ArcSkipOfftopicKey] ?: true }.distinctUntilChanged().collect {
                skipOfftopic = it
                armOfftopicSkips()
            }
        }

        // Observe and cache common preferences to avoid runBlocking reads in playback callbacks
        scope.launch {
            dataStore.data.collect { prefs ->
                cachedHideExplicit = prefs[HideExplicitKey] ?: false
                cachedHideVideoSongs = prefs[HideVideoSongsKey] ?: false
                io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly =
                    prefs[io.github.imaxray.arc.arc.ArcRadioSongsOnlyKey] ?: true
                cachedShufflePlaylistFirst = prefs[ShufflePlaylistFirstKey] ?: false
                cachedPersistShuffleAcrossQueues = prefs[PersistentShuffleAcrossQueuesKey] ?: false
                cachedAutoLoadMore = prefs[AutoLoadMoreKey] ?: true
                cachedResumeOnBluetoothConnect = prefs[ResumeOnBluetoothConnectKey] ?: true
                cachedSimilarContent = prefs[SimilarContent] ?: true
                cachedPreventDuplicateTracksInQueue = prefs[PreventDuplicateTracksInQueueKey] ?: false
                cachedRepeatOnePersists = prefs[ArcRepeatOnePersistsKey] ?: true
                cachedPauseOnMute = prefs[PauseOnMute] ?: true
                cachedStopMusicOnTaskClear = prefs[StopMusicOnTaskClearKey] ?: true
                cachedAutoSkipNextOnError = prefs[AutoSkipNextOnErrorKey] ?: false
            }
        }

        scope.launch {
            val restored =
                withContext(Dispatchers.IO) {
                    val queueFile = filesDir.resolve(PERSISTENT_QUEUE_FILE)
                    val queue =
                        if (queueFile.exists()) {
                            runCatching {
                                queueFile.inputStream().use { fis ->
                                    SavedQueueInputStream(fis).use { oos ->
                                        oos.readObject() as PersistQueue
                                    }
                                }
                            }.onFailure { error ->
                                Timber.tag(TAG).w(error, "Failed to read persisted queue, clearing data")
                                clearPersistedQueueFiles()
                            }.getOrNull()
                        } else {
                            null
                        }

                    val automixFile = filesDir.resolve(PERSISTENT_AUTOMIX_FILE)
                    val automix =
                        if (automixFile.exists()) {
                            runCatching {
                                automixFile.inputStream().use { fis ->
                                    SavedQueueInputStream(fis).use { oos ->
                                        oos.readObject() as PersistQueue
                                    }
                                }
                            }.onFailure { error ->
                                Timber.tag(TAG).w(error, "Failed to read automix queue, clearing data")
                                clearPersistedQueueFiles()
                            }.getOrNull()
                        } else {
                            null
                        }

                    val playerStateFile = filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)
                    val playerState =
                        if (playerStateFile.exists()) {
                            runCatching {
                                playerStateFile.inputStream().use { fis ->
                                    SavedQueueInputStream(fis).use { oos ->
                                        oos.readObject() as PersistPlayerState
                                    }
                                }
                            }.onFailure { error ->
                                Timber.tag(TAG).w(error, "Failed to read player state, clearing data")
                                clearPersistedQueueFiles()
                            }.getOrNull()
                        } else {
                            null
                        }
                    Triple(queue, automix, playerState)
                }

            val (queue, automix, playerState) = restored
            if (automix != null) {
                runCatching {
                    automixItems.value = automix.items.map { it.toMediaItem() }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to restore automix queue, clearing data")
                    clearPersistedQueueFiles()
                }
            }

            var restoredQueue: Queue? = null
            var restoredIndex = C.INDEX_UNSET
            if (queue != null) {
                val savedQueue =
                    runCatching { queue.toQueue() }
                        .onFailure { error ->
                            Timber.tag(TAG).w(error, "Failed to restore persisted queue, clearing data")
                            clearPersistedQueueFiles()
                        }.getOrNull()
                if (savedQueue != null) {
                    playerInitialized.first { it }
                    if (isActive && player.mediaItemCount == 0) {
                        playQueue(
                            queue = savedQueue,
                            // A play tap may already have come in while the queue was loading.
                            playWhenReady = player.playWhenReady,
                            restoringQueue = true,
                        )
                        restoredQueue = savedQueue
                        restoredIndex = player.currentMediaItemIndex
                    }
                }
            }

            if (playerState != null) {
                playerInitialized.first { it }
                if (queue != null) {
                    delay(1000) // Wait for async queue load if not yet populated
                }
                if (isActive) {
                    // Don't restore repeat/shuffle from playerState as they are already set from DataStore (source of truth)
                    playerVolume.value = playerState.volume

                    // Something else may have been picked, or the song skipped, while this waited.
                    val untouched = restoredQueue != null && currentQueue === restoredQueue && player.currentMediaItemIndex == restoredIndex
                    if (untouched && playerState.currentMediaItemIndex < player.mediaItemCount) {
                        player.seekTo(playerState.currentMediaItemIndex, playerState.currentPosition)
                    }
                }
            }
        }

        // Save queue and player state periodically only while actively playing (pause/timeline/destroy also save).
        isPlayingFlow.collectLatest(scope) { playing ->
            if (!playing) return@collectLatest
            var ticks = 0
            while (coroutineContext.isActive) {
                delay(15.seconds)
                ticks++
                savePlayerStateToDisk()
                val currentMetadata = player.currentMediaItem?.metadata
                if (currentMetadata?.isEpisode == true && player.isPlaying && player.currentPosition > 0) {
                    previousEpisodePosition = player.currentPosition
                    saveEpisodePosition(currentMetadata.id, player.currentPosition)
                }
                if (ticks % 4 == 0) {
                    saveQueueToDisk()
                }
            }
        }
    }

    private fun createExoPlayer(
        prefs: Preferences? = null,
        preloadNext: Boolean = true,
    ): ExoPlayer {
        val normalizationProcessor = VolumeNormalizationAudioProcessor()
        val eqProcessor = CustomEqualizerAudioProcessor()

        val silenceProcessor = SilenceDetectorAudioProcessor { handleLongSilenceDetected() }
        val vinylTap = VinylTapProcessor()

        // Without prefs this is the crossfade player: copy the live settings from the main player.
        silenceProcessor.instantModeEnabled =
            if (prefs != null) (prefs[SkipSilenceKey] ?: false) && (prefs[SkipSilenceInstantKey] ?: false)
            else instantSilenceSkipEnabled.value

        val player =
            ExoPlayer
                .Builder(this)
                .setMediaSourceFactory(mediaFactories.createMediaSourceFactory())
                .setRenderersFactory(mediaFactories.createRenderersFactory(normalizationProcessor, eqProcessor, silenceProcessor, vinylTap))
                .setLoadControl(
                    // Start once 250 ms is buffered. Loading runs in bursts: up to 4 min ahead (the song and the start of
                    // the next), then nothing until 50 s are left, so the radio can sleep in between.
                    DefaultLoadControl
                        .Builder()
                        .setBufferDurationsMs(50_000, 240_000, 250, 2_000)
                        // Keep the last 30 s, so letting go of a backward scratch doesn't reload from the network.
                        .setBackBuffer(30_000, true)
                        .build(),
                )
                // media3 calls a stream that sends no audio for 10 s a fatal TIMEOUT. A stalled read gets the
                // network's own 15 s timeout and a retry on a fresh connection first.
                .setStuckPlayingDetectionTimeoutMs(30_000)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    false,
                ).setSeekBackIncrementMs(5000)
                .setSeekForwardIncrementMs(5000)
                .setDeviceVolumeControlEnabled(true)
                .build()
        if (preloadNext) {
            // Pre-prepare and buffer 5 s of the next playlist item inside ExoPlayer so Next skips are near-instant.
            player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(NEXT_ITEM_PRELOAD_US))
        }
        vinylTap.isCurrentPlayer = { ::player.isInitialized && this.player === player }

        playerNormalizationProcessors[player] = normalizationProcessor
        playerSilenceProcessors[player] = silenceProcessor
        playerEqualizerProcessors[player] = eqProcessor
        equalizerService.addAudioProcessor(eqProcessor)

        player.skipSilenceEnabled = prefs?.let { it[SkipSilenceKey] ?: false } ?: this.player.skipSilenceEnabled
        val historyReporter = YouTubeHistoryReporter(
            player = player,
            // Media3 posts final stats after release, including after the service scope is cancelled.
            scope = CoroutineScope(applicationScope.coroutineContext + Dispatchers.Main),
            thresholdMs = { historyDurationMs },
            isEnabled = { !historyPaused && !YouTube.cookie.isNullOrBlank() },
            createReport = report@{ videoId ->
                if (io.github.imaxray.arc.arc.isOwnFile(videoId)) return@report suspend { true }
                val account = Triple(YouTube.cookie, YouTube.dataSyncId, YouTube.authUser)
                val nonce = com.metrolist.innertubex.extraction.generateClientPlaybackNonce()
                suspend {
                    withContext(Dispatchers.IO) {
                        YouTube.registerPlayback(videoId, nonce) {
                            !historyPaused &&
                                account == Triple(YouTube.cookie, YouTube.dataSyncId, YouTube.authUser)
                        }.onFailure { reportException(it) }
                            .getOrDefault(false)
                    }
                }
            },
            onStatsReady = this@MusicService,
        )
        historyReporters[player] = historyReporter
        // Media3's stats tracker can trip over its own event order when the playing item is swapped; a lost
        // stat must not take the app down.
        val stats = historyReporter.statsListener
        player.addAnalyticsListener(
            object : androidx.media3.exoplayer.analytics.AnalyticsListener by stats {
                override fun onEvents(player: Player, events: androidx.media3.exoplayer.analytics.AnalyticsListener.Events) {
                    try {
                        stats.onEvents(player, events)
                    } catch (error: IllegalArgumentException) {
                        Timber.tag(TAG).w(error, "playback stats skipped")
                    }
                }
            },
        )
        player.addAnalyticsListener(historyReporter.listener)

        // Cleanup handled manually in onDestroy/release
        return player
    }

    private fun setupAudioFocusRequest() {
        audioFocusRequest =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    android.media.AudioAttributes
                        .Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                ).setOnAudioFocusChangeListener { focusChange ->
                    handleAudioFocusChange(focusChange)
                }.setAcceptsDelayedFocusGain(true)
                .build()
    }

    private fun handleAudioFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            -> {
                hasAudioFocus = true
                audioFocusVolumeMultiplier.value = 1f

                val shouldResumeMain = wasPlayingBeforeAudioFocusLoss && !player.isPlaying
                val shouldResumeReverse =
                    wasReverseLoopPlayingBeforeAudioFocusLoss &&
                        abLoops.isReverseLoopRunning() &&
                        !abLoops.isReverseLoopPlaying.value
                if ((shouldResumeMain || shouldResumeReverse) && !reentrantFocusGain) {
                    reentrantFocusGain = true
                    scope.launch {
                        delay(300)
                        if (hasAudioFocus) {
                            if (wasReverseLoopPlayingBeforeAudioFocusLoss &&
                                abLoops.isReverseLoopRunning() &&
                                !abLoops.isReverseLoopPlaying.value
                            ) {
                                abLoops.setReverseLoopPaused(false)
                                wasReverseLoopPlayingBeforeAudioFocusLoss = false
                            } else if (wasPlayingBeforeAudioFocusLoss && !player.isPlaying) {
                                if (castConnectionHandler?.isCasting?.value != true) {
                                    player.play()
                                }
                                wasPlayingBeforeAudioFocusLoss = false
                            }
                        }
                        reentrantFocusGain = false
                    }
                }

                applyEffectiveVolume()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                audioFocusVolumeMultiplier.value = 1f
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                wasReverseLoopPlayingBeforeAudioFocusLoss = false
                if (player.isPlaying) {
                    player.pause()
                }
                if (abLoops.isReverseLoopPlaying.value) {
                    abLoops.setReverseLoopPaused(true)
                }
                abandonAudioFocus()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                audioFocusVolumeMultiplier.value = 1f
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                wasReverseLoopPlayingBeforeAudioFocusLoss = abLoops.isReverseLoopPlaying.value
                if (player.isPlaying) {
                    player.pause()
                }
                if (abLoops.isReverseLoopPlaying.value) {
                    abLoops.setReverseLoopPaused(true)
                }
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasAudioFocus = false
                audioFocusVolumeMultiplier.value = 0.7f
                // Ducking doesn't pause, so there is nothing to resume: a pause from here on is the user's.
                wasPlayingBeforeAudioFocusLoss = false
                wasReverseLoopPlayingBeforeAudioFocusLoss = false
                if (player.isPlaying || abLoops.isReverseLoopPlaying.value) {
                    applyEffectiveVolume()
                }
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> {
                hasAudioFocus = true
                audioFocusVolumeMultiplier.value = 1f
                applyEffectiveVolume()
                lastAudioFocusState = focusChange
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        audioFocusRequest?.let { request ->
            val result = audioManager.requestAudioFocus(request)
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            return hasAudioFocus
        }
        return false
    }

    private fun abandonAudioFocus() {
        if (hasAudioFocus) {
            audioFocusRequest?.let { request ->
                audioManager.abandonAudioFocusRequest(request)
                hasAudioFocus = false
            }
        }
    }

    private fun clearPersistedQueueFiles() {
        runCatching { filesDir.resolve(PERSISTENT_QUEUE_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete() }
        lastSavedPlayerState = null
    }

    private fun updateNotification(isLiked: Boolean? = currentSong.value?.song?.let { if (it.isEpisode) it.inLibrary != null else it.liked }) {
        mediaSession?.setCustomLayout(
            listOf(
                CommandButton
                    .Builder()
                    .setDisplayName(getString(if (player.shuffleModeEnabled) R.string.action_shuffle_off else R.string.action_shuffle_on))
                    .setIconResId(if (player.shuffleModeEnabled) R.drawable.shuffle_on else R.drawable.shuffle)
                    .setSessionCommand(CommandToggleShuffle)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            if (isLiked == true) {
                                R.string.action_remove_like
                            } else {
                                R.string.action_like
                            },
                        ),
                    ).setIconResId(if (isLiked == true) R.drawable.ic_heart else R.drawable.ic_heart_outline)
                    .setSessionCommand(CommandToggleLike)
                    .setEnabled(currentSong.value != null)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            when (player.repeatMode) {
                                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                                else -> throw IllegalStateException()
                            },
                        ),
                    ).setIconResId(
                        when (player.repeatMode) {
                            REPEAT_MODE_OFF -> R.drawable.repeat
                            REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                            REPEAT_MODE_ALL -> R.drawable.repeat_on
                            else -> throw IllegalStateException()
                        },
                    ).setSessionCommand(CommandToggleRepeatMode)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(getString(R.string.start_radio))
                    .setIconResId(R.drawable.radio)
                    .setSessionCommand(CommandToggleStartRadio)
                    .setEnabled(currentSong.value != null)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(getString(R.string.android_auto_target_playlist))
                    .setIconResId(R.drawable.playlist_add)
                    .setSessionCommand(CommandAddToTargetPlaylist)
                    .setEnabled(currentSong.value != null)
                    .build(),
            ),
        )
    }

    /**
     * Registers / refreshes song metadata (title, duration, isVideo, related songs)
     * for [mediaId]. Pure metadata bookkeeping only — does NOT touch [dateDownload].
     *
     * Looks across player, secondaryPlayer and fadingPlayer so metadata is still
     * found correctly while a crossfade swap is in progress.
     *
     * Safe to call frequently (e.g. on every dataSpec resolution) since it no longer
     * has any side effect tied to caching completeness.
     */
    private suspend fun recoverSong(
        mediaId: String,
        playbackData: InnerTubeXPlayer.PlaybackData? = null,
    ) {
        val song = database.song(mediaId).first()
        val mediaMetadata =
            withContext(Dispatchers.Main) {
                player.findNextMediaItemById(mediaId)?.metadata
                    ?: crossfade.secondaryPlayer?.findNextMediaItemById(mediaId)?.metadata
                    ?: crossfade.fadingPlayer?.findNextMediaItemById(mediaId)?.metadata
            }

        if (mediaMetadata == null && song == null) return

        val duration =
            song?.song?.duration?.takeIf { it != -1 }
                ?: mediaMetadata?.duration?.takeIf { it != -1 }
                ?: (
                    playbackData?.videoDetails
                )?.lengthSeconds?.toInt()
                ?: -1

        database.query {
            if (mediaMetadata != null && (song == null || song.orderedArtists.isEmpty())) {
                insert(mediaMetadata.copy(duration = duration))
            }
            if (song != null) {
                var updatedSong = song.song
                if (song.song.duration == -1) {
                    updatedSong = updatedSong.copy(duration = duration)
                }
                if (mediaMetadata != null && song.song.isVideo != mediaMetadata.isVideoSong) {
                    updatedSong = updatedSong.copy(isVideo = mediaMetadata.isVideoSong)
                }
                if (updatedSong != song.song) {
                    update(updatedSong)
                }
            }
        }

        if (!database.hasRelatedSongs(mediaId)) {
            val relatedEndpoint =
                YouTube.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint
                    ?: return
            val relatedPage = YouTube.related(relatedEndpoint).getOrNull() ?: return
            database.query {
                relatedPage.songs
                    .map(SongItem::toMediaMetadata)
                    .onEach(::insert)
                    .map {
                        RelatedSongMap(
                            songId = mediaId,
                            relatedSongId = it.id,
                        )
                    }.forEach(::insert)
            }
        }
    }

    /**
     * Launches [recoverSong] for [mediaId] unless a call for the same mediaId is
     * already in flight, in which case this is a no-op.
     *
     * recoverSong() is called from resolveDataSpec() on every dataSpec/chunk
     * resolution rather than once per song, so without this guard a heavily
     * fragmented (e.g. long-cached) file can fan out dozens of redundant,
     * concurrent recoverSong() coroutines — each doing a Room read, a hop to
     * Dispatchers.Main, and a Room transaction — for work that's already done
     * after the first one completes. Always call this instead of launching
     * recoverSong() directly.
     */
    private fun recoverSongDeduped(
        mediaId: String,
        playbackData: InnerTubeXPlayer.PlaybackData? = null,
    ) {
        if (!recoveringSongs.add(mediaId)) return
        scope.launch(Dispatchers.IO) {
            try {
                recoverSong(mediaId, playbackData)
            } finally {
                recoveringSongs.remove(mediaId)
            }
        }
    }

    /**
     * Marks [mediaId] as belonging to the Cache Playlist by setting [dateDownload],
     * but ONLY if the full file (byte 0 through contentLength) is actually present
     * in playerCache. This must only be called from a genuine "track finished
     * naturally" signal (see onMediaItemTransition's AUTO-reason handling) —
     * never from raw dataSpec/chunk resolution, since the player's background
     * prefetch can finish downloading a short file in seconds, long before the
     * user has actually listened to it (or even if they skipped away early).
     *
     * No-op if already marked downloaded, or if the file's content length is unknown.
     */
    private suspend fun markCachedIfFullyDownloaded(mediaId: String) {
        val song = database.song(mediaId).first() ?: return
        if (song.song.dateDownload != null || song.song.isDownloaded) return
        val contentLength =
            song.format?.contentLength
                ?: ContentMetadata
                    .getContentLength(playerCache.getContentMetadata(mediaId))
                    .takeIf { it > 0L }
                ?: return
        if (!playerCache.isCached(mediaId, 0, contentLength)) {
            delay(1_000)
            if (!playerCache.isCached(mediaId, 0, contentLength)) return
        }
        database.query {
            update(song.song.copy(dateDownload = java.time.LocalDateTime.now()))
        }
    }

    fun playQueue(
        queue: Queue,
        playWhenReady: Boolean = true,
        restoringQueue: Boolean = false,
    ) {
        if (taskCleared) return
        if (!playerInitialized.value) {
            Timber.tag(TAG).w("playQueue called before player initialization, queuing request")
            scope.launch {
                playerInitialized.first { it }
                playQueue(queue, playWhenReady)
            }
            return
        }

        currentQueue = queue
        queueTitle = null
        readAhead.yieldToPlayback()
        // shortcut: a play from Android Auto is put on the page open in the app, if any; give queues a source to fix
        val usageSource = queue.sourceId?.let(Usage::listKey) ?: Usage.page
        if (!cachedPersistShuffleAcrossQueues && !restoringQueue) {
            player.shuffleModeEnabled = false
        }
        originalQueueSize = 0
        if (queue is ListQueue) {
            val initialStatus =
                Queue.Status(queue.title, queue.items, queue.startIndex, queue.position)
                    .filterExplicit(cachedHideExplicit)
                    .filterVideoSongs(cachedHideVideoSongs)
            if (initialStatus.title != null) queueTitle = initialStatus.title
            if (initialStatus.items.isEmpty()) return
            if (!restoringQueue) Usage.played(usageSource, initialStatus.title)
            originalQueueSize = initialStatus.items.size
            player.setMediaItems(
                initialStatus.items,
                if (initialStatus.mediaItemIndex > 0) initialStatus.mediaItemIndex else 0,
                initialStatus.position,
            )
            player.prepare()
            player.playWhenReady = playWhenReady
            if (player.shuffleModeEnabled) {
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, cachedShufflePlaylistFirst)
            }
            return
        }
        if (queue.preloadItem != null) {
            player.setMediaItem(queue.preloadItem!!.toMediaItem())
            player.prepare()
            player.playWhenReady = playWhenReady
        }
        scope.launch(SilentHandler) {
            val initialStatus =
                withContext(Dispatchers.IO) {
                    queue
                        .getInitialStatus()
                        .filterExplicit(cachedHideExplicit)
                        .filterVideoSongs(cachedHideVideoSongs)
                }
            // Another queue was started while this one loaded.
            if (currentQueue !== queue) return@launch
            if (queue.preloadItem != null && player.playbackState == STATE_IDLE) return@launch
            if (initialStatus.title != null) {
                queueTitle = initialStatus.title
            }
            if (initialStatus.items.isEmpty()) return@launch
            if (!restoringQueue) Usage.played(usageSource, initialStatus.title)
            // Track original queue size for shuffle playlist first feature
            originalQueueSize = initialStatus.items.size
            if (queue.preloadItem != null) {
                player.addMediaItems(
                    0,
                    initialStatus.items.subList(0, initialStatus.mediaItemIndex),
                )
                player.addMediaItems(
                    initialStatus.items.subList(
                        initialStatus.mediaItemIndex + 1,
                        initialStatus.items.size,
                    ),
                )
            } else {
                player.setMediaItems(
                    initialStatus.items,
                    if (initialStatus.mediaItemIndex >
                        0
                    ) {
                        initialStatus.mediaItemIndex
                    } else {
                        0
                    },
                    initialStatus.position,
                )
                player.prepare()
                player.playWhenReady = playWhenReady
            }

            if (player.shuffleModeEnabled) {
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, cachedShufflePlaylistFirst)
            }
        }
    }

    fun adoptQueue(queue: Queue, title: String? = null, initialQueueSize: Int = 0) {
        currentQueue = queue
        queueTitle = title
        originalQueueSize = initialQueueSize
    }

    fun startRadioSeamlessly() {
        if (!playerInitialized.value) {
            Timber.tag(TAG).w("startRadioSeamlessly called before player initialization")
            return
        }

        val currentMediaMetadata = player.currentMetadata ?: return

        val currentMediaId = currentMediaMetadata.id
        val previousQueue = currentQueue

        scope.launch(SilentHandler) {
            // Use simple videoId to let YouTube personalize recommendations
            val radioQueue =
                YouTubeQueue(
                    endpoint =
                        WatchEndpoint(
                            videoId = currentMediaId,
                        ),
                )

            try {
                val initialStatus =
                    withContext(Dispatchers.IO) {
                        radioQueue
                            .getInitialStatus()
                            .filterExplicit(dataStore.data.first()[HideExplicitKey] ?: false)
                            .filterVideoSongs(dataStore.data.first()[HideVideoSongsKey] ?: false)
                    }

                if (currentQueue !== previousQueue) return@launch
                val currentIndex = player.currentMediaItemIndex
                if (initialStatus.title != null) {
                    queueTitle = initialStatus.title
                }

                val radioItems =
                    initialStatus.items.filter { item ->
                        item.mediaId != currentMediaId
                    }

                if (radioItems.isNotEmpty()) {
                    val itemCount = player.mediaItemCount

                    if (itemCount > currentIndex + 1) {
                        player.removeMediaItems(currentIndex + 1, itemCount)
                    }

                    player.addMediaItems(currentIndex + 1, radioItems)
                    if (player.shuffleModeEnabled) {
                        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, cachedShufflePlaylistFirst)
                    }
                }

                currentQueue = radioQueue
            } catch (e: Exception) {
                try {
                    val nextResult =
                        withContext(Dispatchers.IO) {
                            YouTube.next(WatchEndpoint(videoId = currentMediaId)).getOrNull()
                        }
                    nextResult?.relatedEndpoint?.let { relatedEndpoint ->
                        val relatedPage =
                            withContext(Dispatchers.IO) {
                                YouTube.related(relatedEndpoint).getOrNull()
                            }
                        relatedPage?.songs?.let { songs ->
                            val radioItems =
                                songs
                                    .filter { it.id != currentMediaId }
                                    .map { it.toMediaItem() }
                                    .filterExplicit(cachedHideExplicit)
                                    .filterVideoSongs(cachedHideVideoSongs || io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly)

                            if (radioItems.isNotEmpty() && currentQueue === previousQueue) {
                                val currentIndex = player.currentMediaItemIndex
                                val itemCount = player.mediaItemCount
                                if (itemCount > currentIndex + 1) {
                                    player.removeMediaItems(currentIndex + 1, itemCount)
                                }
                                player.addMediaItems(currentIndex + 1, radioItems)
                                if (player.shuffleModeEnabled) {
                                    applyShuffleOrder(
                                        player.currentMediaItemIndex,
                                        player.mediaItemCount,
                                        cachedShufflePlaylistFirst,
                                    )
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun getAutomix(playlistId: String) {
        if (cachedSimilarContent &&
            player.repeatMode != REPEAT_MODE_ALL
        ) {
            scope.launch(SilentHandler) {
                try {
                    YouTube
                        .next(WatchEndpoint(playlistId = playlistId))
                        .onSuccess { firstResult ->
                            YouTube
                                .next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
                                .onSuccess { secondResult ->
                                    automixItems.value =
                                        secondResult.items.map { song ->
                                            song.toMediaItem()
                                        }.filterVideoSongs(io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly)
                                }.onFailure {
                                    if (firstResult.items.isNotEmpty()) {
                                        automixItems.value =
                                            firstResult.items.map { song ->
                                                song.toMediaItem()
                                            }.filterVideoSongs(io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly)
                                    }
                                }
                        }.onFailure {
                            val currentSong = player.currentMetadata
                            if (currentSong != null) {
                                // Use simple videoId for better personalized recommendations
                                YouTube
                                    .next(
                                        WatchEndpoint(
                                            videoId = currentSong.id,
                                        ),
                                    ).onSuccess { radioResult ->
                                        val filteredItems =
                                            radioResult.items
                                                .filter { it.id != currentSong.id }
                                                .map { it.toMediaItem() }
                                                .filterVideoSongs(io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly)
                                        if (filteredItems.isNotEmpty()) {
                                            automixItems.value = filteredItems
                                        }
                                    }.onFailure {
                                        YouTube
                                            .next(WatchEndpoint(videoId = currentSong.id))
                                            .getOrNull()
                                            ?.relatedEndpoint
                                            ?.let { relatedEndpoint ->
                                                YouTube.related(relatedEndpoint).onSuccess { relatedPage ->
                                                    val relatedItems =
                                                        relatedPage.songs
                                                            .filter { it.id != currentSong.id }
                                                            .map { it.toMediaItem() }
                                                            .filterVideoSongs(io.github.imaxray.arc.arc.MusicVideos.radioSongsOnly)
                                                    if (relatedItems.isNotEmpty()) {
                                                        automixItems.value = relatedItems
                                                    }
                                                }
                                            }
                                    }
                            }
                        }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun addToQueueAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        addToQueue(listOf(item))
    }

    fun playNextAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        playNext(listOf(item))
    }

    fun clearAutomix() {
        automixItems.value = emptyList()
    }

    fun playNext(items: List<MediaItem>) {
        // If queue is empty or player is idle, play immediately instead
        if (player.mediaItemCount == 0 || player.playbackState == STATE_IDLE) {
            player.setMediaItems(items)
            player.prepare()
            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }

        if (cachedPreventDuplicateTracksInQueue) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            // Remove from highest index to lowest to maintain index stability
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        val insertIndex = player.currentMediaItemIndex + 1
        val shuffleEnabled = player.shuffleModeEnabled

        // Insert items immediately after the current item in the window/index space
        player.addMediaItems(insertIndex, items)
        player.prepare()

        if (shuffleEnabled) {
            // Rebuild shuffle order so that newly inserted items are played next
            val timeline = player.currentTimeline
            if (!timeline.isEmpty) {
                val size = timeline.windowCount
                val currentIndex = player.currentMediaItemIndex

                // Newly inserted indices are a contiguous range [insertIndex, insertIndex + items.size)
                val newIndices = (insertIndex until (insertIndex + items.size)).toSet()

                // Collect existing shuffle traversal order excluding current index
                val orderAfter = mutableListOf<Int>()
                var idx = currentIndex
                while (true) {
                    idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, /*shuffleModeEnabled=*/true)
                    if (idx == C.INDEX_UNSET) break
                    if (idx != currentIndex) orderAfter.add(idx)
                }

                val prevList = mutableListOf<Int>()
                var pIdx = currentIndex
                while (true) {
                    pIdx = timeline.getPreviousWindowIndex(pIdx, Player.REPEAT_MODE_OFF, /*shuffleModeEnabled=*/true)
                    if (pIdx == C.INDEX_UNSET) break
                    if (pIdx != currentIndex) prevList.add(pIdx)
                }
                prevList.reverse() // preserve original forward order

                // Build new shuffle order: current -> newly inserted (in insertion order) -> rest
                val nextBlock = (insertIndex until (insertIndex + items.size)).toList()
                val finalOrder = IntArray(size)
                var pos = 0
                prevList
                    .filter { it !in newIndices }
                    .forEach { if (it in 0 until size) finalOrder[pos++] = it }
                finalOrder[pos++] = currentIndex
                nextBlock.forEach { if (it in 0 until size) finalOrder[pos++] = it }
                orderAfter
                    .filter { it !in newIndices }
                    .forEach { if (pos < size) finalOrder[pos++] = it }

                // Fill any missing indices (safety) to ensure a full permutation
                if (pos < size) {
                    for (i in 0 until size) {
                        if (!finalOrder.contains(i)) {
                            finalOrder[pos++] = i
                            if (pos == size) break
                        }
                    }
                }

                player.setShuffleOrder(DefaultShuffleOrder(finalOrder, System.currentTimeMillis()))
            }
        }
    }

    fun addToQueue(items: List<MediaItem>) {
        if (cachedPreventDuplicateTracksInQueue) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            // Remove from highest index to lowest to maintain index stability
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        val firstAdded = player.mediaItemCount
        player.addMediaItems(items)
        if (player.shuffleModeEnabled) appendToShuffleEnd(firstAdded)
        player.prepare()
    }

    fun toggleLibrary() {
        scope.launch {
            val songToToggle = currentSong.first()
            songToToggle?.let {
                val isInLibrary = it.song.inLibrary != null
                val token = if (isInLibrary) it.song.libraryRemoveToken else it.song.libraryAddToken

                token?.let { feedbackToken ->
                    YouTube.feedback(listOf(feedbackToken))
                }

                database.query {
                    update(it.song.toggleLibrary())
                }
                currentMediaMetadata.value = player.currentMetadata
            }
        }
    }

    fun toggleLike() {
        scope.launch {
            val metadata = currentMediaMetadata.value ?: player.currentMetadata
            val current = currentSong.value
            val songId = current?.id ?: metadata?.id ?: return@launch

            // For podcast episodes, toggle save for later instead of like
            if (current?.song?.isEpisode == true) {
                toggleEpisodeSaveForLater(current.song)
                return@launch
            }

            database.toggleSongLikeAtomic(songId = songId, fallback = metadata) { updated ->
                syncUtils.likeSong(updated)
                scope.launch {
                    updateNotification(isLiked = updated.liked)
                    currentMediaMetadata.value = player.currentMetadata
                }
            }
        }
    }

    fun addToTargetPlaylist() {
        scope.launch {
            val currentSong = currentSong.first() ?: return@launch
            val prefs = dataStore.data.first()
            val targetPlaylistId = prefs[AndroidAutoTargetPlaylistKey] ?: MediaSessionConstants.TARGET_PLAYLIST_AUTO

            if (targetPlaylistId == MediaSessionConstants.TARGET_PLAYLIST_AUTO) {
                Handler(Looper.getMainLooper()).post {
                    Toast
                        .makeText(
                            this@MusicService,
                            getString(R.string.android_auto_target_playlist_not_set),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
                return@launch
            }

            val targetPlaylist = database.playlist(targetPlaylistId).first()
            if (targetPlaylist != null) {
                val addToPlaylistPosition =
                    (prefs[AddToPlaylistPositionKey] ?: AddToPlaylistPosition.BEGINNING.name)
                        .toEnum(AddToPlaylistPosition.BEGINNING)
                database.addSongsToPlaylist(
                    targetPlaylist,
                    listOf(currentSong.id to null),
                    prepend = addToPlaylistPosition.prepend,
                )
            }
        }
    }

    private suspend fun toggleEpisodeSaveForLater(songEntity: io.github.imaxray.arc.db.entities.SongEntity) {
        val isCurrentlySaved = songEntity.inLibrary != null
        val shouldBeSaved = !isCurrentlySaved

        updateNotification(isLiked = shouldBeSaved)
        
        // Update database first (optimistic update)
        // Also ensure isEpisode = true so it appears in saved episodes list
        database.query {
            update(
                songEntity.copy(
                    inLibrary = if (isCurrentlySaved) null else java.time.LocalDateTime.now(),
                    isEpisode = true,
                ),
            )
        }
        currentMediaMetadata.value = player.currentMetadata

        // Sync with YouTube (handles login check internally)
        val setVideoId = if (isCurrentlySaved) database.getSetVideoId(songEntity.id)?.setVideoId else null
        syncUtils.saveEpisode(songEntity.id, shouldBeSaved, setVideoId)
    }

    fun toggleStartRadio() {
        startRadioSeamlessly()
    }

    private fun seedLoudnessCacheFromPrefs() {
        val prefs = startupPrefs!!
        normalizationEnabledCached = prefs[AudioNormalizationKey] ?: true
        loudnessLevelCached = prefs[LoudnessLevelKey].toEnum(LoudnessLevel.BALANCED)

        Timber.tag(TAG).d(
            "Seeded loudness cache: normalization=$normalizationEnabledCached, level=$loudnessLevelCached"
        )
    }

    private fun normalizationGainFor(mediaId: String?): Int? {
        if (!normalizationEnabledCached || mediaId == null) return null
        val (loudnessDb, perceptualLoudnessDb) = loudnessByMediaId[mediaId] ?: return null
        return normalizationGainMb(loudnessDb, perceptualLoudnessDb, loudnessLevelCached.targetLufs)
    }

    private fun VolumeNormalizationAudioProcessor.applyGainFor(mediaId: String?) {
        val gain = normalizationGainFor(mediaId)
        setTargetGain(gain ?: 0)
        enabled = gain != null
    }

    // Song changes are handled by each player's audio renderer; this re-applies after a settings change.
    private fun setupAudioNormalization() {
        playerNormalizationProcessors.forEach { (player, processor) -> processor.applyGainFor(player.currentMediaItem?.mediaId) }
    }

    private fun openAudioEffectSession() {
        val audioSessionId = player.audioSessionId
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
            return
        }

        if (isAudioEffectSessionOpened && openedAudioEffectSessionId == audioSessionId) {
            return
        }

        if (isAudioEffectSessionOpened && openedAudioEffectSessionId > 0) {
            closeAudioEffectSession(sessionIdOverride = openedAudioEffectSessionId)
        }

        isAudioEffectSessionOpened = true
        openedAudioEffectSessionId = audioSessionId

        sendBroadcast(
            Intent(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    private fun closeAudioEffectSession(sessionIdOverride: Int? = null) {
        val sessionIdToClose = sessionIdOverride ?: openedAudioEffectSessionId

        // Guard: only release/reset state if closing the currently active session
        val isClosingCurrentSession =
            isAudioEffectSessionOpened &&
                    openedAudioEffectSessionId != C.AUDIO_SESSION_ID_UNSET &&
                    sessionIdToClose == openedAudioEffectSessionId

        if (isClosingCurrentSession) {

            isAudioEffectSessionOpened = false
            openedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
        }

        if (sessionIdToClose != C.AUDIO_SESSION_ID_UNSET && sessionIdToClose > 0) {
            sendBroadcast(
                Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionIdToClose)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                },
            )
        }
    }

    private var previousMediaItemIndex = C.INDEX_UNSET
    private var forcingRepeatOne = false
    private var previousEpisodeId: String? = null

    // Tracks the mediaId that was playing immediately before the current
    // onMediaItemTransition call, so we can decide whether IT finished
    // naturally (and is therefore safe to mark as fully cached).
    private var lastTransitionedMediaId: String? = null
    private var previousEpisodePosition: Long = 0L

    /**
     * Save podcast episode playback position to database.
     * Only saves if the item is an episode and position is meaningful (> 3 seconds).
     */
    private fun saveEpisodePosition(
        episodeId: String,
        positionMs: Long,
    ) {
        if (positionMs < 3000) return // Don't save if less than 3 seconds played
        scope.launch(Dispatchers.IO + SilentHandler) {
            database.updatePlaybackPosition(episodeId, positionMs)
            Timber.tag(TAG).d("Saved episode position: $episodeId at ${positionMs}ms")
        }
    }

    /**
     * Restore podcast episode playback position from database.
     * Seeks to saved position if available.
     */
    private fun restoreEpisodePosition(episodeId: String) {
        scope.launch(Dispatchers.IO + SilentHandler) {
            val savedPosition = database.getPlaybackPosition(episodeId)
            if (savedPosition != null && savedPosition > 0) {
                withContext(Dispatchers.Main) {
                    if (player.currentMediaItem?.mediaId == episodeId) {
                        player.seekTo(savedPosition)
                        Timber.tag(TAG).d("Restored episode position: $episodeId to ${savedPosition}ms")
                    }
                }
            }
        }
    }

    private var startAskedAt = 0L

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        startAskedAt = android.os.SystemClock.elapsedRealtime()
        isMainPlayerBuffering = player.playbackState == Player.STATE_BUFFERING
        readAhead.yieldToPlayback()
        if (player.playbackState == Player.STATE_READY) warmUpcoming()
        // Only natural completion transitions mark the previous track as fully cached,
        // never a manual skip or seek. Read lastTransitionedMediaId before replacing it.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        ) {
            lastTransitionedMediaId?.let { previousId ->
                scope.launch(Dispatchers.IO) { markCachedIfFullyDownloaded(previousId) }
            }
        }
        // Another song picked by the user (skip, queue tap, new list) ends Repeat one unless it is set to persist.
        if (!triageLooping &&
            player.repeatMode == REPEAT_MODE_ONE &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) &&
            !forcingRepeatOne &&
            lastTransitionedMediaId != null && mediaItem != null && mediaItem.mediaId != lastTransitionedMediaId &&
            !cachedRepeatOnePersists
        ) {
            player.repeatMode = REPEAT_MODE_OFF
        }
        forcingRepeatOne = false
        lastTransitionedMediaId = mediaItem?.mediaId
        abLoops.onSongChanged(mediaItem?.mediaId)
        skipIfDisliked()
        armOfftopicSkips()
        errors.onSongChanged()
        errors.updateInitialBufferRecovery(player.playbackState)

        previousEpisodeId?.let { episodeId ->
            if (previousEpisodePosition > 0) {
                saveEpisodePosition(episodeId, previousEpisodePosition)
            }
        }
        previousEpisodeId = null
        previousEpisodePosition = 0L

        val newMetadata = mediaItem?.metadata
        if (newMetadata?.isEpisode == true) {
            previousEpisodeId = newMetadata.id
            scope.launch {
                delay(100)
                restoreEpisodePosition(newMetadata.id)
            }
        }

        // Force Repeat One if the player ignored it and auto-advanced
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            if (player.repeatMode == REPEAT_MODE_ONE &&
                previousMediaItemIndex != C.INDEX_UNSET &&
                previousMediaItemIndex != player.currentMediaItemIndex
            ) {
                forcingRepeatOne = true
                player.seekTo(previousMediaItemIndex, 0)
            }
        }
        previousMediaItemIndex = player.currentMediaItemIndex

        discord.onSongChanged()

        scrobbleManager?.onSongStop()
        if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
            scrobbleManager?.onSongStart(player.currentMetadata, duration = player.duration)
        }

        // Skip if this change was triggered by Cast sync (to prevent loops)
        if (castConnectionHandler?.isCasting?.value == true &&
            castConnectionHandler?.isSyncingFromCast != true &&
            mediaItem != null
        ) {
            val metadata = mediaItem.metadata
            if (metadata != null) {
                // Try to navigate to the item if it's already in Cast queue
                // This avoids a full reload which causes the widget to refresh
                val navigated = castConnectionHandler?.navigateToMediaIfInQueue(metadata.id) ?: false
                if (!navigated) {
                    castConnectionHandler?.loadMedia(metadata)
                }
            }
        }

        if (cachedAutoLoadMore &&
            reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
            player.mediaItemCount - player.currentMediaItemIndex <= 5 &&
            currentQueue.hasNextPage() &&
            player.repeatMode != REPEAT_MODE_ALL &&
            (loadMoreJob?.isActive != true || loadMoreQueue !== currentQueue)
        ) {
            val queue = currentQueue
            loadMoreQueue = queue
            loadMoreJob = scope.launch(SilentHandler) {
                val mediaItems =
                    withContext(Dispatchers.IO) {
                        queue
                            .nextPage()
                            .filterExplicit(cachedHideExplicit)
                            .filterVideoSongs(cachedHideVideoSongs)
                    }
                if (currentQueue !== queue) return@launch
                if (player.playbackState != STATE_IDLE && mediaItems.isNotEmpty()) {
                    player.addMediaItems(mediaItems)
                    if (player.shuffleModeEnabled) {
                        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, cachedShufflePlaylistFirst)
                    }
                }
            }
        }

        saveQueueToDisk()
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        isMainPlayerBuffering = playbackState == Player.STATE_BUFFERING
        errors.updateInitialBufferRecovery(playbackState)

        if (playbackState == Player.STATE_ENDED) {
            player.currentMediaItem?.mediaId?.let { mediaId ->
                scope.launch(Dispatchers.IO) { markCachedIfFullyDownloaded(mediaId) }
            }

            // Check sleep timer guard - don't autoplay/repeat if sleep timer will pause
            val timer = sleepTimer ?: return
            if (timer.isActive && timer.pauseWhenSongEnd) {
                return
            }

            val repeatMode = player.repeatMode

            if (player.playWhenReady && repeatMode == REPEAT_MODE_ALL && player.mediaItemCount > 0) {
                player.seekTo(0, 0)
                player.prepare()
                player.play()
                return
            }

            if (player.playWhenReady && repeatMode == REPEAT_MODE_ONE) {
                player.seekTo(player.currentMediaItemIndex, 0)
                player.prepare()
                player.play()
                return
            }

            if (player.playWhenReady && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                if (castConnectionHandler?.isCasting?.value != true) {
                    player.play()
                }
            }
        }

        // Save state when playback state changes (but not during silence skipping)
        if (!isSilenceSkipping) {
            saveQueueToDisk()
        }

        if (playbackState == Player.STATE_READY) {
            errors.onPlaybackReady()
            abLoops.scheduleAbLoop()
            crossfade.schedule()
        }

        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            scrobbleManager?.onSongStop()
        }
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        // Safety net: if local player tries to start while casting, immediately pause it
        if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
            player.pause()
            return
        }
        if (playWhenReady) abLoops.onPlayerResumed()

        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            if (playWhenReady) {
                isPausedByVolumeMute = false
            }

            if (!playWhenReady && !isPausedByVolumeMute) {
                wasPlayingBeforeVolumeMute = false
            }
        }

        if (!playWhenReady) {
            lastPausedAtMs = System.currentTimeMillis()
            val currentMetadata = player.currentMediaItem?.metadata
            if (currentMetadata?.isEpisode == true && player.currentPosition > 0) {
                saveEpisodePosition(currentMetadata.id, player.currentPosition)
                previousEpisodePosition = player.currentPosition
            }
        } else {
            val pausedForMs = if (lastPausedAtMs > 0L) System.currentTimeMillis() - lastPausedAtMs else 0L
            lastPausedAtMs = 0L
            if (pausedForMs >= LONG_PAUSE_REFRESH_MS) {
                player.currentMediaItem?.mediaId?.let(songUrlCache::invalidate)
            }
        }

        errors.updateInitialBufferRecovery(player.playbackState)
    }

    override fun onTracksChanged(tracks: Tracks) {
        super.onTracksChanged(tracks)
        updateUsbBitPerfectRouting(tracks)
    }

    private fun updateUsbBitPerfectRouting(tracks: Tracks? = null) {
        val currentTracks = tracks ?: if (::player.isInitialized) player.currentTracks else null
        val format =
            currentTracks?.groups
                ?.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.let { group -> (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let(group::getTrackFormat) }
        val active =
            UsbDacAudio.update(
                audioManager = audioManager,
                enabled = usbBitPerfectEnabled,
                sampleRate = format?.sampleRate?.takeIf { it > 0 } ?: 48_000,
                pcmEncoding = format?.pcmEncoding ?: C.ENCODING_PCM_16BIT,
            )
        playerNormalizationProcessors.values.forEach { it.bypassed = active }
        playerEqualizerProcessors.values.forEach { it.bypassed = active }
        playerSilenceProcessors.values.forEach { it.bypassed = active }
    }

    override fun onTimelineChanged(
        timeline: Timeline,
        reason: Int,
    ) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        savedNamesJob?.cancel()
        savedNamesJob = scope.launch(SilentHandler) { player.useSavedNames(database) }
    }

    override fun onEvents(
        player: Player,
        events: Player.Events,
    ) {
        if (startAskedAt > 0 && player.isPlaying && player.playbackState == Player.STATE_READY &&
            events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)
        ) {
            Timber.tag("ArcStart").i("sound ${android.os.SystemClock.elapsedRealtime() - startAskedAt} ms after switching to ${player.currentMediaItem?.mediaId}")
            startAskedAt = 0
        }
        if (player.isPlaying && events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
            player.currentMediaItem?.mediaId?.let { id ->
                if (NewSongs.entries.value[id]?.read == false) scope.launch(Dispatchers.IO) { NewSongs.markPlayed(this@MusicService, id) }
                scope.launch(Dispatchers.IO) {
                    if (addonStreams.isEnabled) AddonLists.onPlaying(this@MusicService, id)
                }
            }
        }
        // Warm upcoming tracks only once the current song is ready so background prefetch never competes with startup.
        if (player.playbackState == Player.STATE_READY &&
            events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
        ) {
            warmUpcoming()
        }
        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
            )
        ) {
            crossfade.schedule()
            val isBufferingOrReady =
                player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
            if (isBufferingOrReady && player.playWhenReady) {
                val focusGranted = requestAudioFocus()
                if (focusGranted) {
                    openAudioEffectSession()
                }
            } else if (player.playbackState == Player.STATE_IDLE) {
                closeAudioEffectSession()
            }
        }
        if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
            currentMediaMetadata.value = player.currentMetadata
        }

        if (events.containsAny(
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) {
            widgetUpdates.update()
        }
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            val playing = player.isPlaying
            isPlayingFlow.value = playing
            if (!playing) {
                savePlayerStateToDisk()
                saveQueueToDisk()
            }
            if (playing) widgetUpdates.startProgress(isScreenOff) else widgetUpdates.stopProgress()
            discord.onPlayingChanged(playing, isScreenOff)
        }

        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
            )
        ) {
            discord.sync()
        }

        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            scrobbleManager?.onPlayerStateChanged(player.isPlaying, player.currentMetadata, duration = player.duration)
        }
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        updateNotification()
        if (shuffleModeEnabled) {
            if (player.mediaItemCount == 0) return

            val shufflePlaylistFirst = cachedShufflePlaylistFirst
            val currentIndex = player.currentMediaItemIndex
            val totalCount = player.mediaItemCount

            applyShuffleOrder(currentIndex, totalCount, shufflePlaylistFirst)
        }

        scope.launch {
            safeDataStoreEdit { settings ->
                settings[ShuffleModeKey] = shuffleModeEnabled
            }
        }

        saveQueueToDisk()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        updateNotification()
        scope.launch {
            safeDataStoreEdit { settings ->
                settings[RepeatModeKey] = repeatMode
            }
        }

        saveQueueToDisk()
    }

    private fun appendToShuffleEnd(firstAdded: Int) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        val total = timeline.windowCount
        val order = ArrayList<Int>(total)
        var idx = timeline.getFirstWindowIndex(true)
        while (idx != C.INDEX_UNSET && order.size < total) {
            order.add(idx)
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
        }
        player.setShuffleOrder(DefaultShuffleOrder(appendedOrder(order, firstAdded, total), System.currentTimeMillis()))
    }

    private fun applyShuffleOrder(
        currentIndex: Int,
        totalCount: Int,
        shufflePlaylistFirst: Boolean,
    ) {
        if (totalCount == 0) return
        val order = shuffledOrder(currentIndex, totalCount, originalQueueSize, shufflePlaylistFirst)
        player.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis()))
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        super.onPlaybackParametersChanged(playbackParameters)
        discord.onSpeedChanged(playbackParameters.speed)
    }

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)
        errors.onPlayerError(error)
    }

    fun recoverFromErrorAndPlay(
        autoPlay: Boolean = true,
        invalidateUrlCache: Boolean = true,
    ): Boolean = errors.recoverFromErrorAndPlay(autoPlay, invalidateUrlCache)

    fun onAppForegrounded() = errors.onAppForegrounded()

    override fun onDeviceVolumeChanged(
        volume: Int,
        muted: Boolean,
    ) {
        super.onDeviceVolumeChanged(volume, muted)
        val pauseOnMute = cachedPauseOnMute

        if ((volume == 0 || muted) && pauseOnMute) {
            if (player.isPlaying) {
                wasPlayingBeforeVolumeMute = true
                isPausedByVolumeMute = true
                player.pause()
            }
        } else if (volume > 0 && !muted && pauseOnMute) {
            if (wasPlayingBeforeVolumeMute && !player.isPlaying && castConnectionHandler?.isCasting?.value != true) {
                wasPlayingBeforeVolumeMute = false
                isPausedByVolumeMute = false
                player.play()
            }
        }
    }

    private var isSilenceSkipping = false

    private fun handleLongSilenceDetected() {
        if (!instantSilenceSkipEnabled.value) return
        if (silenceSkipJob?.isActive == true) return

        silenceSkipJob =
            scope.launch {
                // Debounce so short fades or transitions do not trigger a jump.
                delay(200)
                performInstantSilenceSkip()
            }
    }

    private suspend fun performInstantSilenceSkip() {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

        isSilenceSkipping = true
        try {
            var hops = 0
            val silenceProcessor = playerSilenceProcessors[player] ?: return
            while (coroutineContext.isActive && instantSilenceSkipEnabled.value && silenceProcessor.isCurrentlySilent()) {
                val current = player.currentPosition
                val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)

                if (target <= current) break

                // Reset silence tracking before seeking to prevent immediate re-trigger
                silenceProcessor.resetTracking()
                player.seekTo(target)
                hops++

                if (hops >= 80 || target >= duration - 500) break

                delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
            }
            if (hops > 0) {
                Timber.tag(TAG).d("Silence skip: jumped $hops times")
            }
        } finally {
            isSilenceSkipping = false
        }
    }

    // Reads the first bytes of songs likely to be tapped next into the player cache
    private val readAhead by lazy {
        StreamReadAhead(
            context = this,
            scope = scope,
            connectivity = { if (::connectivityManager.isInitialized) connectivityManager else null },
            isPlaybackBuffering = { isMainPlayerBuffering },
        ) {
            mediaFactories.createDataSourceFactory(warming = true)
        }
    }

    private fun warmUpcoming() = readAhead.warmUpcoming(player)

    fun warmStreams(mediaIds: List<String>, why: String = "queue") = readAhead.warm(mediaIds, why)

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats,
    ) {
        val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem

        if (playbackStats.totalPlayTimeMs >= historyDurationMs &&
            !historyPaused
        ) {
            database.query {
                incrementTotalPlayTime(mediaItem.mediaId, playbackStats.totalPlayTimeMs)
                try {
                    insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = LocalDateTime.now(),
                            playTime = playbackStats.totalPlayTimeMs,
                        ),
                    )
                } catch (_: SQLException) {
                }
            }
        }
    }

    private fun saveQueueToDisk(synchronous: Boolean = false) {
        if (player.mediaItemCount == 0) {
            Timber.tag(TAG).d("Skipping queue save - no media items")
            return
        }

        try {
            val persistQueue =
                currentQueue.toPersistQueue(
                    title = queueTitle,
                    items = player.mediaItems.mapNotNull { it.metadata },
                    mediaItemIndex = player.currentMediaItemIndex,
                    position = player.currentPosition,
                )

            val persistAutomix =
                PersistQueue(
                    title = "automix",
                    items = automixItems.value.mapNotNull { it.metadata },
                    mediaItemIndex = 0,
                    position = 0,
                )

            val write: () -> Unit = {
                synchronized(diskWriteLock) {
                    runCatching {
                        writePersisted(PERSISTENT_QUEUE_FILE, persistQueue)
                        Timber.tag(TAG).d("Queue saved successfully")
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save queue")
                        reportException(it)
                    }

                    runCatching {
                        writePersisted(PERSISTENT_AUTOMIX_FILE, persistAutomix)
                        Timber.tag(TAG).d("Automix saved successfully")
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save automix")
                        reportException(it)
                    }
                }
            }
            if (synchronous) {
                write()
            } else {
                scope.launch(Dispatchers.IO) { write() }
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during queue save operation")
            reportException(e)
        }
    }

    /** Through a second file, so an app killed halfway keeps the last good queue. */
    private fun writePersisted(name: String, value: java.io.Serializable) {
        val temp = filesDir.resolve("$name.tmp")
        ObjectOutputStream(temp.outputStream().buffered()).use { it.writeObject(value) }
        if (!temp.renameTo(filesDir.resolve(name))) throw java.io.IOException("Could not replace $name")
    }

    private fun savePlayerStateToDisk(synchronous: Boolean = false) {
        if (player.mediaItemCount == 0) return

        val playerState = PersistPlayerState(
            playWhenReady = player.playWhenReady,
            repeatMode = player.repeatMode,
            shuffleModeEnabled = player.shuffleModeEnabled,
            volume = playerVolume.value,
            currentPosition = player.currentPosition,
            currentMediaItemIndex = player.currentMediaItemIndex,
            playbackState = player.playbackState,
        )
        // While paused nothing changes, so skip the periodic rewrite.
        if (playerState == lastSavedPlayerState) return
        val write: () -> Unit = {
            synchronized(diskWriteLock) {
                runCatching {
                    writePersisted(PERSISTENT_PLAYER_STATE_FILE, playerState)
                    lastSavedPlayerState = playerState
                    Timber.tag(TAG).d("Player state saved successfully")
                }.onFailure {
                    Timber.tag(TAG).e(it, "Failed to save player state")
                    reportException(it)
                }
            }
        }
        if (synchronous) {
            write()
        } else {
            scope.launch(Dispatchers.IO) { write() }
        }
    }

    /**
     * [Context.startForegroundService] requires [startForeground] to succeed quickly. If we cannot
     * enter the foreground state, stop immediately so the system does not ANR the app process.
     */
    private fun ensureStartedAsForegroundOrStop(): Boolean =
        startForegroundSafely(
            notification = createFallbackForegroundNotification(),
            deniedMessage = "Foreground service start not allowed; stopping service to avoid ANR",
            failureMessage = "Failed to enter foreground; stopping service to avoid ANR",
        )

    private fun ensureForegroundWithLatestNotificationOrStop(): Boolean =
        startForegroundSafely(
            notification = latestMediaNotification ?: createFallbackForegroundNotification(),
            deniedMessage = "Foreground promotion denied during notification update; stopping service",
            failureMessage = "Failed to promote service during notification update; stopping service",
            stopOnFailure = true,
        )

    private fun tryEnsureForegroundWithLatestNotification(): Boolean =
        startForegroundSafely(
            notification = latestMediaNotification ?: createFallbackForegroundNotification(),
            deniedMessage = "Foreground promotion denied during notification update",
            failureMessage = "Failed to promote service during notification update",
            stopOnFailure = false,
        )

    private fun ensureForegroundChannelExists() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.music_player),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun createFallbackForegroundNotification(): Notification {
        ensureForegroundChannelExists()
        val pending =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.music_player))
            .setContentText("")
            .setSmallIcon(R.drawable.small_icon)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundSafely(
        notification: Notification,
        deniedMessage: String,
        failureMessage: String,
        stopOnFailure: Boolean = true,
    ): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Timber.tag(TAG).w(e, deniedMessage)
            if (stopOnFailure) {
                stopSelf()
            }
            false
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, failureMessage)
            reportException(e)
            if (stopOnFailure) {
                stopSelf()
            }
            false
        }

    override fun onDestroy() {
        isRunning = false

        if (!::player.isInitialized) {
            try {
                scope.cancel()
            } catch (_: Exception) {
            }
            super.onDestroy()
            shutdownDeferred.complete(Unit)
            return
        }

        val currentMetadata = player.currentMediaItem?.metadata
        if (currentMetadata?.isEpisode == true && player.currentPosition > 0) {
            runBlocking(Dispatchers.IO) {
                database.updatePlaybackPosition(currentMetadata.id, player.currentPosition)
            }
        }

        try {
            unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
        }
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        UsbDacAudio.clear(audioManager)
        castConnectionHandler?.release()
        addonStreams.close()
        io.github.imaxray.arc.arc.SponsorSkip.cancel()
        saveQueueToDisk(synchronous = true)
        savePlayerStateToDisk(synchronous = true)
        discord.release()
        widgetUpdates.showStopped(applicationScope)
        connectivityObserver.unregister()
        abandonAudioFocus()
        closeAudioEffectSession()
        mediaLibrarySessionCallback.release()
        mediaSession?.release()
        abLoops.release()
        crossfade.release()
        player.removeListener(this)
        sleepTimer?.let { player.removeListener(it) }
        errors.release()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        releaseExoPlayer(player)
        scope.cancel()
        super.onDestroy()
        shutdownDeferred.complete(Unit)
    }

    override fun onBind(intent: Intent?) =
        super.onBind(intent) ?: binder.also {
            // The app UI rebinding to a still-alive instance means the user is back.
            taskCleared = false
        }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (cachedStopMusicOnTaskClear) {
            stopOnTaskClear()
        } else {
            super.onTaskRemoved(rootIntent)
        }
    }

    /**
     * Idempotent hard stop: besides the current player, in-flight playQueue work, crossfade
     * players and late Media3 notification updates can otherwise resume audio or repost the
     * notification after the task is cleared.
     */
    fun stopOnTaskClear() {
        if (taskCleared) return
        taskCleared = true
        abLoops.release()
        crossfade.cancel()
        // Remote playback (Cast) is independent of the local ExoPlayer; ending the session
        // is required or audio keeps playing on the Cast device.
        runCatching {
            if (castConnectionHandler?.isCasting?.value == true) {
                castConnectionHandler?.disconnect()
            }
            if (::player.isInitialized) {
                listOfNotNull(player, crossfade.secondaryPlayer, crossfade.fadingPlayer).forEach {
                    it.pause()
                    it.stop()
                }
                wasPlayingBeforeAudioFocusLoss = false
                wasReverseLoopPlayingBeforeAudioFocusLoss = false
                abandonAudioFocus()
            }
        }.onFailure { Timber.tag(TAG).e(it, "Failed to stop playback on task clear") }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        latestMediaNotification = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        // Media3: coordinates notification/foreground teardown and stopSelf; required when
        // playback was ongoing (default super.onTaskRemoved keeps the service alive).
        runCatching { pauseAllPlayersAndStopSelf() }.onFailure { stopSelf() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        // External controllers (Android Auto, Bluetooth, Wear) only connect when the user is using
        // them, and they keep this instance alive after a task clear, so they must lift the guard.
        if (controllerInfo.packageName != packageName) taskCleared = false
        return mediaSession
    }

    override fun onUpdateNotification(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ) {
        if (taskCleared) return
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            handleForegroundServiceStartNotAllowed(e)
        } catch (e: IllegalStateException) {
            if (isForegroundServiceStartNotAllowedException(e)) {
                handleForegroundServiceStartNotAllowed(e)
            } else {
                throw e
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (taskCleared) {
            // A media button press (headset, car) or a widget tap wants playback; anything else is a stale restart.
            if (intent?.action !in WAKING_ACTIONS) {
                stopSelf()
                return START_NOT_STICKY
            }
            taskCleared = false
        }
        // On Android O+, every startForegroundService() call requires
        // Service.startForeground() to be called within a short timeout.
        // Some OEMs (e.g. MIUI) strictly enforce this even when the
        // service is already in the foreground, so promote here unless Media3 is handling a
        // notification dismissal. Re-promoting that intent immediately restores the dismissed
        // media control.
        val isNotificationDismissal =
            intent?.getBooleanExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, false) == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isNotificationDismissal) {
            if (!ensureForegroundWithLatestNotificationOrStop()) {
                return START_NOT_STICKY
            }
        }

        when (intent?.action) {
            // Same toggle as the app's play button, so both show one state.
            MusicWidgetReceiver.ACTION_PLAY_PAUSE -> when {
                abLoops.toggleReverseLoopPlayPause() -> Unit
                castConnectionHandler?.isCasting?.value == true ->
                    castConnectionHandler?.run { if (castIsPlaying.value) pause() else play() }
                player.playerError != null -> recoverFromErrorAndPlay(autoPlay = true)
                else -> player.togglePlayPause()
            }

            MusicWidgetReceiver.ACTION_NEXT -> player.seekToNext()

            MusicWidgetReceiver.ACTION_PREVIOUS -> player.seekToPrevious()

            // After a cold start the song is only there once the queue is restored.
            MusicWidgetReceiver.ACTION_LIKE -> scope.launch {
                if (withTimeoutOrNull(5_000) { currentMediaMetadata.first { it != null } } != null) toggleLike()
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }


    private fun handleForegroundServiceStartNotAllowed(error: Throwable?) {
        if (error != null) {
            Timber.tag(TAG).w(error, "Foreground service start denied during notification update")
        } else {
            Timber.tag(TAG).w("Foreground service start denied by MediaSessionService listener")
        }

        if (tryEnsureForegroundWithLatestNotification()) {
            return
        }

        if (!::player.isInitialized) {
            stopSelf()
            return
        }

        if (player.isPlaying) {
            Timber.tag(TAG).w("Keeping playback alive after denied foreground restart request")
            return
        }

        runCatching {
            pauseAllPlayersAndStopSelf()
        }.onFailure {
            Timber.tag(TAG).w(it, "Failed to stop service after foreground start denial")
            stopSelf()
        }
    }

    private fun isForegroundServiceStartNotAllowedException(error: IllegalStateException): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            error.javaClass.name == ForegroundServiceStartNotAllowedException::class.java.name

    private val widgetUpdates by lazy {
        WidgetUpdates(
            this, scope, widgetManager, { player }, { currentMediaMetadata.value }, { currentSong.value?.song?.liked == true },
            playing = { (player.playWhenReady && player.playbackState != Player.STATE_ENDED) || abLoops.isReverseLoopPlaying.value },
        )
    }

    /**
     * Get the stream URL for a given media ID.
     * This is used for Google Cast to send the audio URL to Chromecast.
     */
    suspend fun getStreamUrl(mediaId: String): String? =
        withContext(Dispatchers.IO) {
            try {
                val song = database.songEntity(mediaId)
                val playbackData =
                    InnerTubeXPlayer
                        .playerResponseForPlayback(
                            videoId = mediaId,
                            audioQuality = audioQuality,
                            mobileQuality = mobileAudioQuality,
                            connectivityManager = connectivityManager,
                            contentHints = ContentHints(
                                isExplicit = song?.explicit,
                                isUploaded = song?.isUploaded,
                            ),
                        ).getOrNull()
                playbackData?.streamUrl
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to get stream URL for Cast")
                null
            }
        }

    /**
     * Initialize Google Cast support
     */
    private fun initializeCast(enabled: Boolean) {
        if (enabled) {
            try {
                castConnectionHandler = CastConnectionHandler(this, scope, this)
                castConnectionHandler?.initialize()
                timber.log.Timber.d("Google Cast initialized")
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to initialize Google Cast")
            }
        }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            abLoops.onSeek()
            crossfade.schedule()
            val skippedTo = player.currentTimeline.takeUnless { it.isEmpty }
                ?.getNextWindowIndex(oldPosition.mediaItemIndex, player.repeatMode, player.shuffleModeEnabled)
            if (skippedTo == newPosition.mediaItemIndex && skippedTo != oldPosition.mediaItemIndex) {
                oldPosition.mediaItem?.let { Usage.skipped(it.mediaId, it.mediaMetadata.title?.toString(), oldPosition.positionMs) }
            }
        }
    }

    private fun effectiveCrossfadeDurationMs(): Long {
        if (holdCurrentTrack) return 0L
        if (listenTogetherManager.roomState.value != null) return 0L
        if (abLoops.abLoop.value?.isActive == true) return 0L
        val currentItem = player.currentMediaItem ?: return 0L
        val sameAlbum = isNextItemGapless()
        val albumOverride =
            if (sameAlbum) {
                AlbumCrossfade.lookup(
                    albumCrossfadeOverrides,
                    currentItem.metadata?.album?.id,
                    currentItem.mediaMetadata.albumTitle?.toString(),
                )
            } else {
                null
            }
        return CrossfadePolicy.resolveDurationMs(
            globalEnabled = crossfadeEnabled,
            globalDurationSeconds = crossfadeDuration / 1000f,
            globalKeepAlbumsGapless = crossfadeGapless,
            sameAlbum = sameAlbum,
            albumOverride = albumOverride,
        )
    }

    private fun armOfftopicSkips() {
        offtopicJob?.cancel()
        SponsorSkip.cancel()
        if (!skipOfftopic || listenTogetherManager.roomState.value != null) return
        val target = player
        offtopicJob = scope.launch { SponsorSkip.arm(target) { target === player } }
    }

    private fun isNextItemGapless(): Boolean {
        val currentItem = player.currentMediaItem ?: return false
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false
        val nextItem = player.getMediaItemAt(nextIndex)
        val currentAlbumId = currentItem.metadata?.album?.id
        val nextAlbumId = nextItem.metadata?.album?.id
        if (!currentAlbumId.isNullOrBlank() && currentAlbumId == nextAlbumId) return true
        val currentTitle = CrossfadePolicy.normalizeAlbumTitle(currentItem.mediaMetadata.albumTitle?.toString())
        val nextTitle = CrossfadePolicy.normalizeAlbumTitle(nextItem.mediaMetadata.albumTitle?.toString())
        return currentTitle != null && currentTitle == nextTitle
    }

    private inner class CrossfadeHost : CrossfadeController.Host {
        override val player get() = this@MusicService.player

        override fun durationMs() = effectiveCrossfadeDurationMs()

        override fun mayStart() = !holdCurrentTrack && sleepTimer?.pauseWhenSongEnd != true

        override fun newPlayer() = createExoPlayer(preloadNext = false)

        override fun releasePlayer(player: ExoPlayer) = releaseExoPlayer(player)

        override fun swapIn(incoming: ExoPlayer, outgoing: ExoPlayer) {
            this@MusicService.player = incoming
            _playerFlow.value = incoming

            // Do not persist the retired player's temporary repeat-off state.
            outgoing.removeListener(this@MusicService)
            sleepTimer?.let { timer -> outgoing.removeListener(timer) }
            outgoing.repeatMode = Player.REPEAT_MODE_OFF
            val currentIndex = outgoing.currentMediaItemIndex
            if (currentIndex < outgoing.mediaItemCount - 1) {
                outgoing.removeMediaItems(currentIndex + 1, outgoing.mediaItemCount)
            }

            incoming.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(NEXT_ITEM_PRELOAD_US))
            incoming.addListener(this@MusicService)
            sleepTimer?.let { incoming.addListener(it) }
            sleepTimer?.player = incoming

            try {
                mediaSession?.let { (it as MediaSession).player = incoming }
            } catch (e: Exception) {
                Timber.e(e, "Failed to swap player in MediaSession")
            }

            // The incoming player reached this item while silent and without `this` attached, so
            // its real transition never fired; run it now for metadata, cache marking, scrobbling
            // and normalization.
            currentMediaMetadata.value = incoming.currentMetadata
            onMediaItemTransition(incoming.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            openAudioEffectSession()
        }

        override fun finished(outgoingSessionId: Int) {
            applyEffectiveVolume()
            sleepTimer?.notifySongTransition()
            if (outgoingSessionId > 0) closeAudioEffectSession(sessionIdOverride = outgoingSessionId)
        }

        override fun onCancelled(fadingSessionId: Int) {
            applyEffectiveVolume()
            if (fadingSessionId > 0) closeAudioEffectSession(sessionIdOverride = fadingSessionId)
        }
    }

    private inner class MediaFactoriesHost : PlaybackMediaFactories.Host {
        override val audioQuality get() = this@MusicService.audioQuality
        override val mobileAudioQuality get() = this@MusicService.mobileAudioQuality
        override val connectivityManager get() = this@MusicService.connectivityManager
        override val usbBitPerfectEnabled get() = this@MusicService.usbBitPerfectEnabled

        override fun recoverSong(mediaId: String, playbackData: InnerTubeXPlayer.PlaybackData?) =
            recoverSongDeduped(mediaId, playbackData)

        override fun applyGain(processor: VolumeNormalizationAudioProcessor, mediaId: String?) =
            processor.applyGainFor(mediaId)
    }

    private inner class ErrorHost : PlaybackErrorHandler.Host {
        override val player get() = this@MusicService.player
        override val hasPlayer get() = this@MusicService::player.isInitialized
        override val isPlayerInitialized get() = playerInitialized.value
        override val isCasting get() = castConnectionHandler?.isCasting?.value == true
        override val wasPlayingBeforeAudioFocusLoss get() = this@MusicService.wasPlayingBeforeAudioFocusLoss
        override val hasAudioFocus get() = this@MusicService.hasAudioFocus

        override fun autoSkipNextOnError() = cachedAutoSkipNextOnError
    }

    private fun releaseExoPlayer(player: ExoPlayer) {
        historyReporters.remove(player)?.close()
        playerNormalizationProcessors.remove(player)
        playerSilenceProcessors.remove(player)
        playerEqualizerProcessors.remove(player)?.let(equalizerService::removeAudioProcessor)
        player.release()
    }

    companion object {
        private const val NEXT_ITEM_PRELOAD_US = 5_000_000L
        private const val LONG_PAUSE_REFRESH_MS = 30 * 60_000L

        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val YOUTUBE_PLAYLIST = "youtube_playlist"
        const val SEARCH = "search"
        const val SHUFFLE_ACTION = "__shuffle__"

        const val CHANNEL_ID = "music_channel_01"
        const val NOTIFICATION_ID = 888
        private val WAKING_ACTIONS =
            setOf(
                Intent.ACTION_MEDIA_BUTTON,
                MusicWidgetReceiver.ACTION_PLAY_PAUSE,
                MusicWidgetReceiver.ACTION_NEXT,
                MusicWidgetReceiver.ACTION_PREVIOUS,
                MusicWidgetReceiver.ACTION_LIKE,
            )
        const val PERSISTENT_QUEUE_FILE = "persistent_queue.data"
        const val PERSISTENT_AUTOMIX_FILE = "persistent_automix.data"
        const val PERSISTENT_PLAYER_STATE_FILE = "persistent_player_state.data"

        private const val TAG = "MusicService"

        @Volatile
        var isRunning = false
            private set
            
        @Volatile
        var shutdownDeferred = kotlinx.coroutines.CompletableDeferred<Unit>().apply { complete(Unit) }
    }
}
