package io.github.imaxray.arc.utils

import android.content.Context
import android.net.ConnectivityManager
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.Thumbnail
import io.github.imaxray.arc.innertube.models.Thumbnails
import io.github.imaxray.arc.innertube.models.response.PlayerResponse
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.response.PlayerResponse as XPlayerResponse
import io.ktor.client.call.body
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParser
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.metrolist.innertubex.sabr.SabrBootstrap
import io.github.imaxray.arc.constants.AudioQuality
import io.github.imaxray.arc.utils.potoken.PoTokenGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import kotlin.time.Clock

/** The sole stream extraction entry point for the Android app. */
object InnerTubeXPlayer {
    private const val TAG = "InnerTubeXPlayer"
    private const val STREAM_CLIENT_FAILURE_TTL_MS = 5 * 60 * 1000L
    private const val DEFAULT_STREAM_TTL_SECONDS = 5 * 60

    @Volatile
    private var applicationContext: Context? = null

    @Volatile
    private var currentBundle: ExtractionBundle? = null

    private val bundleMutex = Mutex()
    private val streamClientFailures = java.util.concurrent.ConcurrentHashMap<String, FailedStreamClients>()
    private val extractionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = java.util.concurrent.ConcurrentHashMap<FlightKey, CompletableDeferred<Result<PlaybackData>>>()

    private data class FlightKey(
        val videoId: String,
        val quality: InnerTubeXAudioQuality,
        val excludedClients: Set<String>,
        val isExplicit: Boolean?,
        val isUploaded: Boolean?,
        val allowBoundedRange: Boolean,
        val allowSabr: Boolean,
    )

    @Synchronized
    fun initialize(context: Context) {
        if (applicationContext == null) applicationContext = context.applicationContext
    }

    suspend fun prewarm() = bundle().extractor.prewarm()

    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        mobileQuality: AudioQuality = AudioQuality.LOW,
        connectivityManager: ConnectivityManager,
        contentHints: ContentHints = ContentHints(),
        allowBoundedRange: Boolean = true,
        // only for callers that play through SabrAwareDataSource; the others need a plain link
        allowSabr: Boolean = false,
    ): Result<PlaybackData> =
        try {
            val hints =
                contentHints.copy(
                    isUploaded =
                        contentHints.isUploaded == true ||
                            playlistId == "MLPT" ||
                            playlistId?.contains("MLPT") == true,
                ).withStreamCapabilities(
                    allowHls = false,
                    allowSabr = allowSabr,
                    allowBoundedRange = allowBoundedRange,
                )
            val excludedClients = failedStreamClients(videoId)
            // Mobile data and hotspots get their own quality; everything else uses the Wi-Fi one.
            val chosen = if (connectivityManager.isActiveNetworkMetered) mobileQuality else audioQuality
            val resolvedQuality = chosen.toInnerTubeX()
            val key =
                FlightKey(
                    videoId = videoId,
                    quality = resolvedQuality,
                    excludedClients = excludedClients,
                    isExplicit = hints.isExplicit,
                    isUploaded = hints.isUploaded,
                    allowBoundedRange = allowBoundedRange,
                    allowSabr = allowSabr,
                )
            val created = CompletableDeferred<Result<PlaybackData>>()
            val existing = inFlight.putIfAbsent(key, created)
            if (existing != null) return existing.await()

            extractionScope.launch {
                val outcome =
                    try {
                        val stream =
                            requireNotNull(
                                resolveWithClientFallback(excludedClients) { clients, useLowQuality ->
                                    bundle().extractor.extract(
                                        videoId = videoId,
                                        hints = hints,
                                        excludedClients = clients,
                                        audioQuality = if (useLowQuality) InnerTubeXAudioQuality.LOW else resolvedQuality,
                                        clientPlaybackNonce = generateClientPlaybackNonce(),
                                    )
                                },
                            ) { "InnerTubeX returned no playable stream" }
                        Result.success(stream.toPlaybackData())
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: StreamResolveException) {
                        val cause = error.cause
                        Result.failure(
                            if (error.reason == StreamResolveException.Reason.NETWORK && cause != null) {
                                cause
                            } else {
                                error
                            },
                        )
                    } catch (error: Exception) {
                        Result.failure(error)
                    } finally {
                        inFlight.remove(key, created)
                    }
                created.complete(outcome)
            }.invokeOnCompletion { error ->
                inFlight.remove(key, created)
                if (!created.isCompleted) {
                    created.complete(Result.failure(error ?: CancellationException("Stream extraction cancelled")))
                }
            }
            created.await()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }

    internal fun markStreamClientFailed(
        videoId: String,
        clientName: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        streamClientFailures.compute(videoId) { _, failures ->
            FailedStreamClients(failures?.clientNames.orEmpty() + clientName, nowMs)
        }
    }

    fun clearStreamClientFailures() {
        streamClientFailures.clear()
    }

    internal suspend fun <T : Any> resolveWithClientFallback(
        excludedClients: Set<String>,
        extract: suspend (Set<String>, Boolean) -> T?,
    ): T? {
        if (excludedClients.isEmpty()) return extract(emptySet(), false)

        val alternative =
            try {
                extract(excludedClients, false)
            } catch (error: StreamResolveException) {
                if (error.reason != StreamResolveException.Reason.NO_PLAYABLE_STREAM) throw error
                null
            }
        if (alternative != null) return alternative

        Timber.tag(TAG).w("Alternate stream clients exhausted; retrying all clients at low quality")
        return extract(emptySet(), true)
    }

    class VideoFormats(
        val formats: List<XPlayerResponse.StreamingData.Format>,
        val userAgent: String,
        val headers: Map<String, String>,
        val expiresInSeconds: Int,
    )

    /**
     * Every video format of [videoId]. ANDROID_VR first, whose links need no deciphering; where YouTube's bot check
     * turns it away, the web client with the same botguard token audio uses, then the TV client.
     */
    suspend fun videoFormats(videoId: String): VideoFormats? {
        for (client in listOf(YouTubeClient.ANDROID_VR_NO_AUTH, YouTubeClient.WEB, YouTubeClient.TVHTML5)) {
            try {
                val bundle = bundle()
                val config = if (client.useSignatureTimestamp) bundle.configParser.fetchConfig(videoId, false) else null
                val innerTube = YouTube.extractionTransport().innerTube
                val session = innerTube.sessionSnapshot()
                val visitorData = config?.visitorData ?: session.visitorData
                val token =
                    if (client.useWebPoTokens) {
                        poTokenGenerator.getWebClientPoToken(videoId, visitorData ?: continue) ?: continue
                    } else {
                        null
                    }
                val response =
                    innerTube
                        .playerWithSessionBound(
                            client = client,
                            videoId = videoId,
                            playlistId = null,
                            signatureTimestamp = config?.signatureTimestamp,
                            poToken = token?.playerRequestPoToken,
                            requestVisitorData = visitorData,
                            requestSession = session,
                        ).body<XPlayerResponse>()
                if (response.playabilityStatus.status != "OK") continue
                val data = response.streamingData ?: continue
                val video = data.adaptiveFormats.filter { it.mimeType.startsWith("video/") } + data.formats.orEmpty()
                if (video.isEmpty()) continue
                val playable =
                    (if (config != null) bundle.cipherService.processFormats(config.playerUrl, video) else video)
                        .mapNotNull { format ->
                            val url = format.url ?: return@mapNotNull null
                            if (token == null) format else format.copy(url = "$url&pot=${java.net.URLEncoder.encode(token.streamingDataPoToken, "UTF-8")}")
                        }
                if (playable.isEmpty()) continue
                val headers =
                    if (token != null) {
                        mapOf("Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/")
                    } else {
                        emptyMap()
                    }
                return VideoFormats(playable, client.userAgent, headers, data.expiresInSeconds ?: DEFAULT_STREAM_TTL_SECONDS)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "video formats via ${client.clientName} failed")
            }
        }
        return null
    }

    suspend fun refreshAfterStreamRejection(): Boolean = bundle().cipherService.refreshAfterStreamRejection()

    internal fun failedStreamClients(
        videoId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Set<String> {
        val failures = streamClientFailures[videoId] ?: return emptySet()
        if ((nowMs - failures.failedAtMs) !in 0 until STREAM_CLIENT_FAILURE_TTL_MS) {
            streamClientFailures.remove(videoId, failures)
            return emptySet()
        }
        return failures.clientNames
    }

    private suspend fun bundle(): ExtractionBundle {
        val transport = YouTube.extractionTransport()
        currentBundle?.takeIf { it.transportGeneration == transport.generation }?.let { return it }
        return bundleMutex.withLock {
            val latestTransport = YouTube.extractionTransport()
            currentBundle?.takeIf { it.transportGeneration == latestTransport.generation }?.let { return@withLock it }
            try {
                currentBundle?.cipherService?.dispose()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.log(
                    com.metrolist.innertubex.InnerTubeLogEvent(
                        level = InnerTubeLogLevel.WARN,
                        tag = TAG,
                        message = "old cipher disposal failed",
                        details = mapOf("exceptionType" to (error::class.simpleName ?: "unknown")),
                    ),
                )
            }

            val remoteStore = RemotePlayerConfigStore(latestTransport.httpClient, configRepository, logger)
            val cipherService = YouTubeCipherService(latestTransport.httpClient, remoteStore, logger)
            val configParser =
                YtConfigParserImpl(
                    latestTransport.httpClient,
                    latestTransport.innerTube,
                    remoteStore,
                    logger,
                ).withEmbeddedConfigFallback()
            val extractor =
                InnerTubeExtractor(
                    configParser = configParser,
                    cipherService = cipherService,
                    innerTube = latestTransport.innerTube,
                    tokenProvider = tokenProvider,
                    logger = logger,
                )
            applicationContext?.let { ctx ->
                val bootstrapPrefs = ctx.getSharedPreferences("innertubex_player_bootstrap", Context.MODE_PRIVATE)
                extractor.setPlayerBootstrapCache(
                    read = { bootstrapPrefs.getString("snapshot", null) },
                    write = { snapshot -> bootstrapPrefs.edit().putString("snapshot", snapshot).apply() },
                )
            }
            ExtractionBundle(latestTransport.generation, cipherService, extractor, configParser).also { currentBundle = it }
        }
    }

    private val configRepository: PlayerConfigRepository by lazy {
        AndroidPlayerConfigRepository(requireNotNull(applicationContext) { "InnerTubeXPlayer is not initialized" })
    }

    private val poTokenGenerator: PoTokenGenerator by lazy {
        PoTokenGenerator(requireNotNull(applicationContext) { "InnerTubeXPlayer is not initialized" })
    }

    private val tokenProvider =
        object : TokenProvider {
            override val capabilities =
                TokenProviderCapabilities(
                    providers = setOf(PoTokenProviderKind.WEB_BOTGUARD),
                    usesWebView = true,
                )

            override suspend fun getPoToken(
                videoId: String,
                visitorData: String,
                cookie: String?,
            ): PoTokenResult? =
                poTokenGenerator.getWebClientPoToken(videoId, visitorData)?.let { token ->
                    PoTokenResult(
                        playerRequestToken = token.playerRequestPoToken,
                        streamingDataToken = token.streamingDataPoToken,
                        visitorData = visitorData,
                    )
                }

            override suspend fun close() {
                poTokenGenerator.close()
            }
        }

    private val logger =
        InnerTubeLogger { event ->
            val details = event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
            val message = event.message + details.takeUnless { event.details.isEmpty() }.orEmpty()
            when (event.level) {
                InnerTubeLogLevel.DEBUG -> Timber.tag(event.tag).d(message)
                InnerTubeLogLevel.INFO -> Timber.tag(event.tag).i(message)
                InnerTubeLogLevel.WARN -> Timber.tag(event.tag).w(message)
                InnerTubeLogLevel.ERROR -> Timber.tag(event.tag).e(message)
            }
        }

    class PlaybackData(
        val audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        val videoDetails: PlayerResponse.VideoDetails?,
        val playbackTracking: PlayerResponse.PlaybackTracking?,
        val format: PlayerResponse.StreamingData.Format,
        val streamUrl: String,
        val streamExpiresInSeconds: Int,
        val streamClient: String,
        val streamHeaders: Map<String, String>,
        val requireBoundedRange: Boolean,
        val rangeChunkSizeBytes: Long,
        val useRangeChunks: Boolean,
        val sabr: SabrBootstrap?,
    )

    private data class ExtractionBundle(
        val transportGeneration: Long,
        val cipherService: YouTubeCipherService,
        val extractor: InnerTubeExtractor,
        val configParser: YtConfigParser,
    )

    private data class FailedStreamClients(
        val clientNames: Set<String>,
        val failedAtMs: Long,
    )

    private class AndroidPlayerConfigRepository(context: Context) : PlayerConfigRepository {
        private val preferences = context.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)

        override val enabled: Boolean = true
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = preferences.getString("json", "").orEmpty()
            set(value) = preferences.edit().putString("json", value).apply()
        override var cachedAtMs: Long
            get() = preferences.getLong("cached_at_ms", 0L)
            set(value) = preferences.edit().putLong("cached_at_ms", value).apply()
        override var cachedSourceUrl: String
            get() = preferences.getString("source_url", "").orEmpty()
            set(value) = preferences.edit().putString("source_url", value).apply()
        override var cachedEtag: String
            get() = preferences.getString("etag", "").orEmpty()
            set(value) = preferences.edit().putString("etag", value).apply()

        private companion object {
            const val PLAYER_CONFIG_URL =
                "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
        }
    }

    internal fun YtConfigParser.withEmbeddedConfigFallback(): YtConfigParser =
        object : YtConfigParser by this {
            override suspend fun fetchConfig(
                videoId: String,
                useLoginCookies: Boolean,
            ) =
                try {
                    this@withEmbeddedConfigFallback.fetchConfig(videoId, useLoginCookies)
                } catch (_: IllegalStateException) {
                    this@withEmbeddedConfigFallback.fetchEmbeddedConfig(videoId, useLoginCookies = false)
                }
        }

    private fun AudioQuality.toInnerTubeX(): InnerTubeXAudioQuality =
        when (this) {
            AudioQuality.HIGH -> InnerTubeXAudioQuality.HIGH
            AudioQuality.LOW -> InnerTubeXAudioQuality.LOW
            AudioQuality.AUTO -> InnerTubeXAudioQuality.AUTO
        }

    private fun ExtractedStream.toPlaybackData(): PlaybackData {
        val metadata = mediaMetadata
        val tracking = playbackTracking
        val fullMimeType =
            if (codecs.isNullOrBlank()) {
                mimeType.orEmpty()
            } else {
                "${mimeType.orEmpty()}; codecs=\"$codecs\""
            }
        return PlaybackData(
            audioConfig =
                if (loudnessDb != null || perceptualLoudnessDb != null) {
                    PlayerResponse.PlayerConfig.AudioConfig(loudnessDb, perceptualLoudnessDb)
                } else {
                    null
                },
            videoDetails =
                metadata?.let {
                    PlayerResponse.VideoDetails(
                        videoId = videoId,
                        title = it.title,
                        author = it.author,
                        channelId = it.channelId.orEmpty(),
                        lengthSeconds = it.durationSeconds?.toString().orEmpty(),
                        musicVideoType = it.musicVideoType,
                        viewCount = it.viewCount,
                        thumbnail =
                            Thumbnails(
                                it.thumbnails.map { thumbnail ->
                                    Thumbnail(thumbnail.url, thumbnail.width, thumbnail.height)
                                },
                            ),
                    )
                },
            playbackTracking =
                tracking?.let {
                    PlayerResponse.PlaybackTracking(
                        videostatsPlaybackUrl =
                            it.playbackUrl?.let(PlayerResponse.PlaybackTracking::VideostatsPlaybackUrl),
                        videostatsWatchtimeUrl =
                            it.watchtimeUrl?.let(PlayerResponse.PlaybackTracking::VideostatsWatchtimeUrl),
                        atrUrl = null,
                    )
                },
            format =
                PlayerResponse.StreamingData.Format(
                    itag = itag,
                    url = audioUrl,
                    mimeType = fullMimeType,
                    bitrate = bitrate ?: 0,
                    width = null,
                    height = null,
                    contentLength = contentLengthBytes,
                    quality = "",
                    fps = null,
                    qualityLabel = null,
                    averageBitrate = bitrate,
                    audioQuality = null,
                    approxDurationMs = metadata?.durationSeconds?.times(1000)?.toString(),
                    audioSampleRate = sampleRate,
                    audioChannels = null,
                    loudnessDb = loudnessDb,
                    lastModified = null,
                    signatureCipher = null,
                    cipher = null,
                    audioTrack = null,
                ),
            streamUrl = audioUrl,
            streamExpiresInSeconds =
                expiresAt
                    ?.let { ((it.toEpochMilliseconds() - Clock.System.now().toEpochMilliseconds()) / 1000L).toInt() }
                    ?.coerceAtLeast(1)
                    ?: DEFAULT_STREAM_TTL_SECONDS,
            streamClient = clientName,
            streamHeaders = headers,
            requireBoundedRange = this.requireBoundedRange,
            rangeChunkSizeBytes = this.rangeChunkSizeBytes,
            useRangeChunks = this.useRangeChunks,
            sabr = sabrBootstrap,
        )
    }
}
