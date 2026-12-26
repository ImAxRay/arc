/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import com.metrolist.innertubex.sabr.SabrBootstrap

internal data class CachedStreamUrl(
    val url: String,
    val requestHeaders: Map<String, String>,
    val clientName: String,
    val requireBoundedRange: Boolean = false,
    val rangeChunkSizeBytes: Long = 0L,
    val useRangeChunks: Boolean = false,
    val sabr: SabrBootstrap? = null,
)

internal fun isGoogleVideoHost(url: String): Boolean {
    val host = url.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase()
    return host == "googlevideo.com" || host.endsWith(".googlevideo.com")
}

internal fun DataSpec.withResolvedStream(stream: CachedStreamUrl): DataSpec {
    if (stream.sabr != null) return buildUpon().setUri(sabrAddress(stream.sabr)).setCustomData(stream.sabr).build()
    val resolved =
        withUri(stream.url.toUri())
            .withRequestHeaders(httpRequestHeaders + stream.requestHeaders)
    // googlevideo.com streams are chunked transparently by BoundedRangeDataSource so CacheDataSource
    // always receives the true Content-Range document size instead of truncating exo_len to one chunk.
    if (isGoogleVideoHost(stream.url)) return resolved
    if ((!stream.requireBoundedRange && !stream.useRangeChunks) || stream.rangeChunkSizeBytes <= 0L) {
        return resolved
    }
    val boundedLength =
        if (length == C.LENGTH_UNSET.toLong()) {
            stream.rangeChunkSizeBytes
        } else {
            minOf(length, stream.rangeChunkSizeBytes)
        }
    return resolved.subrange(0, boundedLength)
}

/**
 * The cache holds part of a song as another file than the one now streaming, such as WebM where AAC comes. The two can't
 * be joined. A missing file, so the player doesn't retry the read; [PlaybackErrorHandler] drops the cached part and starts over.
 */
internal class OtherFileCachedException(mediaId: String, cached: Long, streamed: Long) :
    java.io.FileNotFoundException("$mediaId is cached from a file of $cached bytes, the stream's has $streamed")

/** The size of the whole file, when the stream says it. */
internal val CachedStreamUrl.totalBytes: Long?
    get() =
        sabr?.contentLengthBytes ?: url.takeIf(::isGoogleVideoHost)?.let { sizeIn(it.toUri()) }

private fun sizeIn(address: Uri): Long? = address.getQueryParameter("clen")?.toLongOrNull()

/** Names the file's size like YouTube's own links, since the cache keeps the address with the bytes. */
private fun sabrAddress(sabr: SabrBootstrap): Uri = "sabr://${sabr.videoId}?clen=${sabr.contentLengthBytes ?: ""}".toUri()

/** Throws when [cache] has bytes of [mediaId] that [stream] can't continue. */
internal fun requireSameFile(cache: Cache, mediaId: String, stream: CachedStreamUrl) {
    val about = cache.getContentMetadata(mediaId)
    // a start loaded ahead has no length stored, only the address it came from
    val cached = ContentMetadata.getContentLength(about).takeIf { it > 0 } ?: ContentMetadata.getRedirectedUri(about)?.takeIf { it.isHierarchical }?.let(::sizeIn) ?: return
    val streamed = stream.totalBytes ?: return
    if (cached != streamed && cache.getCachedSpans(mediaId).isNotEmpty()) throw OtherFileCachedException(mediaId, cached, streamed)
}

/** Whether every byte of [mediaId] is in the cache. */
internal fun Cache.holdsWhole(mediaId: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(mediaId))
    return length > 0 && isCached(mediaId, 0, length)
}

internal class StreamUrlCache(
    private val maxEntries: Int = 500,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(
        val stream: CachedStreamUrl,
        val expiresAtMillis: Long,
    )

    private val entries =
        object : LinkedHashMap<String, Entry>(0, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
                size > maxEntries
        }
    private val generations = HashMap<String, Long>()

    init {
        require(maxEntries > 0) { "maxEntries must be greater than zero" }
    }

    operator fun get(mediaId: String): CachedStreamUrl? =
        synchronized(entries) {
            val entry = entries[mediaId] ?: return@synchronized null
            if (entry.expiresAtMillis <= currentTimeMillis()) {
                entries.remove(mediaId)
                advanceGeneration(mediaId)
                null
            } else {
                entry.stream
            }
        }

    fun clientName(mediaId: String): String? =
        synchronized(entries) { entries[mediaId]?.stream?.clientName }

    fun generation(mediaId: String): Long =
        synchronized(entries) { generations[mediaId] ?: 0L }

    fun put(
        mediaId: String,
        url: String,
        requestHeaders: Map<String, String>,
        clientName: String,
        expiresInSeconds: Int,
        requireBoundedRange: Boolean = false,
        rangeChunkSizeBytes: Long = 0L,
        useRangeChunks: Boolean = false,
        sabr: SabrBootstrap? = null,
        expectedGeneration: Long = generation(mediaId),
    ): Boolean {
        val now = currentTimeMillis()
        val ttlMillis = expiresInSeconds.coerceAtLeast(0).toLong() * 1_000L
        val expiresAtMillis =
            runCatching { Math.addExact(now, ttlMillis) }
                .getOrDefault(Long.MAX_VALUE)

        synchronized(entries) {
            if ((generations[mediaId] ?: 0L) != expectedGeneration) return false
            entries[mediaId] =
                Entry(
                    stream =
                        CachedStreamUrl(
                            url = url,
                            requestHeaders = requestHeaders.toMap(),
                            clientName = clientName,
                            requireBoundedRange = requireBoundedRange,
                            rangeChunkSizeBytes = rangeChunkSizeBytes,
                            useRangeChunks = useRangeChunks,
                            sabr = sabr,
                        ),
                    expiresAtMillis = expiresAtMillis,
                )
            return true
        }
    }

    fun invalidate(mediaId: String) {
        synchronized(entries) {
            entries.remove(mediaId)
            advanceGeneration(mediaId)
        }
    }

    fun clear() {
        synchronized(entries) {
            val keys = entries.keys.toList()
            entries.clear()
            keys.forEach(::advanceGeneration)
        }
    }

    private fun advanceGeneration(mediaId: String) {
        generations[mediaId] = (generations[mediaId] ?: 0L) + 1L
    }
}
