package io.github.imaxray.arc.playback

import io.github.imaxray.arc.playback.PlaybackSource.ADDONS
import io.github.imaxray.arc.playback.PlaybackSource.DOWNLOADS
import io.github.imaxray.arc.playback.PlaybackSource.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceOrderTest {
    private fun pick(
        downloaded: Boolean,
        downloadsAt: Int,
        addonCached: Boolean = false,
        online: Boolean = true,
        strictOnly: Boolean = false,
        matches: Boolean = true,
        asked: MutableList<Int?> = mutableListOf(),
    ) = SourceOrder.pick(strictOnly, downloaded, downloadsAt, addonCached, online) { asked += it; matches }

    @Test
    fun `downloads on top skips add-ons for a downloaded song`() {
        val asked = mutableListOf<Int?>()
        assertEquals(DOWNLOADS, pick(downloaded = true, downloadsAt = 0, asked = asked))
        assertEquals(emptyList<Int?>(), asked)
    }

    @Test
    fun `only add-ons above downloads are asked for a downloaded song`() {
        val asked = mutableListOf<Int?>()
        assertEquals(ADDONS, pick(downloaded = true, downloadsAt = 1, asked = asked))
        assertEquals(listOf<Int?>(1), asked)
        assertEquals(DOWNLOADS, pick(downloaded = true, downloadsAt = 1, matches = false))
    }

    @Test
    fun `every add-on is asked before YouTube`() {
        val asked = mutableListOf<Int?>()
        assertEquals(ADDONS, pick(downloaded = false, downloadsAt = 0, asked = asked))
        assertNull(asked.single())
        assertEquals(YOUTUBE, pick(downloaded = false, downloadsAt = 2, matches = false))
    }

    @Test
    fun `offline asks no add-on but uses its cached audio`() {
        val asked = mutableListOf<Int?>()
        assertEquals(DOWNLOADS, pick(downloaded = true, downloadsAt = 2, online = false, asked = asked))
        assertEquals(YOUTUBE, pick(downloaded = false, downloadsAt = 0, online = false, asked = asked))
        assertEquals(emptyList<Int?>(), asked)
        assertEquals(ADDONS, pick(downloaded = false, downloadsAt = 0, online = false, addonCached = true))
    }

    @Test
    fun `strict mode always uses add-ons`() {
        assertEquals(ADDONS, pick(downloaded = true, downloadsAt = 0, strictOnly = true, matches = false))
    }
}
