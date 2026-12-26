/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.utils

import android.net.Uri
import io.github.imaxray.arc.innertube.YouTube

object SearchRoutes {
    const val ROUTE = "search/{query}?filter={filter}"

    // Prefix query payloads so a literal "null" search is not confused with
    // an absent or undefined Navigation argument.
    private const val QUERY_ROUTE_PREFIX = "__arc_search_query__"

    // Encode the prefixed query as a route path segment before navigating.
    fun resultRoute(query: String, filter: YouTube.SearchFilter? = null): String {
        val base = "search/${Uri.encode(QUERY_ROUTE_PREFIX + query)}"
        val key = filter?.let(::encodeFilter)
        return if (key == null) base else "$base?filter=$key"
    }

    // Navigation already decodes path segments once, so only strip the prefix.
    // Decoding again would turn literal input like "%2F" into "/".
    fun decodeQuery(rawQuery: String): String =
        rawQuery.removePrefix(QUERY_ROUTE_PREFIX)

    // A search opens on Songs; All is a pill beside it.
    fun decodeFilter(rawFilter: String?): YouTube.SearchFilter =
        when (rawFilter) {
            "albums" -> YouTube.SearchFilter.FILTER_ALBUM
            "artists" -> YouTube.SearchFilter.FILTER_ARTIST
            "videos" -> YouTube.SearchFilter.FILTER_VIDEO
            "playlists" -> YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST
            else -> YouTube.SearchFilter.FILTER_SONG
        }

    private fun encodeFilter(filter: YouTube.SearchFilter): String? =
        when (filter) {
            YouTube.SearchFilter.FILTER_SONG -> "songs"
            YouTube.SearchFilter.FILTER_ALBUM -> "albums"
            YouTube.SearchFilter.FILTER_ARTIST -> "artists"
            YouTube.SearchFilter.FILTER_VIDEO -> "videos"
            YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST -> "playlists"
            else -> null
        }
}
