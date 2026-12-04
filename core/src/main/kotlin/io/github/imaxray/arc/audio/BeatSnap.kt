package io.github.imaxray.arc.audio

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Finds the clearest rhythmic onset (drum hit / bar transient) near a user-dropped loop point
 * so A–B loop dots snap cleanly onto musical boundaries without heavy beat-tracking overhead.
 */
object BeatSnap {
    /**
     * Given mono PCM samples in [-1f, 1f] covering `[windowStartMs, windowStartMs + duration]`,
     * returns the snapped timestamp near [targetMs] (or [targetMs] unchanged if no clear onset exists).
     */
    fun snapToOnsetMs(
        monoSamples: FloatArray,
        sampleRate: Int,
        windowStartMs: Long,
        targetMs: Long,
        maxSnapMs: Long = 160L,
    ): Long {
        if (sampleRate <= 0 || monoSamples.isEmpty()) return targetMs
        val hopSamples = (sampleRate / 100).coerceAtLeast(1) // 10 ms frames
        val frameSamples = hopSamples * 2 // 20 ms RMS window
        val frameCount = (monoSamples.size - frameSamples) / hopSamples + 1
        if (frameCount < 4) return targetMs

        val energies = FloatArray(frameCount)
        for (f in 0 until frameCount) {
            val start = f * hopSamples
            var sumSq = 0.0
            for (i in start until start + frameSamples) {
                val s = monoSamples[i].toDouble()
                sumSq += s * s
            }
            energies[f] = sqrt(sumSq / frameSamples).toFloat()
        }

        val flux = FloatArray(frameCount)
        var fluxSum = 0f
        for (f in 1 until frameCount) {
            val diff = (energies[f] - energies[f - 1]).coerceAtLeast(0f)
            flux[f] = diff
            fluxSum += diff
        }
        val avgFlux = fluxSum / (frameCount - 1).coerceAtLeast(1)
        if (avgFlux <= 0f) return targetMs

        var bestScore = 0f
        var bestFlux = 0f
        var bestMs = targetMs
        for (f in 1 until frameCount) {
            val candidateMs = windowStartMs + f * 10L
            val dist = abs(candidateMs - targetMs)
            if (dist > maxSnapMs) continue
            val proximityWeight = 1f - 0.35f * (dist.toFloat() / maxSnapMs.coerceAtLeast(1L))
            val score = flux[f] * proximityWeight
            if (score > bestScore) {
                bestScore = score
                bestFlux = flux[f]
                bestMs = candidateMs
            }
        }
        return if (bestFlux > avgFlux * 1.6f && bestFlux > 0.015f) bestMs else targetMs
    }
}
