package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.Album
import io.github.imaxray.arc.innertube.models.Artist
import io.github.imaxray.arc.innertube.models.BrowseEndpoint
import io.github.imaxray.arc.innertube.models.PlaylistPanelVideoRenderer
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.innertube.models.oddElements
import io.github.imaxray.arc.innertube.models.splitBySeparator
import io.github.imaxray.arc.innertube.utils.parseTime

data class NextResult(
    val title: String? = null,
    val items: List<SongItem>,
    val currentIndex: Int? = null,
    val lyricsEndpoint: BrowseEndpoint? = null,
    val relatedEndpoint: BrowseEndpoint? = null,
    val continuation: String?,
    val endpoint: WatchEndpoint, // current or continuation next endpoint
)

object NextPage {
    fun fromPlaylistPanelVideoRenderer(renderer: PlaylistPanelVideoRenderer): SongItem? {
        val longByLineRuns = renderer.longBylineText?.runs?.splitBySeparator() ?: return null

        // Extract library tokens using the new method that properly handles multiple toggle items
        val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

        return SongItem(
            id = renderer.videoId
                ?: renderer.navigationEndpoint.watchEndpoint?.videoId
                ?: return null,
            title =
                renderer.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text ?: return null,
            artists = PageHelper.extractArtists(renderer.longBylineText.runs).ifEmpty {
                // artists without a YouTube Music page come as plain text before the first " • "
                longByLineRuns.firstOrNull()?.oddElements()?.mapNotNull { run ->
                    run.text.trim().takeIf { it.isNotEmpty() }?.let { Artist(it, null) }
                }.orEmpty()
            },
            album =
                longByLineRuns
                    .getOrNull(1)
                    ?.firstOrNull()
                    ?.takeIf {
                        it.navigationEndpoint?.browseEndpoint != null
                    }?.let {
                        Album(
                            name = it.text,
                            id = it.navigationEndpoint?.browseEndpoint?.browseId!!,
                        )
                    },
            duration =
                renderer.lengthText
                    ?.runs
                    ?.firstOrNull()
                    ?.text
                    ?.parseTime() ?: return null,
            musicVideoType = renderer.navigationEndpoint.musicVideoType,
            thumbnail =
                renderer.thumbnail.thumbnails
                    .lastOrNull()
                    ?.url ?: return null,
            explicit =
                renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
            libraryAddToken = libraryTokens.addToken,
            libraryRemoveToken = libraryTokens.removeToken
        )
    }
}
