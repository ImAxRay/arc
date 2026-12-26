package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeMotionTest {
    private fun EdgeMotion.run(seconds: Float, playing: Boolean) = repeat((seconds / 0.05f).toInt()) { step(0.05f, playing) }

    @Test
    fun `it drifts with the music and rests without it`() {
        val edge = EdgeMotion()
        edge.run(2f, playing = true)
        assertEquals(2f, edge.drift, 0.01f)
        edge.run(2f, playing = false)
        assertEquals(2f, edge.drift, 0.01f)
        assertTrue(edge.still)
    }

    @Test
    fun `a wave runs out by itself`() {
        val edge = EdgeMotion()
        edge.wave(300f, 1f)
        assertTrue(edge.busy)
        edge.run(EdgeMotion.WAVE_SECONDS + 0.2f, playing = false)
        assertTrue(edge.still)
    }

    @Test
    fun `it settles beside the sung line and lets go between lines`() {
        val edge = EdgeMotion()
        edge.followLine(400f)
        assertFalse(edge.still)
        edge.run(3f, playing = false)
        assertEquals(400f, edge.lineY, 1f)
        assertTrue(edge.still)
        edge.followLine(null)
        edge.run(3f, playing = false)
        assertEquals(0f, edge.line, 0f)
        assertTrue(edge.still)
    }

    @Test
    fun `a swipe leans it no further than all the way`() {
        val edge = EdgeMotion()
        edge.leanTo(-4f)
        assertEquals(-1f, edge.lean, 0f)
        assertTrue(edge.busy)
        edge.leanTo(0f)
        assertTrue(edge.still)
    }
}
