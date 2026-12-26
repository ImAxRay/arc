package io.github.imaxray.arc.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.imaxray.arc.eq.data.ParametricEQ
import io.github.imaxray.arc.eq.data.ParametricEQBand
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow

/**
 * Applies AutoEQ parametric profiles with biquad filters.
 */
@UnstableApi
class CustomEqualizerAudioProcessor : BaseAudioProcessor() {
    private var sampleRate = 0
    private var channelCount = 0
    @Volatile
    private var equalizerEnabled = false
    @Volatile
    private var filters: Array<BiquadFilter> = emptyArray()
    @Volatile
    private var preampGain = 1.0
    private var pendingProfile: ParametricEQ? = null
    private var activeProfile: ParametricEQ? = null

    @Volatile
    var bypassed = false

    @Synchronized
    fun applyProfile(parametricEQ: ParametricEQ) {
        activeProfile = parametricEQ
        if (sampleRate == 0) {
            Timber.tag(TAG)
                .d("Audio processor not configured yet. Storing profile as pending with ${parametricEQ.bands.size} bands")
            pendingProfile = parametricEQ
            return
        }

        preampGain = 10.0.pow(parametricEQ.preamp / 20.0)
        createFilters(parametricEQ.bands)
        equalizerEnabled = true
        filters.forEach { it.reset() }

        Timber.tag(TAG)
            .d("Applied EQ profile with ${filters.size} bands and ${parametricEQ.preamp} dB preamp")
    }

    @Synchronized
    fun disable() {
        equalizerEnabled = false
        filters = emptyArray()
        preampGain = 1.0
        pendingProfile = null
        activeProfile = null
        Timber.tag(TAG).d("Equalizer disabled")
    }

    fun isEnabled(): Boolean = equalizerEnabled

    private fun createFilters(bands: List<ParametricEQBand>) {
        filters =
            bands
                .filter { it.enabled && abs(it.gain) >= 0.01 && it.frequency < sampleRate / 2.0 }
                .map { band ->
                    BiquadFilter(
                        sampleRate = sampleRate,
                        frequency = band.frequency,
                        gain = band.gain,
                        q = band.q,
                        filterType = band.filterType,
                    )
                }
                .toTypedArray()

        Timber.tag(TAG)
            .d("Created ${filters.size} biquad filters from ${bands.size} bands (PK/LSC/HSC)")
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Pass through 24-bit/32-bit/float lossless or multichannel audio untouched instead of failing the sink.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount > 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }

        // Filters only fit the sample rate they were made for.
        if (sampleRate != inputAudioFormat.sampleRate && pendingProfile == null) pendingProfile = activeProfile
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        Timber.tag(TAG).d(
            "Configured: sampleRate=$sampleRate, channels=$channelCount, encoding=${inputAudioFormat.encoding}",
        )

        pendingProfile?.let { profile ->
            preampGain = 10.0.pow(profile.preamp / 20.0)
            createFilters(profile.bands)
            equalizerEnabled = true
            pendingProfile = null
            Timber.tag(TAG)
                .d("Applied pending profile with ${filters.size} bands and ${profile.preamp} dB preamp")
        }

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val activeFilters = filters
        val gain = preampGain
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (bypassed || !equalizerEnabled || (activeFilters.isEmpty() && abs(gain - 1.0) < 1e-4)) {
            output.put(inputBuffer)
        } else {
            processAudioBuffer(inputBuffer, output, activeFilters, gain)
        }
        output.flip()
    }

    private fun processAudioBuffer(
        input: ByteBuffer,
        output: ByteBuffer,
        activeFilters: Array<BiquadFilter>,
        gain: Double,
    ) {
        input.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)
        val filterCount = activeFilters.size
        val scaleOut = gain * 32768.0
        val inv32768 = 1.0 / 32768.0
        val frames = input.remaining() / (2 * channelCount)
        if (channelCount == 2) {
            for (f in 0 until frames) {
                var left = input.getShort().toDouble() * inv32768
                var right = input.getShort().toDouble() * inv32768
                for (i in 0 until filterCount) {
                    val filter = activeFilters[i]
                    left = filter.processLeft(left)
                    right = filter.processRight(right)
                }
                output.putShort((left * scaleOut).coerceIn(-32768.0, 32767.0).toInt().toShort())
                output.putShort((right * scaleOut).coerceIn(-32768.0, 32767.0).toInt().toShort())
            }
        } else if (channelCount == 1) {
            for (f in 0 until frames) {
                var processed = input.getShort().toDouble() * inv32768
                for (i in 0 until filterCount) {
                    processed = activeFilters[i].processSample(processed)
                }
                output.putShort((processed * scaleOut).coerceIn(-32768.0, 32767.0).toInt().toShort())
            }
        }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        filters.forEach { it.reset() }
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        filters.forEach { it.reset() }
    }

    private companion object {
        const val TAG = "CustomEqualizerAudioProcessor"
    }
}
