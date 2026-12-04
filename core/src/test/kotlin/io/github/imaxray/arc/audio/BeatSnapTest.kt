package io.github.imaxray.arc.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatSnapTest {
    @Test
    fun `snaps to a clear percussive onset near the dropped point`() {
        val rate = 10_000
        // 400 ms window starting at 10_000 ms; drum hit arrives at +240 ms (10_240 ms).
        val samples = FloatArray(rate * 4 / 10) { i ->
            if (i < rate * 24 / 100) 0.02f else 0.75f
        }
        val snapped = BeatSnap.snapToOnsetMs(
            monoSamples = samples,
            sampleRate = rate,
            windowStartMs = 10_000L,
            targetMs = 10_180L,
            maxSnapMs = 160L,
        )
        assertTrue("Expected snap near 10_240ms, got $snapped", abs(snapped - 10_240L) <= 20L)
    }

    @Test
    fun `leaves flat audio untouched`() {
        val rate = 10_000
        val samples = FloatArray(rate * 4 / 10) { 0.2f }
        val snapped = BeatSnap.snapToOnsetMs(
            monoSamples = samples,
            sampleRate = rate,
            windowStartMs = 5_000L,
            targetMs = 5_200L,
            maxSnapMs = 160L,
        )
        assertEquals(5_200L, snapped)
    }
}
