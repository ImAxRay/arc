package io.github.imaxray.arc.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BoundedRangeDataSourceTest {
    private class FakeRangeDataSource(
        private val payload: ByteArray,
    ) : BaseDataSource(true) {
        val requestedRanges = mutableListOf<Pair<Long, Long>>()
        private var currentUri: Uri? = null
        private var pos = 0
        private var remaining = 0
        private var headers: Map<String, List<String>> = emptyMap()

        override fun open(dataSpec: DataSpec): Long {
            currentUri = dataSpec.uri
            requestedRanges += dataSpec.position to dataSpec.length
            pos = dataSpec.position.toInt()
            val maxAvail = (payload.size - pos).coerceAtLeast(0)
            remaining =
                if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                    maxAvail
                } else {
                    minOf(dataSpec.length.toInt(), maxAvail)
                }
            val endByte = (pos + remaining - 1).coerceAtLeast(pos)
            headers =
                if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    mapOf("Content-Range" to listOf("bytes $pos-$endByte/${payload.size}"))
                } else {
                    emptyMap()
                }
            return remaining.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0) return C.RESULT_END_OF_INPUT
            val count = minOf(length, remaining)
            System.arraycopy(payload, pos, buffer, offset, count)
            pos += count
            remaining -= count
            return count
        }

        override fun getUri(): Uri? = currentUri

        override fun getResponseHeaders(): Map<String, List<String>> = headers

        override fun close() {
            remaining = 0
        }
    }

    @Test
    fun `reports full document length and transparently reads across bounded chunks`() {
        val payload = ByteArray(1000) { (it % 251).toByte() }
        val upstream = FakeRangeDataSource(payload)
        val source = BoundedRangeDataSource(upstream, initialChunkBytes = 256, subsequentChunkBytes = 400)

        val spec = DataSpec.Builder().setUri("https://rr1---sn-test.googlevideo.com/videoplayback").build()
        val total = source.open(spec)
        assertEquals(1000L, total)

        val out = ByteArray(1000)
        var readTotal = 0
        while (readTotal < out.size) {
            val n = source.read(out, readTotal, 128)
            if (n == C.RESULT_END_OF_INPUT) break
            readTotal += n
        }
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(16), 0, 16))
        source.close()

        assertEquals(1000, readTotal)
        assertArrayEquals(payload, out)
        assertEquals(
            listOf(0L to 256L, 256L to 400L, 656L to 344L),
            upstream.requestedRanges,
        )
    }

    @Test
    fun `seeks past initial chunk size cleanly using subsequent chunk size`() {
        val payload = ByteArray(1000) { (it % 199).toByte() }
        val upstream = FakeRangeDataSource(payload)
        val source = BoundedRangeDataSource(upstream, initialChunkBytes = 256, subsequentChunkBytes = 400)

        val spec = DataSpec.Builder().setUri("https://rr1---sn-test.googlevideo.com/videoplayback").setPosition(350L).build()
        val remaining = source.open(spec)
        assertEquals(650L, remaining)

        val out = ByteArray(650)
        var readTotal = 0
        while (readTotal < out.size) {
            val n = source.read(out, readTotal, 200)
            if (n == C.RESULT_END_OF_INPUT) break
            readTotal += n
        }
        source.close()

        assertEquals(650, readTotal)
        assertArrayEquals(payload.copyOfRange(350, 1000), out)
        assertEquals(listOf(350L to 400L, 750L to 250L), upstream.requestedRanges)
    }

    @Test
    fun `non-googlevideo urls pass through without chunking`() {
        val payload = ByteArray(500) { it.toByte() }
        val upstream = FakeRangeDataSource(payload)
        val source = BoundedRangeDataSource(upstream, initialChunkBytes = 100, subsequentChunkBytes = 100)

        val spec = DataSpec.Builder().setUri("https://example.com/audio.flac").build()
        assertEquals(500L, source.open(spec))
        source.close()

        assertEquals(listOf(0L to C.LENGTH_UNSET.toLong()), upstream.requestedRanges)
    }
}
