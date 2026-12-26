package io.github.imaxray.arc.hints

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HintRulesTest {
    @Test
    fun `one hint at a time, and the one showing isn't pushed out`() {
        assertEquals(Hint.LYRICS_HOLD, pickHint(null, setOf(Hint.PLAY_HOLD, Hint.LYRICS_HOLD)))
        assertEquals(Hint.PLAY_HOLD, pickHint(Hint.PLAY_HOLD, setOf(Hint.PLAY_HOLD, Hint.LYRICS_HOLD)))
        assertEquals(Hint.LYRICS_HOLD, pickHint(Hint.PLAY_HOLD, setOf(Hint.LYRICS_HOLD)))
        assertNull(pickHint(Hint.PLAY_HOLD, emptySet()))
    }

    @Test
    fun `the bubble stays on screen and the tail on its target`() {
        for (target in 40..320 step 5) {
            for (bubble in listOf(120f, 176f, 260f, 280f)) {
                val place = placeHint(target.toFloat(), bubble, screen = 360f, inset = 28f, margin = 8f)
                assertTrue("$target $bubble $place", place.left >= 8f && place.left + bubble <= 352f)
                assertEquals("$target $bubble", target.toFloat(), place.left + place.tail, 0.01f)
            }
        }
    }

    @Test
    fun `a target at the very edge keeps the tail inside the bubble`() {
        val place = placeHint(target = 2f, bubble = 200f, screen = 360f, inset = 28f, margin = 8f)
        assertEquals(8f, place.left, 0f)
        assertEquals(28f, place.tail, 0f)
    }
}
