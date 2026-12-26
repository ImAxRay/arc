package io.github.imaxray.arc.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterColorsTest {
    @Test
    fun lookAlikesMatchAndCaseDoesNotMatter() {
        assertEquals(LetterColors.of('A'), LetterColors.of('а')) // Latin A, Cyrillic а
        assertEquals(LetterColors.of('A'), LetterColors.of('У'))
        assertEquals(LetterColors.of('Ш'), LetterColors.of('ф'))
        assertEquals(LetterColors.of('v'), LetterColors.of('Z'))
    }

    @Test
    fun everyTitleGetsALetter() {
        assertEquals("♪", LetterColors.lettersOf("!!!"))
        assertEquals("ШУМ2", LetterColors.lettersOf("шум 2"))
        "怪 9♪".forEach { LetterColors.of(it) }
    }

    @Test
    fun `a cover takes the title's colour and the artist's`() {
        assertEquals(listOf('N', 'C').map(LetterColors::of), LetterColors.coverOf("Night Signal", "Coverless Test"))
        assertEquals(listOf('A', 'R').map(LetterColors::of), LetterColors.coverOf("Aya", "Arca")) // both start orange, so the artist's next letter
        listOf("" to "", "aaaa" to "", "!!" to "aaa").forEach { (title, artist) -> assertEquals(2, LetterColors.coverOf(title, artist).toSet().size) }
    }

    @Test
    fun `dark letters are lifted on a dark ground, light ones stay`() {
        assertEquals(LetterColors.of('L'), LetterColors.onDark(LetterColors.of('L')))
        val lifted = LetterColors.onDark(LetterColors.of('W'))
        assertTrue(0.299 * (lifted shr 16 and 0xFF) + 0.587 * (lifted shr 8 and 0xFF) + 0.114 * (lifted and 0xFF) > 108)
    }
}
