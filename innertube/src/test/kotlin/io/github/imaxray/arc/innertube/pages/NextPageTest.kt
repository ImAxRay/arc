package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.Artist
import io.github.imaxray.arc.innertube.models.PlaylistPanelVideoRenderer
import io.github.imaxray.arc.innertube.models.splitBySeparator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class NextPageTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun song(byline: String) =
        NextPage.fromPlaylistPanelVideoRenderer(
            json.decodeFromString<PlaylistPanelVideoRenderer>(
                """{
                "title":{"runs":[{"text":"Song"}]}, "lengthText":{"runs":[{"text":"1:15"}]},
                "longBylineText":{"runs":$byline}, "videoId":"v", "selected":false,
                "thumbnail":{"thumbnails":[{"url":"t","width":1,"height":1}]},
                "navigationEndpoint":{"watchEndpoint":{"videoId":"v"}}
            }""",
            ),
        )!!

    private val album = """{"text":"Album","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_x",
        "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ALBUM"}}}}}"""

    @Test
    fun `keeps artist names that have no YouTube page`() {
        val item = song("""[{"text":"yarikleannn"},{"text":" • "},$album,{"text":" • "},{"text":"2026"}]""")
        assertEquals(listOf(Artist("yarikleannn", null)), item.artists)
        assertEquals("Album", item.album?.name)
    }

    @Test
    fun `linked artists win over plain ones`() {
        val linked = """{"text":"A","navigationEndpoint":{"browseEndpoint":{"browseId":"UCa",
            "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}"""
        val item = song("""[$linked,{"text":" & "},{"text":"B"},{"text":" • "},$album]""")
        assertEquals(listOf(Artist("A", "UCa")), item.artists)
    }

    @Test
    fun `search and home helpers keep plain artists and skip type labels or metadata`() {
        fun runs(raw: String) = json.decodeFromString<io.github.imaxray.arc.innertube.models.Runs>("""{"runs":$raw}""").runs!!.splitBySeparator()

        // Unfiltered search (English & Russian)
        assertEquals(
            listOf(Artist("yarikleannn", null)),
            PageHelper.extractSongArtistsOrPlain(runs("""[{"text":"Song"},{"text":" • "},{"text":"yarikleannn"}]""")),
        )
        assertEquals(
            listOf(Artist("yarikleannn", null)),
            PageHelper.extractSongArtistsOrPlain(runs("""[{"text":"Трек"},{"text":" • "},{"text":"yarikleannn"}]""")),
        )
        // Filtered song search (no type prefix; album link + duration follow artist)
        assertEquals(
            listOf(Artist("yarikleannn", null)),
            PageHelper.extractSongArtistsOrPlain(runs("""[{"text":"yarikleannn"},{"text":" • "},$album,{"text":" • "},{"text":"1:47"}]""")),
        )
        // Album search & card shelf (type prefix at index 0, artist at index 1, year at index 2)
        assertEquals(
            listOf(Artist("yarikleannn", null)),
            PageHelper.extractArtistsOrPlain(runs("""[{"text":"Album"},{"text":" • "},{"text":"yarikleannn"},{"text":" • "},{"text":"2026"}]"""), hasTypePrefix = true),
        )
        // Does not mistake a year, duration, or play count for an artist
        assertEquals(
            emptyList<Artist>(),
            PageHelper.extractArtistsOrPlain(runs("""[{"text":"Single"},{"text":" • "},{"text":"2026"}]"""), hasTypePrefix = true),
        )
        assertEquals(
            emptyList<Artist>(),
            PageHelper.extractPlainArtists(runs("""[{"text":"21 plays"}]""").first()),
        )
    }
}
