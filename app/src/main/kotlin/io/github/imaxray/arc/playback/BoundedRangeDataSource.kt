package io.github.imaxray.arc.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpUtil

/**
 * Steps through YouTube CDN (`googlevideo.com`) audio streams in bounded HTTP byte-range chunks while
 * reporting the true full document length from `Content-Range` to [androidx.media3.datasource.cache.CacheDataSource].
 *
 * YouTube paces open-ended GET responses close to 1x playback rate, whereas bounded ranges download at
 * full line rate and let OkHttp keep the HTTP/2 connection warm across chunks and seeks.
 */
@OptIn(UnstableApi::class)
internal class BoundedRangeDataSource(
    private val upstream: DataSource,
    private val initialChunkBytes: Long = INITIAL_CHUNK_BYTES,
    private val subsequentChunkBytes: Long = SUBSEQUENT_CHUNK_BYTES,
) : BaseDataSource(true) {

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val initialChunkBytes: Long = INITIAL_CHUNK_BYTES,
        private val subsequentChunkBytes: Long = SUBSEQUENT_CHUNK_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            BoundedRangeDataSource(
                upstream = upstreamFactory.createDataSource(),
                initialChunkBytes = initialChunkBytes,
                subsequentChunkBytes = subsequentChunkBytes,
            )
    }

    private var baseSpec: DataSpec? = null
    private var passthrough = false
    private var opened = false
    private var position = 0L
    private var end = 0L
    private var chunkRemaining = 0L
    private var freshChunk = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        baseSpec = dataSpec
        position = dataSpec.position
        val url = dataSpec.uri.toString()
        if (!isGoogleVideoHost(url)) {
            passthrough = true
            val openedLength = upstream.open(dataSpec)
            opened = true
            transferStarted(dataSpec)
            return openedLength
        }

        val firstChunk = if (position == 0L) initialChunkBytes else subsequentChunkBytes
        val requestLength =
            if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                firstChunk
            } else {
                minOf(dataSpec.length, firstChunk)
            }
        val firstSpec = dataSpec.buildUpon().setPosition(position).setLength(requestLength).build()
        val openedLength = upstream.open(firstSpec)
        val totalDocSize = documentSizeFromHeaders(upstream.responseHeaders)

        if (totalDocSize <= 0L) {
            passthrough = true
            opened = true
            transferStarted(dataSpec)
            return openedLength
        }

        passthrough = false
        end =
            if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                totalDocSize
            } else {
                minOf(totalDocSize, position + dataSpec.length)
            }
        val remainingTotal = (end - position).coerceAtLeast(0L)
        chunkRemaining =
            if (openedLength != C.LENGTH_UNSET.toLong()) {
                minOf(openedLength, remainingTotal)
            } else {
                minOf(requestLength, remainingTotal)
            }
        freshChunk = true
        opened = true
        transferStarted(dataSpec)
        return remainingTotal
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (passthrough) {
            val read = upstream.read(buffer, offset, length)
            if (read > 0) bytesTransferred(read)
            return read
        }
        if (position >= end) return C.RESULT_END_OF_INPUT
        if (chunkRemaining <= 0L) {
            openNextChunk()
        }
        val toRead = minOf(length.toLong(), chunkRemaining).toInt()
        val read = upstream.read(buffer, offset, toRead)
        if (read == C.RESULT_END_OF_INPUT) {
            if (freshChunk || position >= end) return C.RESULT_END_OF_INPUT
            openNextChunk()
            val retry = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
            if (retry <= 0) return C.RESULT_END_OF_INPUT
            freshChunk = false
            position += retry
            chunkRemaining -= retry
            bytesTransferred(retry)
            return retry
        }
        freshChunk = false
        position += read
        chunkRemaining -= read
        bytesTransferred(read)
        return read
    }

    private fun openNextChunk() {
        upstream.close()
        val spec = requireNotNull(baseSpec)
        val nextLength = minOf(subsequentChunkBytes, (end - position).coerceAtLeast(0L))
        val openedLength = upstream.open(spec.buildUpon().setPosition(position).setLength(nextLength).build())
        val remainingTotal = (end - position).coerceAtLeast(0L)
        chunkRemaining =
            if (openedLength != C.LENGTH_UNSET.toLong()) {
                minOf(openedLength, remainingTotal)
            } else {
                minOf(nextLength, remainingTotal)
            }
        freshChunk = true
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            upstream.close()
        } finally {
            baseSpec = null
            passthrough = false
            position = 0L
            end = 0L
            chunkRemaining = 0L
            freshChunk = false
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun documentSizeFromHeaders(headers: Map<String, List<String>>): Long {
        val contentRange =
            headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
        return HttpUtil.getDocumentSize(contentRange)
    }

    companion object {
        const val INITIAL_CHUNK_BYTES = 256 * 1024L
        const val SUBSEQUENT_CHUNK_BYTES = 1024 * 1024L
    }
}
