package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadAheadPlanTest {
    private val none: (String) -> Boolean = { false }

    @Test
    fun `next song in the queue gets the most`() {
        assertEquals(
            listOf("a" to 1024 * 1024L, "b" to 256 * 1024L),
            ReadAheadPlan.plan(listOf("a", "b", "a"), "queue", metered = false, isLossless = none),
        )
    }

    @Test
    fun `screens read only the start of many songs`() {
        val plan = ReadAheadPlan.plan((1..40).map { "s$it" }, "screen", metered = false, isLossless = none)
        assertEquals(25, plan.size)
        assertEquals(setOf(64 * 1024L), plan.map { it.second }.toSet())
    }

    @Test
    fun `metered networks read less, lossless reads more at the start`() {
        val plan = ReadAheadPlan.plan(listOf("drive:x", "a", "b", "c"), "queue", metered = true) { it.startsWith("drive:") }
        assertEquals(listOf("drive:x" to 96 * 1024L, "a" to 64 * 1024L, "b" to 64 * 1024L), plan)
        assertEquals(400 * 1024L, ReadAheadPlan.plan(listOf("drive:x"), "screen", false) { true }.single().second)
    }
}
