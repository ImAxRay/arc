package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerScheduleTest {
    @Test
    fun `no fade out wakes at most once a minute`() {
        assertEquals(
            SleepTimer.MAX_WAIT_MS,
            SleepTimer.nextDelayMs(remainingMs = 1_800_000L, fadeOut = false, stopAfterCurrentSong = false),
        )
    }

    @Test
    fun `stop after current song ignores the fade window`() {
        assertEquals(
            45_000L,
            SleepTimer.nextDelayMs(remainingMs = 45_000L, fadeOut = true, stopAfterCurrentSong = true),
        )
    }

    @Test
    fun `fade out sleeps until fade window starts when more than 60s remain`() {
        assertEquals(
            30_000L,
            SleepTimer.nextDelayMs(remainingMs = 90_000L, fadeOut = true, stopAfterCurrentSong = false),
        )
    }

    @Test
    fun `fade out ticks every second inside 60s window and clamps final tick`() {
        assertEquals(
            SleepTimer.TIMER_TICK_MS,
            SleepTimer.nextDelayMs(remainingMs = 60_000L, fadeOut = true, stopAfterCurrentSong = false),
        )
        assertEquals(
            SleepTimer.TIMER_TICK_MS,
            SleepTimer.nextDelayMs(remainingMs = 15_500L, fadeOut = true, stopAfterCurrentSong = false),
        )
        assertEquals(
            420L,
            SleepTimer.nextDelayMs(remainingMs = 420L, fadeOut = true, stopAfterCurrentSong = false),
        )
        assertEquals(
            0L,
            SleepTimer.nextDelayMs(remainingMs = 0L, fadeOut = true, stopAfterCurrentSong = false),
        )
    }
}
