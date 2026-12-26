package io.github.imaxray.arc.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFormatId
import kotlinx.coroutines.flow.asFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException

@OptIn(ExperimentalSabrApi::class)
@RunWith(RobolectricTestRunner::class)
class SabrDataSourceTest {
    // 10 s segments of 10 000 bytes after a 100-byte init segment: 100 s, 100 100 bytes
    private var caches = 0
    private val file = ByteArray(100_100) { (it * 31 % 251).toByte() }
    private val bootstrap =
        SabrBootstrap(
            videoId = "v",
            serverAbrStreamingUrl = "https://example.googlevideo.com/sabr",
            videoPlaybackUstreamerConfig = ByteArray(1),
            clientName = 1,
            clientVersion = "1",
            audioFormat = SabrFormatId(251),
            discardVideoFormat = SabrFormatId(160),
            discardVideoHeight = 144,
            durationMs = 100_000,
            contentLengthBytes = file.size.toLong(),
            mimeType = "audio/webm",
        )

    private fun chunks(fromMs: Long, until: Int = file.size): List<SabrChunk> {
        val init = SabrChunk(file.copyOfRange(0, 100), 0, true, null, null, null)
        val first = (fromMs / 10_000).toInt()
        val media =
            (first until 10).map { i ->
                val start = 100 + i * 10_000
                SabrChunk(file.copyOfRange(start, start + 10_000), start.toLong(), false, i, i * 10_000L, 10_000)
            }.filter { it.endRangeExclusive <= until }
        return listOf(init) + media
    }

    private fun readAll(source: SabrDataSource, position: Long): ByteArray {
        val length = source.open(DataSpec.Builder().setUri(Uri.parse("sabr://v")).setPosition(position).setCustomData(bootstrap).build())
        assertEquals(file.size - position, length)
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val n = source.read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        source.close()
        return out.toByteArray()
    }

    @Test
    fun readsTheWholeFileFromTheStart() {
        val opened = mutableListOf<Long>()
        val source = SabrDataSource { _, t -> opened += t; chunks(t).asFlow() }
        assertArrayEquals(file, readAll(source, 0))
        assertEquals(listOf(0L), opened)
    }

    @Test
    fun startsNearALaterByteAndSkipsTheInitSegment() {
        val opened = mutableListOf<Long>()
        val source = SabrDataSource { _, t -> opened += t; chunks(t).asFlow() }
        assertArrayEquals(file.copyOfRange(65_432, file.size), readAll(source, 65_432))
        assertEquals(1, opened.size)
        assertEquals(true, opened[0] in 20_000L..65_000L)
    }

    @Test
    fun startsOverWhenTheTimedStreamBeginsPastTheByte() {
        val opened = mutableListOf<Long>()
        // the server answers a timed request with segments that begin after the byte asked for
        val source = SabrDataSource { _, t -> opened += t; chunks(if (t > 0) t + 30_000 else 0).asFlow() }
        assertArrayEquals(file.copyOfRange(50_000, file.size), readAll(source, 50_000))
        assertEquals(0L, opened.last())
    }

    private fun cached(length: Long?, bytes: Int, from: DataSpec? = null): Cache {
        val context = RuntimeEnvironment.getApplication()
        val cache = SimpleCache(File(context.cacheDir, "c${caches++}"), NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        if (bytes > 0) {
            val hole = cache.startReadWrite("v", 0, bytes.toLong())
            cache.commitFile(cache.startFile("v", 0, bytes.toLong()).also { it.writeBytes(ByteArray(bytes)) }, bytes.toLong())
            cache.releaseHoleSpan(hole)
        }
        cache.applyContentMetadataMutations("v", ContentMetadataMutations().also {
            if (length != null) ContentMetadataMutations.setContentLength(it, length)
            if (from != null) ContentMetadataMutations.setRedirectedUri(it, from.uri)
        })
        return cache
    }

    @Test
    fun aStartLoadedAheadIsKnownByItsAddress() {
        val asked = DataSpec.Builder().setUri(Uri.parse("v")).build()
        val sabr = CachedStreamUrl("", emptyMap(), "c", sabr = bootstrap)
        val web = CachedStreamUrl("https://r1.googlevideo.com/videoplayback?itag=140&clen=3000000", emptyMap(), "c")
        val fromSabr = cached(null, 40, asked.withResolvedStream(sabr))
        requireSameFile(fromSabr, "v", sabr)
        assertThrows(OtherFileCachedException::class.java) { requireSameFile(fromSabr, "v", web) }
        assertThrows(OtherFileCachedException::class.java) { requireSameFile(cached(null, 40, asked.withResolvedStream(web)), "v", sabr) }
        // cached before addresses told the size
        requireSameFile(cached(null, 40, DataSpec.Builder().setUri(Uri.parse("sabr://v")).build()), "v", web)
    }

    @Test
    fun onlyASongCachedToItsEndIsWhole() {
        assertEquals(false, cached(100, 40).holdsWhole("v"))
        assertEquals(true, cached(100, 100).holdsWhole("v"))
    }

    @Test
    fun aCachedPartOfAnotherFileIsNotContinued() {
        val sabr = CachedStreamUrl("", emptyMap(), "c", sabr = bootstrap)
        requireSameFile(cached(file.size.toLong(), 1), "v", sabr)
        requireSameFile(cached(3_000_000, 0), "v", sabr)
        assertThrows(OtherFileCachedException::class.java) { requireSameFile(cached(3_000_000, 1), "v", sabr) }
        val web = CachedStreamUrl("https://r1.googlevideo.com/videoplayback?itag=251&clen=3000000&dur=1", emptyMap(), "c")
        requireSameFile(cached(3_000_000, 1), "v", web)
        assertThrows(OtherFileCachedException::class.java) { requireSameFile(cached(2_000_000, 1), "v", web) }
        // a size the address doesn't tell can't be compared
        requireSameFile(cached(2_000_000, 1), "v", CachedStreamUrl("https://proxy.example/a?clen=1", emptyMap(), "c"))
    }

    @Test(expected = IOException::class)
    fun aStreamThatEndsEarlyIsAnError() {
        val source = SabrDataSource { _, t -> chunks(t, until = 60_100).asFlow() }
        readAll(source, 0)
    }
}
