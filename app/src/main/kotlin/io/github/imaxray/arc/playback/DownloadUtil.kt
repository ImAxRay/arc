/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback

import io.github.imaxray.arc.constants.AudioQualityDownloadKey
import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import coil3.imageLoader
import io.github.imaxray.arc.arc.DownloadCovers
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.SongItem
import com.metrolist.innertubex.extraction.ContentHints
import io.github.imaxray.arc.constants.AudioQuality
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.AlbumEntity
import io.github.imaxray.arc.db.entities.FormatEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.di.DownloadCache
import io.github.imaxray.arc.di.PlayerCache
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.utils.ArcHttp
import io.github.imaxray.arc.utils.InnerTubeXPlayer
import io.github.imaxray.arc.utils.enumPreference
import io.github.imaxray.arc.playback.DownloadBatchTracker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadUtil
@Inject
constructor(
    @ApplicationContext private val context: Context,
    val database: MusicDatabase,
    val databaseProvider: DatabaseProvider,
    @DownloadCache val downloadCache: Cache,
    @PlayerCache val playerCache: Cache,
) {
    private val TAG = "DownloadUtil"
    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    private val downloadQuality by enumPreference(context, AudioQualityDownloadKey, AudioQuality.HIGH)
    private val songUrlCache = StreamUrlCache()
    private val streamHttpClient =
        ArcHttp.newBuilder()
            .proxy(YouTube.proxy)
            .proxyAuthenticator { _, response ->
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                } ?: response.request
            }
            .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadPreparations = Semaphore(4)
    private val artworkPrefetches = Semaphore(2)
    private val removedDuringInit = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var initialLoadDone = false

    internal val batchTracker = DownloadBatchTracker()
    val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            CacheDataSource
                .Factory()
                .setCache(playerCache)
                .setCacheWriteDataSinkFactory(null)
                .setUpstreamDataSourceFactory(
                    SabrAwareDataSource.Factory(OkHttpDataSource.Factory(streamHttpClient)),
                ),
        ) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")

            // Only a song cached whole is copied from the player's cache: the rest of a partial one could come as another file.
            if (playerCache.holdsWhole(mediaId)) {
                val whole = ContentMetadata.getContentLength(playerCache.getContentMetadata(mediaId))
                val begun = ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId))
                if (dataSpec.position == 0L || begun == whole) return@Factory dataSpec
            }
            val fromNetwork = { stream: CachedStreamUrl ->
                requireSameFile(downloadCache, mediaId, stream)
                dataSpec.withResolvedStream(stream).buildUpon().setKey("$mediaId-download").build()
            }

            songUrlCache[mediaId]?.let { return@Factory fromNetwork(it) }
            val cacheGeneration = songUrlCache.generation(mediaId)

            val playbackData = runBlocking(Dispatchers.IO) {
                val song = database.songEntity(mediaId)
                InnerTubeXPlayer.playerResponseForPlayback(
                    mediaId,
                    audioQuality = downloadQuality,
                    mobileQuality = downloadQuality,
                    connectivityManager = connectivityManager,
                    contentHints = ContentHints(
                        isExplicit = song?.explicit,
                        isUploaded = song?.isUploaded,
                    ),
                    allowBoundedRange = false,
                    allowSabr = true,
                )
            }.getOrThrow()
            val format = playbackData.format

            val actualContentLength =
                if (playbackData.sabr != null) {
                    format.contentLength?.takeIf { it > 0L } ?: playbackData.sabr.contentLengthBytes
                } else format.contentLength?.takeIf { it > 0L } ?: run {
                    val request = okhttp3.Request.Builder()
                        .get()
                        .url(playbackData.streamUrl)
                        .apply {
                            playbackData.streamHeaders.forEach { (name, value) ->
                                header(name, value)
                            }
                        }
                        .header("Range", "bytes=0-0")
                        .build()
                    try {
                        streamHttpClient.newCall(request).execute().use { response ->
                            downloadContentLength(
                                statusCode = response.code,
                                contentRange = response.header("Content-Range"),
                                contentLength = response.header("Content-Length"),
                            )
                        }
                    } catch (_: IOException) {
                        null
                    }
                }

            database.query {
                if (actualContentLength != null) {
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
                            contentLength = actualContentLength,
                            loudnessDb = playbackData.audioConfig?.loudnessDb,
                            perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                            playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                        ),
                    )
                } else {
                    deleteFormat(mediaId)
                }

                // Metadata registration only — dateDownload is intentionally NOT set here.
                // It belongs solely to onDownloadChanged()'s STATE_COMPLETED branch below,
                // which only fires once the download has actually finished. Setting it here
                // (at URL-resolve time, i.e. the moment the download merely *starts*) would
                // mark the song as "cached" before a single byte is written.
                val existing = getSongByIdBlocking(mediaId)?.song
                val updatedSong = existing ?: SongEntity(
                    id = mediaId,
                    title = playbackData.videoDetails?.title ?: "Unknown",
                    duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
                    thumbnailUrl = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url,
                    dateDownload = null,
                    isDownloaded = false
                )

                upsert(updatedSong)
            }

            // googlevideo throttles unbounded requests to roughly playback speed; a range param covering
            // the whole file lets the download run at full speed.
            val streamUrl =
                if (playbackData.sabr == null && actualContentLength != null && "&range=" !in playbackData.streamUrl) {
                    "${playbackData.streamUrl}&range=0-${actualContentLength - 1}"
                } else {
                    playbackData.streamUrl
                }

            songUrlCache.put(
                mediaId = mediaId,
                url = streamUrl,
                requestHeaders = playbackData.streamHeaders,
                clientName = playbackData.streamClient,
                expiresInSeconds = playbackData.streamExpiresInSeconds,
                requireBoundedRange = playbackData.requireBoundedRange,
                rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                useRangeChunks = playbackData.useRangeChunks,
                sabr = playbackData.sabr,
                expectedGeneration = cacheGeneration,
            )
            fromNetwork(
                CachedStreamUrl(
                    url = streamUrl,
                    requestHeaders = playbackData.streamHeaders,
                    clientName = playbackData.streamClient,
                    requireBoundedRange = playbackData.requireBoundedRange,
                    rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                    useRangeChunks = playbackData.useRangeChunks,
                    sabr = playbackData.sabr,
                ),
            )
        }

    val downloadNotificationHelper =
        DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

    @OptIn(DelicateCoroutinesApi::class)
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            databaseProvider,
            downloadCache,
            dataSourceFactory,
            Executor(Runnable::run)
        ).apply {
            maxParallelDownloads = 3
            addListener(
                object : DownloadManager.Listener {
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?,
                    ) {
                        if (download.state == Download.STATE_FAILED && finalException.isExpiredStreamError()) {
                            songUrlCache.invalidate(download.request.id)
                        }
                        if (download.state == Download.STATE_FAILED && generateSequence<Throwable>(finalException) { it.cause }.any { it is OtherFileCachedException }) {
                            scope.launch {
                                downloadCache.removeResource(download.request.id)
                                DownloadService.sendAddDownload(context, ExoDownloadService::class.java, download.request, false)
                            }
                        }

                        when (download.state) {
                            Download.STATE_QUEUED,
                            Download.STATE_DOWNLOADING,
                            Download.STATE_RESTARTING -> batchTracker.onActive(download.request.id)
                            Download.STATE_COMPLETED -> batchTracker.onCompleted(download.request.id)
                            Download.STATE_FAILED -> batchTracker.onFailed(download.request.id)
                            Download.STATE_STOPPED,
                            Download.STATE_REMOVING -> batchTracker.drop(download.request.id)
                        }
                        batchTracker.resetIfFinished(downloadManager.currentDownloads.isNotEmpty())

                        downloads.update { map ->
                            map.toMutableMap().apply {
                                set(download.request.id, download)
                            }
                        }

                        scope.launch {
                            when (download.state) {
                                Download.STATE_COMPLETED -> {
                                    removeFromPlayerCache(download.request.id)
                                    database.updateDownloadedInfo(download.request.id, true, LocalDateTime.now())
                                    database.getSongByIdBlocking(download.request.id)?.song?.thumbnailUrl?.let {
                                        DownloadCovers.keep(context, it)
                                    }
                                }
                                Download.STATE_FAILED,
                                Download.STATE_STOPPED,
                                Download.STATE_REMOVING -> {
                                    database.updateDownloadedInfo(download.request.id, false, null)
                                }
                                else -> {
                                }
                            }
                        }
                    }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download,
                    ) {
                        val downloadId = download.request.id
                        songUrlCache.invalidate(downloadId)
                        batchTracker.drop(downloadId)
                        batchTracker.resetIfFinished(downloadManager.currentDownloads.isNotEmpty())
                        if (!initialLoadDone) {
                            removedDuringInit.add(downloadId)
                        }

                        scope.launch {
                            runCatching {
                                database.updateDownloadedInfo(downloadId, false, null)
                            }.onSuccess {
                                downloads.update { map ->
                                    map.toMutableMap().apply {
                                        remove(downloadId)
                                    }
                                }
                                Timber.tag(TAG).d("Successfully removed download $downloadId from in-memory map")
                            }.onFailure { error ->
                                Timber.tag(TAG).e(error, "Failed to update database for removed download $downloadId, keeping in-memory entry")
                            }
                        }
                    }

                    override fun onIdle(downloadManager: DownloadManager) {
                        batchTracker.resetIfFinished(downloadManager.currentDownloads.isNotEmpty())
                    }
                }
            )
        }

    init {
        scope.launch {
            val result = mutableMapOf<String, Download>()
            runCatching {
                downloadManager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        result[download.request.id] = download
                        if (download.state == Download.STATE_QUEUED ||
                            download.state == Download.STATE_DOWNLOADING ||
                            download.state == Download.STATE_RESTARTING
                        ) {
                            batchTracker.onActive(download.request.id)
                        }
                    }
                }
            }.onFailure { error ->
                Timber.tag(TAG).e(error, "Failed to load initial download index")
            }
            downloads.update { current ->
                buildMap(result.size + current.size) {
                    result.forEach { (id, download) ->
                        if (id !in removedDuringInit) put(id, download)
                    }
                    putAll(current)
                }
            }
            initialLoadDone = true
            removedDuringInit.clear()
            result.values
                .filter { it.state == Download.STATE_COMPLETED }
                .forEach { removeFromPlayerCache(it.request.id) }
            runCatching { dropMuxedStopgapCopies(result.values) }
                .onFailure { Timber.tag(TAG).w(it, "Failed to drop muxed stopgap copies") }
            // Fills in covers for songs downloaded before they were kept, and drops removed songs' covers.
            // Over mobile data only Coil's disk cache is used, so a big library doesn't fetch hundreds of covers there.
            delay(8_000)
            val coverUrls =
                downloads.value.values
                    .filter { it.state == Download.STATE_COMPLETED }
                    .mapNotNull { database.getSongByIdBlocking(it.request.id)?.song?.thumbnailUrl }
            runCatching { DownloadCovers.sync(context, coverUrls, network = !connectivityManager.isActiveNetworkMetered) }
                .onFailure { Timber.tag(TAG).w(it, "Failed to sync download covers") }
        }
    }

    fun getDownload(songId: String): Flow<Download?> = downloads.map { it[songId] }

    fun download(song: Song) = download(song.toMediaMetadata())

    fun download(song: SongItem) = download(song.toMediaMetadata())

    fun download(mediaMetadata: MediaMetadata) {
        if (io.github.imaxray.arc.arc.isOwnFile(mediaMetadata.id)) return
        if (!shouldPrepareDownload(downloads.value[mediaMetadata.id]?.state)) return
        batchTracker.track(mediaMetadata.id)

        scope.launch {
            val albumArtwork =
                downloadPreparations.withPermit {
                    if (!shouldPrepareDownload(downloads.value[mediaMetadata.id]?.state)) {
                        batchTracker.drop(mediaMetadata.id)
                        return@withPermit null
                    }

                    mediaMetadata.album?.let { album ->
                        if (database.albumEntity(album.id) == null) {
                            database.insert(
                                AlbumEntity(
                                    id = album.id,
                                    title = album.title,
                                    thumbnailUrl = mediaMetadata.thumbnailUrl,
                                    songCount = 0,
                                    duration = 0,
                                ),
                            )
                        }
                    }

                    val existing = database.getSongByIdBlocking(mediaMetadata.id)
                    if (existing == null) {
                        database.insert(mediaMetadata)
                    } else {
                        database.update(
                            existing,
                            mediaMetadata,
                            overwriteTitle = false,
                            overwriteArtists = false,
                        )
                    }

                    if (!shouldPrepareDownload(downloadManager.downloadIndex.getDownload(mediaMetadata.id)?.state)) {
                        batchTracker.drop(mediaMetadata.id)
                        return@withPermit null
                    }

                    val request =
                        DownloadRequest
                            .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                            .setCustomCacheKey(mediaMetadata.id)
                            .setData(mediaMetadata.title.toByteArray())
                            .build()
                    runCatching {
                        DownloadService.sendAddDownload(
                            context,
                            ExoDownloadService::class.java,
                            request,
                            false,
                        )
                    }.onFailure { error ->
                        batchTracker.drop(mediaMetadata.id)
                        Timber.tag(TAG).w(error, "Failed to queue download for ${mediaMetadata.id}")
                        return@withPermit null
                    }

                    database.getSongByIdBlocking(mediaMetadata.id)?.album?.thumbnailUrl ?: ""
                } ?: return@launch

            val artworkUrls = downloadArtworkUrls(mediaMetadata.thumbnailUrl, albumArtwork.ifBlank { null })
            if (artworkUrls.isEmpty()) return@launch
            artworkPrefetches.withPermit {
                artworkUrls.forEach { artworkUrl ->
                    runCatching {
                        context.imageLoader.execute(
                            ImageRequest
                                .Builder(context)
                                .data(artworkUrl)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .networkCachePolicy(CachePolicy.ENABLED)
                                .build(),
                        )
                    }
                }
            }
        }
    }

    fun download(songId: String) {
        scope.launch {
            val song =
                database.getSongByIdBlocking(songId) ?: run {
                    delay(100)
                    database.getSongByIdBlocking(songId)
                }
            song?.let { download(it) }
        }
    }

    fun release() {
        scope.cancel()
    }

    // Some songs once fell back to the muxed 360p file (itag 18); fetch those again at the chosen quality.
    private fun dropMuxedStopgapCopies(downloaded: Collection<Download>) {
        val prefs = context.getSharedPreferences("arc_stream_fixes", Context.MODE_PRIVATE)
        if (prefs.getBoolean("itag18_dropped", false)) return
        fun muxed(cache: Cache, key: String) =
            ContentMetadata.getRedirectedUri(cache.getContentMetadata(key))?.getQueryParameter("itag") == "18"
        playerCache.keys.toList().filter { muxed(playerCache, it) }.forEach(playerCache::removeResource)
        downloaded.filter { it.state == Download.STATE_COMPLETED && muxed(downloadCache, it.request.id) }.forEach { download ->
            downloadCache.removeResource(download.request.id)
            DownloadService.sendAddDownload(context, ExoDownloadService::class.java, download.request, false)
        }
        prefs.edit().putBoolean("itag18_dropped", true).apply()
    }

    private fun removeFromPlayerCache(songId: String) {
        runCatching { playerCache.removeResource(songId) }
            .onFailure { Timber.tag(TAG).w(it, "Failed to remove downloaded song $songId from player cache") }
    }

    private fun Throwable?.isExpiredStreamError(): Boolean {
        var current = this
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException &&
                (current.responseCode == 403 || current.responseCode == 410 || current.responseCode == 416)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}

internal fun shouldPrepareDownload(downloadState: Int?): Boolean = downloadState != Download.STATE_COMPLETED

internal fun downloadArtworkUrls(
    songArtwork: String?,
    albumArtwork: String?,
): List<String> = listOfNotNull(songArtwork, albumArtwork).filter(String::isNotBlank).distinct()

internal fun downloadContentLength(
    statusCode: Int,
    contentRange: String?,
    contentLength: String?,
): Long? {
    val rangePattern =
        when (statusCode) {
            206 -> PARTIAL_CONTENT_RANGE
            416 -> UNSATISFIED_CONTENT_RANGE
            else -> null
        }
    if (rangePattern != null) {
        return contentRange
            ?.trim()
            ?.let(rangePattern::matchEntire)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    }
    return if (statusCode == 200) contentLength?.toLongOrNull()?.takeIf { it > 0L } else null
}

private val PARTIAL_CONTENT_RANGE = Regex("""bytes\s+0-0/(\d+)""", RegexOption.IGNORE_CASE)
private val UNSATISFIED_CONTENT_RANGE = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)
