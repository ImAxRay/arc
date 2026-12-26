/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Lightweight PCM pass-through processor that detects long stretches of near-silence.
 * When [instantModeEnabled] is true and a silence block longer than [minSilenceDurationUs]
 * is detected, [onLongSilence] is invoked exactly once per silent segment.
 */
@UnstableApi
class SilenceDetectorAudioProcessor(
    private val minSilenceDurationUs: Long = 2_000_000L,
    private val silenceThreshold: Int = 256,
    private val onLongSilence: () -> Unit,
) : BaseAudioProcessor() {
    private var sampleRate = 0
    private var channelCount = 0

    @Volatile
    var instantModeEnabled = false

    @Volatile
    var bypassed = false

    @Volatile
    private var consecutiveSilentFrames = 0L

    @Volatile
    private var inSilence = false

    private var notifiedThisSilence = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        if (!bypassed && instantModeEnabled && sampleRate > 0 && channelCount > 0) {
            detectSilence(inputBuffer)
        } else {
            clearSilenceState()
        }

        replaceOutputBuffer(inputBuffer.remaining()).apply {
            put(inputBuffer)
            flip()
        }
    }

    private fun detectSilence(inputBuffer: ByteBuffer) {
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val channels = channelCount
        val bytesPerFrame = channels * 2
        val limit = inputBuffer.limit()
        val minSilentFrames = (minSilenceDurationUs * sampleRate) / 1_000_000L
        val threshold = silenceThreshold
        var silentFrames = consecutiveSilentFrames
        var pos = inputBuffer.position()

        while (pos + bytesPerFrame <= limit) {
            var framePeak = 0
            var chOffset = pos
            for (c in 0 until channels) {
                val sample = abs(inputBuffer.getShort(chOffset).toInt())
                if (sample > framePeak) framePeak = sample
                chOffset += 2
            }

            if (framePeak < threshold) {
                silentFrames++
                if (silentFrames >= minSilentFrames) {
                    inSilence = true
                    if (!notifiedThisSilence) {
                        notifiedThisSilence = true
                        consecutiveSilentFrames = silentFrames
                        onLongSilence()
                    }
                }
            } else if (silentFrames != 0L || inSilence) {
                silentFrames = 0L
                inSilence = false
                notifiedThisSilence = false
            }
            pos += bytesPerFrame
        }
        consecutiveSilentFrames = silentFrames
    }

    private fun clearSilenceState() {
        consecutiveSilentFrames = 0
        inSilence = false
        notifiedThisSilence = false
    }

    fun resetTracking() = clearSilenceState()

    fun isCurrentlySilent(): Boolean = inSilence

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = clearSilenceState()

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        clearSilenceState()
    }
}
