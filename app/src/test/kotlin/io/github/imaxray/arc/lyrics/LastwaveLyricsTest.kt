package io.github.imaxray.arc.lyrics

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastwaveLyricsTest {
    private fun parse(lines: String) =
        LyricsUtils.parseLyrics(
            Json { ignoreUnknownKeys = true }.decodeFromString<LastwaveLyrics>("""{"id":1,"lines":[$lines]}""").lines.toLrc().orEmpty(),
        )

    @Test
    fun `a word without an end lasts until the next one, the last until the line ends`() {
        val line = parse(
            """{"start":61005,"end":63000,"text":"one two","isBg":false,"words":[{"text":"one ","start":61005},{"text":"two","start":62000}]}""",
        ).single()

        assertEquals(61005L, line.time)
        assertEquals("one two", line.text)
        assertEquals(listOf("one", "two"), line.words?.map { it.text })
        assertEquals(listOf(61.005 to 62.0, 62.0 to 63.0), line.words?.map { it.startTime to it.endTime })
    }

    @Test
    fun `lines without word timing stay line synced`() {
        val lines = parse("""{"start":1000,"end":2000,"text":"plain"},{"start":2000,"end":3000,"text":" "}""")

        assertEquals(listOf("plain"), lines.map { it.text })
        assertNull(lines.single().words)
    }

    @Test
    fun `duets and backing vocals are marked`() {
        val lines = parse(
            """{"start":1000,"text":"a","vocalist":"v1"},{"start":2000,"text":"b","vocalist":"v2"},{"start":3000,"text":"(oh)","isBg":true}""",
        )

        assertEquals(listOf("v1", "v2", null), lines.map { it.agent })
        assertTrue(lines.last().isBackground)
    }

    @Test
    fun `the version in the title is asked for first`() {
        assertEquals(
            listOf("dandelion (live)" to "Ariana Grande", "dandelion" to "Ariana Grande"),
            lastwaveSearches("dandelion (live)", "Ariana Grande"),
        )
        assertEquals(
            listOf("Shallow" to "Lady Gaga, Bradley Cooper", "Shallow" to "Lady Gaga"),
            lastwaveSearches("Shallow", "Lady Gaga, Bradley Cooper"),
        )
    }

    @Test
    fun `a new source keeps its default place in a saved order`() {
        val saved = "KuGou,BetterLyrics,LrcLib,Paxsenix,LyricsPlus,Zemer,YouTubeSubtitle,YouTube"

        assertEquals(
            listOf("Lastwave") + saved.split(","),
            LyricsProviderRegistry.deserializeProviderOrder(saved),
        )
        assertEquals(
            "KuGou,BetterLyrics,LrcLib,Paxsenix,LyricsPlus,Lastwave,Zemer,YouTubeSubtitle,YouTube".split(","),
            LyricsProviderRegistry.deserializeProviderOrder("KuGou,BetterLyrics,LrcLib,Paxsenix,LyricsPlus,Lastwave,Zemer,YouTubeSubtitle,YouTube"),
        )
        assertEquals(LyricsProviderRegistry.getDefaultProviderOrder(), LyricsProviderRegistry.deserializeProviderOrder("YouTube"))
    }
}
