/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import io.github.imaxray.arc.lyrics.LyricsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsListIndexTest {
    private val sampleItems =
        listOf(
            LyricsListItem.Indicator(afterLineIndex = 0, gapMs = 7010L, gapStartMs = 0L, gapEndMs = 7010L, nextAgent = null),
            LyricsListItem.Line(1, LyricsEntry(7010L, "Line 1")),
            LyricsListItem.Line(2, LyricsEntry(10240L, "Line 2")),
            // Raw line index 3 is a short blank separator (gap <= 4s), omitted from mergedLyricsList.
            LyricsListItem.Line(4, LyricsEntry(14000L, "Line 4")),
            LyricsListItem.Line(5, LyricsEntry(15000L, "Ad-lib", isBackground = true)),
            // Raw line index 6 is a long blank gap (> 4s), represented by an Indicator.
            LyricsListItem.Indicator(afterLineIndex = 6, gapMs = 6000L, gapStartMs = 17000L, gapEndMs = 23000L, nextAgent = null),
            LyricsListItem.Line(7, LyricsEntry(23000L, "Line 7")),
        )

    @Test
    fun `blank separator omitted from merged list stays on preceding visible line`() {
        assertEquals(2, resolveActiveLyricsListIndex(sampleItems, 3))
    }

    @Test
    fun `trailing blank separator stays on last visible line`() {
        assertEquals(6, resolveActiveLyricsListIndex(sampleItems, 8))
    }

    @Test
    fun `long blank gap matches its interval indicator`() {
        assertEquals(5, resolveActiveLyricsListIndex(sampleItems, 6))
    }

    @Test
    fun `intro without indicator stays at first line`() {
        val noIntro = listOf(LyricsListItem.Line(1, LyricsEntry(1500L, "First")))
        assertEquals(0, resolveActiveLyricsListIndex(noIntro, 0))
    }

    @Test
    fun `drift target spans across omitted blank separator smoothly`() {
        assertEquals(Triple(10240L, 14000L, 3), resolveLyricsDriftTarget(sampleItems, activeListIndex = 2))
    }

    @Test
    fun `drift target skips background ad-lib and targets next indicator`() {
        assertEquals(Triple(14000L, 17000L, 5), resolveLyricsDriftTarget(sampleItems, activeListIndex = 3))
    }

    @Test
    fun `drift target skips word-synced line's own trailing indicator`() {
        val items =
            listOf(
                LyricsListItem.Line(1, LyricsEntry(1000L, "Sung")),
                LyricsListItem.Indicator(afterLineIndex = 1, gapMs = 5000L, gapStartMs = 3000L, gapEndMs = 8000L, nextAgent = null),
                LyricsListItem.Line(2, LyricsEntry(8000L, "Next")),
            )
        assertEquals(Triple(1000L, 8000L, 2), resolveLyricsDriftTarget(items, activeListIndex = 0))
    }

    @Test
    fun `drift target is null at last visible line`() {
        assertNull(resolveLyricsDriftTarget(sampleItems, activeListIndex = 6))
    }
}
