package io.github.imaxray.arc.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcTimeTest {
    @Test
    fun `plain and repeated lrc stamps become milliseconds`() {
        val parsed = LyricsUtils.parseLyrics("[01:02.50]Hello\n[00:05.123][02:00.00]Again")
        assertEquals(listOf(5_123L to "Again", 62_500L to "Hello", 120_000L to "Again"), parsed.map { it.time to it.text })
    }

    @Test
    fun `rich sync line starts at its stamp`() {
        val parsed = LyricsUtils.parseLyrics("[01:10.00]<01:10.00>Two <01:10.40>words")
        assertEquals(70_000L, parsed.single().time)
        assertEquals(listOf("Two", "words"), parsed.single().words!!.map { it.text.trim() })
    }

    @Test
    fun `timestamps past 99 minutes parse in standard, rich sync, and editor blocks`() {
        val parsed = LyricsUtils.parseLyrics("[99:59.50]Before\n[100:00.00]Hundred\n[246:35.123]End")
        assertEquals(
            listOf(5_999_500L to "Before", 6_000_000L to "Hundred", 14_795_123L to "End"),
            parsed.map { it.time to it.text },
        )

        val rich = LyricsUtils.parseLyrics("[120:05.00]<120:05.00>Long <120:05.50>track")
        assertEquals(7_205_000L, rich.single().time)
        assertEquals(listOf("Long", "track"), rich.single().words!!.map { it.text.trim() })

        val blocks = parseTimingBlocks("[105:12.34]Deep into the mix")
        assertEquals(6_312_340L, blocks.single().timeMs)
        assertEquals("Deep into the mix", blocks.single().displayText())
    }
}
