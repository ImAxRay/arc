package io.github.imaxray.arc.arc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.imaxray.arc.arc.vinyl.FrameCapture
import io.github.imaxray.arc.arc.vinyl.VinylAudioBuffer
import io.github.imaxray.arc.audio.BeatSnap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.cos

/** Magnet-snaps a loop point to the nearest clear musical onset if decoded PCM is in [VinylAudioBuffer]. */
internal fun snapLoopPointMs(targetMs: Long, currentPositionMs: Long, enabled: Boolean): Long {
    if (!enabled) return targetMs
    val (rate, windowStartMs, mono) = VinylAudioBuffer.readMonoWindow(targetMs, currentPositionMs, halfWindowMs = 180L) ?: return targetMs
    return BeatSnap.snapToOnsetMs(mono, rate, windowStartMs, targetMs, maxSnapMs = 160L)
}

/**
 * Decodes `[startMs, endMs]` from a local audio [uri] straight to 16-bit stereo PCM using
 * [MediaExtractor] + [MediaCodec] at full CPU speed (~30-60x real time), so local-file loops
 * and reversals start almost instantaneously.
 */
internal suspend fun decodeLocalSliceToStereoPcm(
    context: Context,
    uri: Uri,
    startMs: Long,
    endMs: Long,
    maxFrames: Int = 48_000 * 180,
): Pair<Int, ShortArray>? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) return@withContext null
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext null
        extractor.selectTrack(trackIndex)
        extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        codec = MediaCodec.createDecoderByType(mime).apply {
            configure(format, null, null, 0)
            start()
        }

        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        val startUs = startMs * 1000L
        val endUs = endMs * 1000L
        var outBuf = ShortArray((sampleRate * 4 * 2).coerceAtLeast(16_384))
        var outCount = 0
        val maxSamples = maxFrames * 2
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        while (!outputDone && outCount < maxSamples) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)
                    if (buf != null) {
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime
                            codec.queueInputBuffer(inIdx, 0, read, pts, 0)
                            extractor.advance()
                            if (pts > endUs + 500_000L) {
                                inputDone = true
                            }
                        }
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 10_000)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val fmt = codec.outputFormat
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                }
                outIdx >= 0 -> {
                    val out = codec.getOutputBuffer(outIdx)
                    if (out != null && info.size > 0) {
                        val pts = info.presentationTimeUs
                        val frameBytes = channels * 2
                        val totalFramesInBuf = info.size / frameBytes
                        val bufDurationUs = totalFramesInBuf * 1_000_000L / sampleRate.coerceAtLeast(1)
                        val bufEndUs = pts + bufDurationUs
                        if (bufEndUs >= startUs && pts <= endUs) {
                            out.order(ByteOrder.LITTLE_ENDIAN)
                            val skipFrames =
                                if (pts < startUs) (((startUs - pts) * sampleRate) / 1_000_000L).toInt().coerceIn(0, totalFramesInBuf)
                                else 0
                            val keepUntilFrame =
                                if (bufEndUs > endUs) (((endUs - pts) * sampleRate) / 1_000_000L).toInt().coerceIn(skipFrames, totalFramesInBuf)
                                else totalFramesInBuf
                            val needed = (keepUntilFrame - skipFrames) * 2
                            if (needed > 0) {
                                if (outCount + needed > outBuf.size) {
                                    outBuf = outBuf.copyOf(maxOf(outBuf.size * 2, outCount + needed).coerceAtMost(maxSamples))
                                }
                                var bytePos = info.offset + skipFrames * frameBytes
                                for (f in skipFrames until keepUntilFrame) {
                                    if (outCount + 2 > maxSamples) break
                                    val left = out.getShort(bytePos)
                                    val right = if (channels >= 2) out.getShort(bytePos + 2) else left
                                    outBuf[outCount++] = left
                                    outBuf[outCount++] = right
                                    bytePos += frameBytes
                                }
                            }
                        }
                        if (pts >= endUs) outputDone = true
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
        }
        if (outCount < 256) null else sampleRate to outBuf.copyOf(outCount)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}

/**
 * Captures arbitrary-length stereo PCM slices during a forward pass (used for both seamless forward
 * A–B loops and reverse B < A loops when the slice isn't already in [VinylAudioBuffer]).
 */
internal class ReverseSliceCapture(private val maxSamples: Int = 48_000 * 180 * 2) : FrameCapture {
    private var buffer = ShortArray(48_000 * 8 * 2)
    private var count = 0
    @Volatile var cutCount = 0
        private set

    val capturedFrames: Int
        @Synchronized get() = count / 2

    @Synchronized
    override fun put(left: Short, right: Short) {
        if (count + 2 > maxSamples) return
        if (count + 2 > buffer.size) {
            buffer = buffer.copyOf((buffer.size * 2).coerceAtMost(maxSamples))
        }
        buffer[count++] = left
        buffer[count++] = right
    }

    @Synchronized
    override fun cut() {
        count = 0
        cutCount++
    }

    @Synchronized
    fun snapshot(maxFrames: Int = Int.MAX_VALUE): Pair<Int, ShortArray>? {
        val rate = VinylAudioBuffer.sampleRate
        if (rate <= 0 || count < 256) return null
        val samplesToTake = minOf(count, (maxFrames.toLong() * 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        return rate to buffer.copyOf(samplesToTake)
    }
}

/**
 * Plays a stereo PCM slice in a 0 ms gapless loop (either forward or reversed) with a 20 ms
 * equal-power cosine crossfade across the loop seam so repeating never pauses or clicks.
 * Publishes the live song position so the Arc progress line tracks forward or backwards smoothly.
 */
internal class ReversedLoopPlayer {
    private val _positionMs = MutableStateFlow<Long?>(null)
    val positionMs: StateFlow<Long?> = _positionMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var volume = 1f
    private val pauseLock = ReentrantLock()
    private val pauseCondition = pauseLock.newCondition()
    private var thread: Thread? = null
    @Volatile private var generation = 0

    val isRunning: Boolean get() = running

    fun start(
        sampleRate: Int,
        forwardStereoPcm: ShortArray,
        startMs: Long,
        endMs: Long,
        reversed: Boolean = true,
        initialVolume: Float = 1f,
        startPaused: Boolean = false,
    ) {
        stop()
        val frames = forwardStereoPcm.size / 2
        if (sampleRate <= 0 || frames < 128) return

        val ordered =
            if (reversed) {
                ShortArray(frames * 2).also { rev ->
                    for (i in 0 until frames) {
                        val src = (frames - 1 - i) * 2
                        rev[i * 2] = forwardStereoPcm[src]
                        rev[i * 2 + 1] = forwardStereoPcm[src + 1]
                    }
                }
            } else {
                forwardStereoPcm
            }

        // Crossfade the final ~20 ms into the opening ~20 ms for a completely click-free, gapless wrap.
        val fadeFrames = minOf((sampleRate / 50).coerceAtLeast(16), frames / 6)
        val loopFrames = (frames - fadeFrames).coerceAtLeast(64)
        val seamless = ShortArray(loopFrames * 2)
        for (i in 0 until loopFrames) {
            if (i < fadeFrames) {
                val t = i.toDouble() / fadeFrames
                val inGain = 0.5 - 0.5 * cos(PI * t)
                val outGain = 1.0 - inGain
                val tailIdx = (loopFrames + i) * 2
                seamless[i * 2] = (ordered[i * 2] * inGain + ordered[tailIdx] * outGain).toInt().coerceIn(-32768, 32767).toShort()
                seamless[i * 2 + 1] = (ordered[i * 2 + 1] * inGain + ordered[tailIdx + 1] * outGain).toInt().coerceIn(-32768, 32767).toShort()
            } else {
                seamless[i * 2] = ordered[i * 2]
                seamless[i * 2 + 1] = ordered[i * 2 + 1]
            }
        }

        volume = initialVolume.coerceIn(0f, 1f)
        val gen = ++generation
        paused = startPaused
        running = true
        _isPlaying.value = !startPaused
        _positionMs.value = if (reversed) endMs else startMs
        thread = Thread({
            playLoop(gen, sampleRate, seamless, loopFrames, startMs, endMs, reversed)
        }, "ArcSeamlessLoop").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun setPaused(isPaused: Boolean) {
        pauseLock.withLock {
            paused = isPaused
            _isPlaying.value = running && !isPaused
            if (!isPaused) pauseCondition.signalAll()
        }
    }

    fun setVolume(v: Float) {
        volume = v.coerceIn(0f, 1f)
    }

    fun stop() {
        pauseLock.withLock {
            running = false
            paused = false
            _isPlaying.value = false
            pauseCondition.signalAll()
        }
        val t = thread
        thread = null
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(250) }
        }
        _positionMs.value = null
    }

    private fun playLoop(
        gen: Int,
        sampleRate: Int,
        pcm: ShortArray,
        totalFrames: Int,
        startMs: Long,
        endMs: Long,
        reversed: Boolean,
    ) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: run {
            if (gen == generation) {
                running = false
                _isPlaying.value = false
                _positionMs.value = null
            }
            return
        }

        val chunkFrames = 512
        val chunk = ShortArray(chunkFrames * 2)
        var cursor = 0
        val spanMs = (endMs - startMs).coerceAtLeast(1L)
        try {
            if (!paused) track.play()
            while (running && gen == generation) {
                if (paused) {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                    pauseLock.withLock {
                        while (running && paused && gen == generation) {
                            try {
                                pauseCondition.await()
                            } catch (_: InterruptedException) {
                                break
                            }
                        }
                    }
                    continue
                }
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                val vol = volume
                for (i in 0 until chunkFrames) {
                    val idx = cursor * 2
                    chunk[i * 2] = (pcm[idx] * vol).toInt().coerceIn(-32768, 32767).toShort()
                    chunk[i * 2 + 1] = (pcm[idx + 1] * vol).toInt().coerceIn(-32768, 32767).toShort()
                    cursor++
                    if (cursor >= totalFrames) cursor = 0
                }
                val fraction = cursor.toFloat() / totalFrames
                _positionMs.value =
                    if (reversed) {
                        (endMs - (fraction * spanMs).toLong()).coerceIn(startMs, endMs)
                    } else {
                        (startMs + (fraction * spanMs).toLong()).coerceIn(startMs, endMs)
                    }
                track.write(chunk, 0, chunk.size)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
            // A loop that outlived stop()'s join must not clear the state of the one started after it.
            if (gen == generation) {
                running = false
                _isPlaying.value = false
                _positionMs.value = null
            }
        }
    }
}
