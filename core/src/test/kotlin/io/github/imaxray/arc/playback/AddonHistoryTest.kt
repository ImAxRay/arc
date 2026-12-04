package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonHistoryTest {
    private val hour = 3_600_000L

    @Test
    fun missedSongThatPlaysMovesToPlayedAndReportsFound() {
        val log = AddonHistory.missed(AddonLog(), "a", 10, "YOUTUBE")
        val (after, found) = AddonHistory.played(log, "a", 20)
        assertTrue(found)
        assertEquals(20L, after.played["a"])
        assertFalse("a" in after.missed)
    }

    @Test
    fun playingAgainIsNotFoundAgain() {
        val (once, _) = AddonHistory.played(AddonLog(), "a", 10)
        val (twice, found) = AddonHistory.played(once, "a", 20)
        assertFalse(found)
        assertEquals(10L, twice.played["a"])
    }

    @Test
    fun missLeavesPlayed() {
        val (log, _) = AddonHistory.played(AddonLog(), "a", 10)
        val after = AddonHistory.missed(log, "a", 20, null)
        assertFalse("a" in after.played)
        assertEquals(20L, after.missed["a"]?.at)
    }

    @Test
    fun skipFollowsTheSetting() {
        val log = AddonHistory.missed(AddonLog(), "a", 0, null)
        assertFalse(AddonHistory.skips(log, "a", 0, 5 * hour))
        assertTrue(AddonHistory.skips(log, "a", AddonHistory.FOREVER, 500 * hour))
        assertTrue(AddonHistory.skips(log, "a", 6 * hour, 5 * hour))
        assertFalse(AddonHistory.skips(log, "a", 6 * hour, 7 * hour))
        assertFalse(AddonHistory.skips(log, "b", AddonHistory.FOREVER, 1))
        assertFalse(AddonHistory.skips(null, "a", AddonHistory.FOREVER, 1))
    }

    @Test
    fun listsKeepTheNewestUpToTheCap() {
        var log = AddonLog()
        repeat(AddonHistory.CAP + 5) { log = AddonHistory.missed(log, "s$it", it.toLong(), null) }
        assertEquals(AddonHistory.CAP, log.missed.size)
        assertFalse("s0" in log.missed)
        assertTrue("s${AddonHistory.CAP + 4}" in log.missed)
    }

    @Test
    fun stopOfFindsTheNearestStop() {
        assertEquals(0, AddonHistory.stopOf(0))
        assertEquals(AddonHistory.SKIP_STOPS.lastIndex, AddonHistory.stopOf(AddonHistory.FOREVER))
        assertEquals(AddonHistory.SKIP_STOPS.indexOf(24 * hour), AddonHistory.stopOf(25 * hour))
    }
}
