package io.github.imaxray.arc.playback

import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.util.Log
import android.util.LruCache
import androidx.core.net.toUri
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import io.github.imaxray.arc.innertube.YouTube
import com.metrolist.innertubex.extraction.ContentHints
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.AddonStreams
import io.github.imaxray.arc.arc.DeviceMusic
import io.github.imaxray.arc.arc.DriveMusic
import io.github.imaxray.arc.arc.PlaySources
import io.github.imaxray.arc.arc.UntitledMusic
import io.github.imaxray.arc.arc.vinyl.VinylTapProcessor
import io.github.imaxray.arc.constants.AudioQuality
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.playback.PlaybackSource
import io.github.imaxray.arc.playback.SourceOrder
import io.github.imaxray.arc.db.entities.FormatEntity
import io.github.imaxray.arc.eq.audio.CustomEqualizerAudioProcessor
import io.github.imaxray.arc.playback.audio.SilenceDetectorAudioProcessor
import io.github.imaxray.arc.playback.audio.VolumeNormalizationAudioProcessor
import io.github.imaxray.arc.utils.InnerTubeXPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.IOException

/** Builds the data source, media source and renderer factories for [MusicService]'s players. */
internal class PlaybackMediaFactories(
    private val context: Context,
    private val database: MusicDatabase,
    private val downloadCache: Cache,
    private val playerCache: Cache,
    private val songUrlCache: StreamUrlCache,
    private val bypassCacheForQualityChange: MutableSet<String>,
    private val loudnessByMediaId: LruCache<String, Pair<Double?, Double?>>,
    private val currentStreamClient: MutableStateFlow<String?>,
    private val addonStreams: AddonStreams,
    private val host: Host,
) {
    interface Host {
        val audioQuality: AudioQuality
        val mobileAudioQuality: AudioQuality
        val connectivityManager: ConnectivityManager
        val usbBitPerfectEnabled: Boolean

        fun recoverSong(mediaId: String, playbackData: InnerTubeXPlayer.PlaybackData? = null)

        fun applyGain(processor: VolumeNormalizationAudioProcessor, mediaId: String?)
    }

    private val httpDataSource by lazy {
        DefaultDataSource.Factory(
            context,
            BoundedRangeDataSource.Factory(
                OkHttpDataSource.Factory(
                    OkHttpClient
                        .Builder()
                        .connectionPool(okhttp3.ConnectionPool(8, 5, java.util.concurrent.TimeUnit.MINUTES))
                        .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
                        .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                        .retryOnConnectionFailure(true)
                        .proxy(YouTube.proxy)
                        .proxyAuthenticator { _, response ->
                            YouTube.proxyAuth?.let { auth ->
                                response.request
                                    .newBuilder()
                                    .header("Proxy-Authorization", auth)
                                    .build()
                            } ?: response.request
                        }.build(),
                ),
            ),
        )
    }

    // Downloads, then the song cache, then the network: a song whose start is on disk plays from it at once, and its
    // stream address is only looked up for the bytes that aren't (after BitChord's AudioCache).
    private fun createCacheDataSource(upstream: DataSource.Factory): CacheDataSource.Factory =
        CacheDataSource
            .Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(
                CacheDataSource
                    .Factory()
                    .setCache(playerCache)
                    .setUpstreamDataSourceFactory(upstream),
            ).setCacheWriteDataSinkFactory(null)
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)

    private val untitledDataSource by lazy {
        ResolvingDataSource.Factory(httpDataSource) { dataSpec ->
            val mediaId = dataSpec.key ?: dataSpec.uri.toString()
            dataSpec.withUri(runBlocking(Dispatchers.IO) { io.github.imaxray.arc.arc.UntitledMusic.streamUrl(context, mediaId) }.toUri())
        }
    }

    private fun rememberLoudness(mediaId: String, loudnessDb: Double?, perceptualLoudnessDb: Double?) {
        if (loudnessDb != null || perceptualLoudnessDb != null) loudnessByMediaId.put(mediaId, loudnessDb to perceptualLoudnessDb)
    }

    fun createDataSourceFactory(warming: Boolean): DataSource.Factory {
        val network = ResolvingDataSource.Factory(SabrAwareDataSource.Factory(httpDataSource)) { dataSpec ->
            val rawKey = dataSpec.key ?: error("No media id")
            val mediaId = addonStreams.extractMediaId(rawKey)
            if (!warming) Timber.tag("ArcStart").i("$mediaId needs the network from byte ${dataSpec.position} (${dataSpec.length} bytes)")
            val addonKey = rawKey.startsWith(AddonStreams.CACHE_KEY_PREFIX)
            // under an add-on's key only that add-on may continue the song: another one's file would not line up
            val owner = if (addonKey) addonStreams.addonOf(rawKey) else null
            if ((addonKey && owner != null) || (!addonKey && addonStreams.isStrictOnly)) {
                when (val addon = addonStreams.resolve(mediaId, dataSpec, askAgain = addonKey, only = owner?.base, warming = warming)) {
                    is AddonStreams.Resolution.Matched -> {
                        if (!warming) currentStreamClient.value = "ADDON:${addon.addonName}"
                        return@Factory addon.dataSpec
                    }

                    is AddonStreams.Resolution.Missed -> {
                        if (addon.strictOnly) {
                            throw PlaybackException(
                                "Add-on only: ${addon.reason}",
                                null,
                                PlaybackException.ERROR_CODE_REMOTE_ERROR,
                            )
                        }
                    }

                    AddonStreams.Resolution.Disabled -> Unit
                }
            }
            // The add-on's bytes are cached under this key: YouTube's bytes after them would break the song. The
            // player's error handling drops the add-on cache and plays the song again from YouTube.
            if (addonKey) {
                Log.w("ArcAddons", "$mediaId: add-on lost at byte ${dataSpec.position}")
                throw IOException("Add-on stream unavailable")
            }
            if (bypassCacheForQualityChange.contains(mediaId)) {
                Timber.tag(TAG).i("BYPASSING CACHE for $mediaId due to quality change")
            } else {
                if (DriveMusic.isDriveSong(mediaId)) {
                    val token = runBlocking { DriveMusic.streamToken(context) }
                    return@Factory dataSpec.buildUpon()
                        .setUri(DriveMusic.mediaUrl(mediaId).toUri())
                        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + ("Authorization" to "Bearer $token"))
                        .build()
                }

                songUrlCache[mediaId]?.let { cachedStream ->
                    if (!warming) Timber.tag("ArcStart").i("$mediaId from a remembered stream address at ${dataSpec.position}")
                    host.recoverSong(mediaId)
                    if (!warming) currentStreamClient.value = cachedStream.clientName
                    requireSameFile(playerCache, rawKey, cachedStream)
                    return@Factory dataSpec.withResolvedStream(cachedStream)
                }
            }


            val cacheGeneration = songUrlCache.generation(mediaId)
            Timber.tag(TAG).i("FETCHING STREAM: $mediaId | quality=${host.audioQuality}")
            val fetchStarted = android.os.SystemClock.elapsedRealtime()
            val playbackData =
                runBlocking(Dispatchers.IO) {
                    val song = database.songEntity(mediaId)
                    InnerTubeXPlayer.playerResponseForPlayback(
                        mediaId,
                        audioQuality = host.audioQuality,
                        mobileQuality = host.mobileAudioQuality,
                        connectivityManager = host.connectivityManager,
                        contentHints = ContentHints(
                            isExplicit = song?.explicit,
                            isUploaded = song?.isUploaded,
                        ),
                        allowSabr = true,
                    )
                }.getOrElse { throwable ->
                    when (throwable) {
                        is PlaybackException -> {
                            throw throwable
                        }

                        is java.net.ConnectException, is java.net.UnknownHostException -> {
                            throw PlaybackException(
                                context.getString(R.string.error_no_internet),
                                throwable,
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            )
                        }

                        is java.net.SocketTimeoutException -> {
                            throw PlaybackException(
                                context.getString(R.string.error_timeout),
                                throwable,
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            )
                        }

                        else -> {
                            throw PlaybackException(
                                context.getString(R.string.error_unknown),
                                throwable,
                                PlaybackException.ERROR_CODE_REMOTE_ERROR,
                            )
                        }
                    }
                }

            if (!warming) Timber.tag("ArcStart").i("$mediaId stream address fetched in ${android.os.SystemClock.elapsedRealtime() - fetchStarted} ms")
            val nonNullPlayback =
                requireNotNull(playbackData) {
                    context.getString(R.string.error_unknown)
                }
            run {
                val format = nonNullPlayback.format
                val loudnessDb = nonNullPlayback.audioConfig?.loudnessDb
                val perceptualLoudnessDb = nonNullPlayback.audioConfig?.perceptualLoudnessDb

                Timber
                    .tag(TAG)
                    .d("Storing format for $mediaId with loudnessDb: $loudnessDb, perceptualLoudnessDb: $perceptualLoudnessDb")
                if (loudnessDb == null && perceptualLoudnessDb == null) {
                    Timber.tag(TAG).w("No loudness data available from YouTube for video: $mediaId")
                }
                rememberLoudness(mediaId, loudnessDb, perceptualLoudnessDb)

                format.contentLength?.let { contentLength ->
                    database.query {
                        upsert(
                            FormatEntity(
                                id = mediaId,
                                itag = format.itag,
                                mimeType = format.mimeType.substringBefore(";"),
                                codecs =
                                    format.mimeType
                                        .substringAfter("codecs=", missingDelimiterValue = "")
                                        .substringBefore(";")
                                        .trim()
                                        .removeSurrounding("\""),
                                bitrate = format.bitrate,
                                sampleRate = format.audioSampleRate,
                                contentLength = contentLength,
                                loudnessDb = loudnessDb,
                                perceptualLoudnessDb = perceptualLoudnessDb,
                                playbackUrl = nonNullPlayback.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
                            ),
                        )
                    }
                } ?: Timber.tag(TAG).w("Skipping format persistence without content length for $mediaId")
                host.recoverSong(mediaId, nonNullPlayback)

                if (bypassCacheForQualityChange.remove(mediaId)) {
                    Timber.tag(TAG).d("Cleared bypass cache flag for $mediaId after fresh fetch")
                }

                val streamUrl = nonNullPlayback.streamUrl
                if (!warming) currentStreamClient.value = nonNullPlayback.streamClient

                songUrlCache.put(
                    mediaId = mediaId,
                    url = streamUrl,
                    requestHeaders = nonNullPlayback.streamHeaders,
                    clientName = nonNullPlayback.streamClient,
                    expiresInSeconds = nonNullPlayback.streamExpiresInSeconds,
                    requireBoundedRange = nonNullPlayback.requireBoundedRange,
                    rangeChunkSizeBytes = nonNullPlayback.rangeChunkSizeBytes,
                    useRangeChunks = nonNullPlayback.useRangeChunks,
                    sabr = nonNullPlayback.sabr,
                    expectedGeneration = cacheGeneration,
                )

                val stream =
                    CachedStreamUrl(
                        url = streamUrl,
                        requestHeaders = nonNullPlayback.streamHeaders,
                        clientName = nonNullPlayback.streamClient,
                        requireBoundedRange = nonNullPlayback.requireBoundedRange,
                        rangeChunkSizeBytes = nonNullPlayback.rangeChunkSizeBytes,
                        useRangeChunks = nonNullPlayback.useRangeChunks,
                        sabr = nonNullPlayback.sabr,
                    )
                requireSameFile(playerCache, rawKey, stream)
                return@Factory dataSpec.withResolvedStream(stream)
            }
        }
        return ResolvingDataSource.Factory(createCacheDataSource(network)) { dataSpec ->
            val rawKey = dataSpec.key ?: error("No media id")
            val mediaId = addonStreams.extractMediaId(rawKey)
            val isLocalOrExternal =
                DeviceMusic.isDeviceSong(mediaId) ||
                    DriveMusic.isDriveSong(mediaId) ||
                    UntitledMusic.isUntitledSong(mediaId)
            val resolvedSpec =
                if (!isLocalOrExternal && addonStreams.isEnabled) {
                    val cachedKey = addonStreams.cacheKeysFor(mediaId).firstOrNull { playerCache.isCached(it, 0, START_BYTES) }
                    var addonKey = cachedKey
                    var why: String? = null
                    val matches = { limit: Int? ->
                        when (val found = addonStreams.resolve(mediaId, dataSpec, limit, warming = warming)) {
                            is AddonStreams.Resolution.Matched -> found.dataSpec.key.also { addonKey = it } != null
                            is AddonStreams.Resolution.Missed -> false.also { why = found.reason }
                            AddonStreams.Resolution.Disabled -> false
                        }
                    }
                    val online = host.connectivityManager.activeNetwork != null
                    val source =
                        SourceOrder.pick(
                            strictOnly = addonStreams.isStrictOnly,
                            downloaded = downloadCache.isCached(mediaId, 0, START_BYTES),
                            downloadsAt = addonStreams.downloadsAt,
                            addonCached = cachedKey != null,
                            online = online,
                            addonMatches = matches,
                        )
                    // add-ons only: pick doesn't ask, and without a match the network resolver reports the miss
                    if (source == PlaybackSource.ADDONS && addonKey == null) matches(null)
                    val key = addonKey.takeIf { source == PlaybackSource.ADDONS }
                    if (!warming && dataSpec.position == 0L) {
                        val addon = key?.let { addonStreams.addonOf(it) }
                        val cached = key != null && key == cachedKey
                        PlaySources.set(mediaId, PlaySources.Source(source, addon?.name, cached, offline = !online, why = why.takeIf { key == null }, base = addon?.base))
                        Timber.tag("ArcStart").i("$mediaId plays from $source${if (cached) " (cached)" else ""}${why?.let { " ($it)" }.orEmpty()}")
                    }
                    if (key != null) dataSpec.buildUpon().setKey(key).build() else dataSpec
                } else {
                    dataSpec
                }
            val cacheKey = resolvedSpec.key ?: mediaId
            if (!warming && resolvedSpec.position == 0L) {
                if (loudnessByMediaId[mediaId] == null) {
                    val storedFormat = runBlocking(Dispatchers.IO) { database.format(mediaId).first() }
                    rememberLoudness(mediaId, storedFormat?.loudnessDb, storedFormat?.perceptualLoudnessDb)
                }
                if (downloadCache.isCached(cacheKey, 0, START_BYTES) || playerCache.isCached(cacheKey, 0, START_BYTES)) {
                    Timber.tag("ArcStart").i("$cacheKey starts from the cache")
                    host.recoverSong(mediaId)
                }
            }
            resolvedSpec
        }
    }

    fun createMediaSourceFactory() =
        DefaultMediaSourceFactory(
            DeviceFileDataSource.Factory(context, createDataSourceFactory(warming = false), untitledDataSource),
            object : ExtractorsFactory {
                // MP3 and AAC files without a seek index can still be seeked, by estimating where a time falls
                private val anyFormat = androidx.media3.extractor.DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)

                override fun createExtractors() = arrayOf(MatroskaExtractor(), FragmentedMp4Extractor(), Mp4Extractor())

                // YouTube streams come only as WebM or MP4; files on the phone in any format
                override fun createExtractors(
                    uri: android.net.Uri,
                    responseHeaders: Map<String, List<String>>,
                ): Array<androidx.media3.extractor.Extractor> {
                    val type = responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value?.firstOrNull().orEmpty()
                    val youTube = !DeviceMusic.isDeviceSong(uri.toString()) && (type.contains("webm") || type.contains("mp4"))
                    return if (youTube) createExtractors() else anyFormat.createExtractors(uri, responseHeaders)
                }
            },
        )

    fun createRenderersFactory(
        normalizationProcessor: VolumeNormalizationAudioProcessor,
        eqProcessor: CustomEqualizerAudioProcessor,
        silenceProcessor: SilenceDetectorAudioProcessor,
        vinylTap: VinylTapProcessor,
    ) = object : DefaultRenderersFactory(context) {
        override fun buildAudioRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            audioSink: AudioSink,
            eventHandler: Handler,
            eventListener: AudioRendererEventListener,
            out: ArrayList<Renderer>,
        ) {
            super.buildAudioRenderers(
                context,
                extensionRendererMode,
                mediaCodecSelector,
                enableDecoderFallback,
                audioSink,
                eventHandler,
                eventListener,
                out,
            )
            val coreRendererIndex = out.indexOfFirst { it is MediaCodecAudioRenderer }
            if (coreRendererIndex == -1) return
            out[coreRendererIndex] =
                object : MediaCodecAudioRenderer(
                    context,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    eventHandler,
                    eventListener,
                    audioSink,
                ) {
                    // stream offset -> song, so the gain switches with the audio itself instead of on the later song-change callback
                    private val songByOffset = object : LinkedHashMap<Long, String?>() {
                        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, String?>?) = size > 8
                    }

                    override fun onStreamChanged(
                        formats: Array<Format>,
                        startPositionUs: Long,
                        offsetUs: Long,
                        mediaPeriodId: MediaSource.MediaPeriodId,
                    ) {
                        songByOffset[offsetUs] = runCatching {
                            val window = timeline.getPeriodByUid(mediaPeriodId.periodUid, Timeline.Period()).windowIndex
                            timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId
                        }.getOrNull()
                        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
                    }

                    override fun onOutputStreamOffsetUsChanged(outputStreamOffsetUs: Long) {
                        super.onOutputStreamOffsetUsChanged(outputStreamOffsetUs)
                        host.applyGain(normalizationProcessor, songByOffset[outputStreamOffsetUs])
                    }

                    override fun getCodecOperatingRateV23(
                        targetPlaybackSpeed: Float,
                        format: Format,
                        streamFormats: Array<Format>,
                    ): Float =
                        super.getCodecOperatingRateV23(
                            if (targetPlaybackSpeed in 0.95f..1.05f) 1f else targetPlaybackSpeed,
                            format,
                            streamFormats,
                        )
                }
        }

        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ) = io.github.imaxray.arc.arc.snippet.SnippetClockSink(
            DefaultAudioSink
            .Builder(context)
            .setEnableFloatOutput(enableFloatOutput || host.usbBitPerfectEnabled)
            .setEnableAudioTrackPlaybackParams(true)
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    arrayOf(
                        normalizationProcessor,
                        eqProcessor,
                        silenceProcessor,
                        vinylTap,
                    ),
                    SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                    SonicAudioProcessor(),
                ),
            ).build(),
            { vinylTap.isCurrentPlayer() },
        )
    }
    private companion object {
        const val TAG = "MusicService"
        const val START_BYTES = 64 * 1024L
    }
}
