package io.github.imaxray.arc.kugou

import org.junit.Assert.assertEquals
import org.junit.Test

class KuGouNormalizeTest {
    private fun clean(text: String, title: String) = with(KuGou) { text.normalize(title) }

    @Test
    fun `the line naming the song is not a lyric`() {
        val words = "[00:22.57]When you were here before\n[00:26.88]Couldn't look you in the eye"
        assertEquals(words, clean("[00:00.00]Creep - Radiohead (电台司令)\n$words", "Creep"))
        assertEquals(words, clean(words, "Creep"))
    }

    @Test
    fun `an instrumental has no lyrics`() {
        assertEquals("", clean("[00:01.58]纯音乐，请欣赏", "Shape of You"))
    }
}
