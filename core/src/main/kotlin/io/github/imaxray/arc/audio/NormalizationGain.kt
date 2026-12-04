package io.github.imaxray.arc.audio

// YouTube's loudnessDb is relative to this level.
private const val YOUTUBE_REFERENCE_LUFS = -7.0

/** Gain in millibels that brings a song to [targetLufs], clamped to what the processor accepts; null without a measurement. */
fun normalizationGainMb(
    loudnessDb: Double?,
    perceptualLoudnessDb: Double?,
    targetLufs: Float,
): Int? {
    val measuredLufs = perceptualLoudnessDb ?: loudnessDb?.let { it + YOUTUBE_REFERENCE_LUFS }
    return measuredLufs
        ?.let { (-(it - targetLufs) * 100.0).toInt() }
        ?.coerceIn(-1500, 300)
}
