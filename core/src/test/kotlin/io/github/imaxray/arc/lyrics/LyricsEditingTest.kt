package io.github.imaxray.arc.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsEditingTest {
    @Test
    fun `standard LRC parses shout, bg, and agent tags in any order`() {
        val raw = """
            [00:05.00]{shout}WAKE UP
            [00:08.50]{agent:v2}{shout}RIGHT NOW
            [00:10.00] {bg} (echo)
            [00:12.25]{agent:v1000}All together
        """.trimIndent()

        val entries = LyricsUtils.parseLyrics(raw)
        assertEquals(4, entries.size)

        assertTrue(entries[0].isShout)
        assertEquals("WAKE UP", entries[0].text)

        assertTrue(entries[1].isShout)
        assertEquals("v2", entries[1].agent)
        assertEquals("RIGHT NOW", entries[1].text)

        assertTrue(entries[2].isBackground)
        assertEquals("(echo)", entries[2].text)

        assertEquals("v1000", entries[3].agent)
        assertFalse(entries[3].isShout)
        assertEquals("All together", entries[3].text)
    }

    @Test
    fun `timestamp formatting and stamping round-trips cleanly`() {
        assertEquals("[01:05.23]", formatLrcTimestamp(65_234L))
        assertEquals("<01:05.23>", formatWordTimestamp(65_234L))

        val (stamped, cursor1) = stampLineWithTime("Hello world\nSecond line", 3, 12_340L)
        assertEquals("[00:12.34]Hello world\nSecond line", stamped)
        assertTrue(cursor1 >= 10)

        val (replaced, _) = stampLineWithTime(stamped, 12, 25_000L)
        assertEquals("[00:25.00]Hello world\nSecond line", replaced)
    }

    @Test
    fun `effect tags toggle cleanly after leading timestamp`() {
        val line = "[00:10.00]Hello world"
        val (withShout, c1) = toggleLineEffectTag(line, 12, "{shout}")
        assertEquals("[00:10.00]{shout}Hello world", withShout)

        val (withAgent, c2) = toggleLineEffectTag(withShout, c1, "{agent:v2}")
        assertEquals("[00:10.00]{agent:v2}{shout}Hello world", withAgent)

        val (switchedAgent, c3) = toggleLineEffectTag(withAgent, c2, "{agent:v1}")
        assertEquals("[00:10.00]{agent:v1}{shout}Hello world", switchedAgent)

        val (removedShout, _) = toggleLineEffectTag(switchedAgent, c3, "{shout}")
        assertEquals("[00:10.00]{agent:v1}Hello world", removedShout)
    }

    @Test
    fun `timing blocks parse and serialize preserving tags and breaks`() {
        val raw = """
            [00:01.00]{shout}First line
            [00:05.00]
            Second line
        """.trimIndent()

        val blocks = parseTimingBlocks(raw)
        assertEquals(3, blocks.size)
        assertEquals(1_000L, blocks[0].timeMs)
        assertEquals("{shout}First line", blocks[0].text)
        assertTrue(blocks[1].isBreak)
        assertEquals(5_000L, blocks[1].timeMs)
        assertNull(blocks[2].timeMs)
        assertEquals("Second line", blocks[2].text)

        val retimed = blocks.toMutableList().apply {
            this[2] = this[2].copy(timeMs = 10_500L)
        }
        assertEquals(
            "[00:01.00]{shout}First line\n[00:05.00]\n[00:10.50]Second line",
            serializeTimingBlocks(retimed),
        )
    }

    @Test
    fun `timing blocks keep word timings and header lines, shifting words with the line`() {
        val raw = "[ar:Someone]\n[00:01.00]<00:01.00>Hello <00:01.50>world\n[00:03.00]Plain"
        val blocks = parseTimingBlocks(raw)
        val header = lyricsHeaderLines(raw)
        assertEquals("Hello world", blocks[0].displayText())
        assertEquals(raw, serializeTimingBlocks(blocks, header))

        val moved = blocks.toMutableList().apply { this[0] = this[0].copy(timeMs = 2_000L) }
        assertEquals(
            "[ar:Someone]\n[00:02.00]<00:02.00>Hello <00:02.50>world\n[00:03.00]Plain",
            serializeTimingBlocks(moved, header),
        )
        val cleared = blocks.toMutableList().apply { this[0] = this[0].copy(timeMs = null) }
        assertEquals("Hello world", serializeTimingBlocks(cleared).lines().first())
        assertEquals("<00:01.00>Hello <00:01.50>world", blocks[0].withTextReplaced("Hello world").text)
    }

    @Test
    fun `word timing continuation lines stay with their line through an edit round trip`() {
        val raw = "[00:01.00]Hello world\n<Hello:1.0:1.4|world:1.5:2.0>\n[00:03.00]Next line\n<Next:3.0:3.3|line:3.4:3.9>"
        val blocks = parseTimingBlocks(raw)
        assertEquals(2, blocks.size)
        assertEquals(raw, serializeTimingBlocks(blocks))
        assertEquals(
            LyricsUtils.parseLyrics(raw).map { it.words },
            LyricsUtils.parseLyrics(serializeTimingBlocks(blocks)).map { it.words },
        )

        val moved = blocks.toMutableList().apply { this[1] = this[1].copy(timeMs = 4_000L) }
        val words = LyricsUtils.parseLyrics(serializeTimingBlocks(moved)).last().words!!
        assertEquals(4.0, words.first().startTime, 0.001)
        assertEquals(4.9, words.last().endTime, 0.001)
    }

    @Test
    fun `readable preview strips rich sync tags and detects sync kind`() {
        val rich = "[00:01.00]{agent:v1}<00:01.00>Hello <00:01.50>world"
        assertEquals(LyricsSyncKind.WORD_SYNCED, detectLyricsSyncKind(rich))
        assertEquals("Hello world", readableLyricsPreview(rich))
        assertEquals(LyricsSyncKind.LINE_SYNCED, detectLyricsSyncKind("[00:01.00]Hello"))
        assertEquals(LyricsSyncKind.PLAIN, detectLyricsSyncKind("Hello\nWorld"))
        assertEquals(LyricsSyncKind.WORD_SYNCED, detectLyricsSyncKind("[00:10.890]Я ПЫЛЬ\n<Я:10.89:10.983|ПЫЛЬ:10.983:11.726>"))
        assertEquals(LyricsSyncKind.LINE_SYNCED, detectLyricsSyncKind("[00:01.000]<3 you\n[00:02.000]a > b"))
    }

    @Test
    fun `extracts lyrics from genius html, lrclib json, and raw lrc`() {
        val geniusHtml = """
            <html><body>
            <div data-lyrics-container="true"><div class="LyricsHeader__Container">12 Contributors</div>First line<br/>Second &amp; third</div>
            <div data-lyrics-container="true">Fourth line</div>
            </body></html>
        """.trimIndent()
        val geniusExtracted = extractLyricsFromWebContent("https://genius.com/artist-song-lyrics", geniusHtml, "text/html")
        assertEquals("First line\nSecond & third\n\nFourth line", geniusExtracted)

        val lrclibJson = """{"id":1,"plainLyrics":"Plain","syncedLyrics":"[00:01.00]Synced line\n[00:04.00]Next"}"""
        val lrcExtracted = extractLyricsFromWebContent("https://lrclib.net/api/get/1", lrclibJson, "application/json")
        assertEquals("[00:01.00]Synced line\n[00:04.00]Next", lrcExtracted)

        val rawLrc = "[00:00.50]Line one\n[00:03.00]Line two"
        assertNotNull(extractLyricsFromWebContent("https://example.com/song.lrc", rawLrc, "text/plain"))
    }

    @Test
    fun `timing block effects, clean text, time shift, and undo checkpoint rewind`() {
        val block = TimingBlock(text = "Wake up", timeMs = 10_000L)
        val shouted = block.withEffectToggled(LyricsEffect.SHOUT).withEffectToggled(LyricsEffect.V2)
        assertEquals(setOf(LyricsEffect.SHOUT, LyricsEffect.V2), shouted.effects())
        assertEquals("Wake up", shouted.displayText())
        assertEquals("{agent:v2}{shout}Stand up", shouted.withTextReplaced("Stand up").text)
        assertEquals("Wake up", shouted.withEffectsCleared().text)

        assertEquals(9_500L, block.withTimeShifted(-500L).timeMs)
        assertEquals(0L, block.withTimeShifted(-50_000L).timeMs)
        assertNull(TimingBlock(text = "Untimed", timeMs = null).withTimeShifted(500L).timeMs)

        val blocks = listOf(
            TimingBlock("Line 1", timeMs = 5_000L),
            TimingBlock("Line 2", timeMs = null),
        )
        // Within 1..6s of previous checkpoint -> seeks just before previous line for cue lead-in
        assertEquals(4_400L, computeUndoRewindTargetMs(blocks, undoneIndex = 1, undoneTimeMs = 8_000L, currentPosMs = 9_500L))
        // Far gap (>6s) -> seeks 2.5s before the undone line
        assertEquals(17_500L, computeUndoRewindTargetMs(blocks, undoneIndex = 1, undoneTimeMs = 20_000L, currentPosMs = 21_000L))
        // First line with no timestamp -> falls back to -4s
        assertEquals(6_000L, computeUndoRewindTargetMs(blocks, undoneIndex = 0, undoneTimeMs = null, currentPosMs = 10_000L))

        // Undo preserves original reference time instead of wiping to null
        val restamped = TimingBlock("Verse", timeMs = 12_000L, originalTimeMs = 10_000L, freshlyStamped = true)
        val undone = restamped.withUndoRestored()
        assertEquals(10_000L, undone.timeMs)
        assertFalse(undone.freshlyStamped)

        // Missed verse intro -> rewind to retry current line instead of stepping back
        val synced = listOf(
            TimingBlock("Intro", timeMs = 4_000L),
            TimingBlock("Verse 1", timeMs = 10_000L),
        )
        assertTrue(shouldRewindToRetryCurrentLine(synced, nextIndex = 1, nowMs = 11_000L, lastStampedIndex = 0, msSinceLastStamp = 500L, justRetried = false))
        // Immediate mistap right after stamping -> step back to previous line
        assertFalse(shouldRewindToRetryCurrentLine(synced, nextIndex = 1, nowMs = 4_800L, lastStampedIndex = 0, msSinceLastStamp = 800L, justRetried = false))
        // Second press right after a retry -> step back to previous line
        assertFalse(shouldRewindToRetryCurrentLine(synced, nextIndex = 1, nowMs = 11_000L, lastStampedIndex = 0, msSinceLastStamp = 500L, justRetried = true))
    }

    @Test
    fun `untouched lyrics through the editor are not an edit`() {
        val raw = "[ar:Someone]\n[00:01.00]First <00:01.20>line\n\n[00:03.50]Second line\n"
        val roundTrip = serializeTimingBlocks(parseTimingBlocks(raw), lyricsHeaderLines(raw))
        assertFalse(lyricsEdited(raw, roundTrip))
        assertFalse(lyricsEdited(raw, raw))
    }

    @Test
    fun `a cleared or moved time is an edit`() {
        val raw = "[00:01.00]First line\n[00:03.50]Second line"
        val blocks = parseTimingBlocks(raw).toMutableList()
        blocks[1] = blocks[1].copy(timeMs = null)
        assertTrue(lyricsEdited(raw, serializeTimingBlocks(blocks)))
        assertTrue(lyricsEdited(raw, raw.replace("03.50", "03.60")))
    }
}
