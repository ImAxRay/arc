package io.github.imaxray.arc.playback

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import io.github.imaxray.arc.innertube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Plays a [DataSpec] whose customData is a [SabrBootstrap] over YouTube's SABR transport, and passes every other
 * spec to [http]. SABR bytes are the same file a direct link serves, so the caches above store them as usual.
 */
internal class SabrAwareDataSource(
    private val http: DataSource,
) : DataSource {
    class Factory(private val http: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource() = SabrAwareDataSource(http.createDataSource())
    }

    private val sabr = SabrDataSource()
    private var opened: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        http.addTransferListener(transferListener)
        sabr.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = if (dataSpec.customData is SabrBootstrap) sabr else http
        opened = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int) = checkNotNull(opened).read(buffer, offset, length)

    override fun getUri(): Uri? = opened?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            opened?.close()
        } finally {
            opened = null
        }
    }
}

@OptIn(ExperimentalSabrApi::class)
internal class SabrDataSource(
    private val openChunks: (SabrBootstrap, Long) -> Flow<SabrChunk> = { bootstrap, timeMs ->
        SabrAudioStream(
            httpClient = YouTube.extractionTransport().httpClient,
            bootstrap = bootstrap,
            maxRequestsWithoutProgress = 2,
            initialPlayerTimeMs = timeMs,
        ).chunks()
    },
) : BaseDataSource(true) {
    private var spec: DataSpec? = null
    private var bootstrap: SabrBootstrap? = null
    private var job: Job? = null
    private var chunks: Channel<SabrChunk>? = null
    private var chunk: SabrChunk? = null
    private var chunkOffset = 0
    private var position = 0L
    private var bytesRemaining = 0L
    private var fromTimeMs = 0L
    private var transferring = false

    override fun open(dataSpec: DataSpec): Long {
        val bootstrap = dataSpec.customData as SabrBootstrap
        transferInitializing(dataSpec)
        spec = dataSpec
        this.bootstrap = bootstrap
        position = dataSpec.position
        val total = bootstrap.contentLengthBytes
        if (total != null && position > total) throw IOException("Byte $position is past the SABR file's $total; the cache holds another file")
        // Start near the wanted byte instead of downloading everything before it; a miss falls back to the start.
        val estimateMs =
            if (total != null && total > 0 && position > 0) position * bootstrap.durationMs / total - SEEK_MARGIN_MS else 0L
        start(if (estimateMs >= MIN_SEEK_START_MS) estimateMs else 0L)
        bytesRemaining =
            when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
                total != null -> total - position
                else -> C.LENGTH_UNSET.toLong()
            }
        if (bytesRemaining != 0L && !advanceToPosition()) throw IOException("SABR stream has no bytes at $position")
        transferring = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    private fun start(timeMs: Long) {
        stop()
        fromTimeMs = timeMs
        val bootstrap = checkNotNull(bootstrap)
        Log.i("ArcPlayback", "${bootstrap.videoId} over SABR for byte $position from $timeMs ms (itag ${bootstrap.audioFormat.itag})")
        val total = bootstrap.contentLengthBytes
        // A song fits in memory, so it downloads at once and a long pause can't leave the SABR session idle.
        val channel = Channel<SabrChunk>(if (total != null && total <= UNBOUNDED_MAX_BYTES) Channel.UNLIMITED else BOUNDED_CHUNKS)
        chunks = channel
        job =
            scope.launch {
                try {
                    openChunks(bootstrap, timeMs).collect { channel.send(it) }
                    channel.close()
                } catch (error: Throwable) {
                    if (error !is kotlinx.coroutines.CancellationException) Log.w("ArcPlayback", "${bootstrap.videoId} SABR stream failed", error)
                    channel.close(error)
                }
            }
    }

    /** Takes chunks until the current one holds [position]; false once the stream ends before it. */
    private fun advanceToPosition(): Boolean {
        while (true) {
            val current = chunk
            if (current != null && position < current.endRangeExclusive) {
                if (position >= current.startRange) {
                    chunkOffset = (position - current.startRange).toInt()
                    return true
                }
                if (fromTimeMs > 0) {
                    start(0)
                    continue
                }
                throw IOException("SABR stream skipped from ${current.startRange} past $position")
            }
            chunk = nextChunk() ?: return false
        }
    }

    private fun nextChunk(): SabrChunk? {
        val channel = checkNotNull(chunks)
        val result =
            try {
                runBlocking { channel.receiveCatching() }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            }
        result.exceptionOrNull()?.let { throw IOException("SABR stream failed", it) }
        return result.getOrNull()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (!advanceToPosition()) {
            val total = bootstrap?.contentLengthBytes
            if (total != null && position < total) throw IOException("SABR stream ended at $position of $total")
            return C.RESULT_END_OF_INPUT
        }
        val current = checkNotNull(chunk)
        var count = minOf(length, current.data.size - chunkOffset)
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) count = minOf(count.toLong(), bytesRemaining).toInt()
        System.arraycopy(current.data, chunkOffset, buffer, offset, count)
        position += count
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        bootstrap?.let { mapOf("Content-Type" to listOf(it.mimeType)) } ?: emptyMap()

    private fun stop() {
        job?.cancel()
        job = null
        chunks?.cancel()
        chunks = null
        chunk = null
    }

    override fun close() {
        stop()
        spec = null
        bootstrap = null
        if (transferring) {
            transferring = false
            transferEnded()
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        const val SEEK_MARGIN_MS = 10_000L
        const val MIN_SEEK_START_MS = 20_000L
        const val UNBOUNDED_MAX_BYTES = 32L * 1024 * 1024
        const val BOUNDED_CHUNKS = 32
    }
}
