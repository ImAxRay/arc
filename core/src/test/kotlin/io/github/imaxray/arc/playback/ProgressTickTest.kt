package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressTickTest {
    @Test
    fun aSongOfNormalLengthWaitsUntilTheLineHasMoved() = assertEquals(80L, progressTickMs(240_000L, 3_000, 100L))

    @Test
    fun aLongMixStillKeepsItsTimeRight() = assertEquals(100L, progressTickMs(3_600_000L, 3_000, 100L))

    @Test
    fun aShortClipOrAnUnknownLengthMovesEveryFrame() {
        assertEquals(16L, progressTickMs(10_000L, 3_000, 100L))
        assertEquals(16L, progressTickMs(0L, 3_000, 100L))
        assertEquals(16L, progressTickMs(Long.MIN_VALUE + 1, 3_000, 100L))
    }
}
