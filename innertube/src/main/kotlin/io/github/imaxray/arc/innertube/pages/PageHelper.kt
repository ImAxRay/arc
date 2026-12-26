package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.Artist
import io.github.imaxray.arc.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ARTIST
import io.github.imaxray.arc.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_LIBRARY_ARTIST
import io.github.imaxray.arc.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_USER_CHANNEL
import io.github.imaxray.arc.innertube.models.Menu
import io.github.imaxray.arc.innertube.models.MusicResponsiveListItemRenderer.FlexColumn
import io.github.imaxray.arc.innertube.models.Run
import io.github.imaxray.arc.innertube.models.oddElements
import io.github.imaxray.arc.innertube.utils.parseTime

object PageHelper {
    /** The "2.3M plays" text from a song row. It has digits and letters and doesn't link anywhere, unlike every other part of the row. */
    fun extractPlaysText(columns: List<List<Run>?>): String? =
        columns
            .drop(1)
            .flatMap { it.orEmpty() }
            .firstOrNull { run ->
                run.navigationEndpoint == null &&
                    run.text.firstOrNull()?.isDigit() == true &&
                    run.text.any { it.isLetter() }
            }?.text

    // Icon types for library management (YouTube changed these in Feb 2026)
    // Old icons: LIBRARY_ADD (not in library), LIBRARY_SAVED/LIBRARY_REMOVE (in library)
    // New icons: BOOKMARK_BORDER (not in library), BOOKMARK (in library)
    // Note: KEEP/KEEP_OFF are for "Pin to Listen Again" - different from library!
    private val LIBRARY_ADD_ICONS = setOf("LIBRARY_ADD", "BOOKMARK_BORDER")
    private val LIBRARY_SAVED_ICONS = setOf("LIBRARY_SAVED", "BOOKMARK", "LIBRARY_REMOVE")
    private val ALL_LIBRARY_ICONS = LIBRARY_ADD_ICONS + LIBRARY_SAVED_ICONS

    /**
     * Data class to hold both library feedback tokens extracted from a menu
     */
    data class LibraryFeedbackTokens(
        val addToken: String?, // Token to add song to library (from BOOKMARK_BORDER)
        val removeToken: String?, // Token to remove song from library (from BOOKMARK)
    )

    /**
     * Check if an icon type is a library-related icon (for filtering menu items)
     * Excludes KEEP/KEEP_OFF which are for "Pin to Listen Again"
     */
    fun isLibraryIcon(iconType: String?): Boolean {
        if (iconType == null) return false
        // Exclude KEEP/KEEP_OFF (Listen Again pins)
        if (iconType == "KEEP" || iconType == "KEEP_OFF") return false
        return iconType in ALL_LIBRARY_ICONS || iconType.startsWith("LIBRARY_")
    }

    /**
     * Check if an icon type indicates the song is NOT in library (add state)
     */
    fun isAddLibraryIcon(iconType: String?): Boolean = iconType in LIBRARY_ADD_ICONS

    /**
     * Check if an icon type indicates the song IS in library (saved/remove state)
     */
    fun isSavedLibraryIcon(iconType: String?): Boolean = iconType in LIBRARY_SAVED_ICONS

    fun extractRuns(
        columns: List<FlexColumn>,
        typeLike: String,
    ): List<Run> {
        val filteredRuns = mutableListOf<Run>()
        for (column in columns) {
            val runs =
                column.musicResponsiveListItemFlexColumnRenderer.text?.runs
                    ?: continue

            for (run in runs) {
                val typeStr =
                    run.navigationEndpoint
                        ?.watchEndpoint
                        ?.watchEndpointMusicSupportedConfigs
                        ?.watchEndpointMusicConfig
                        ?.musicVideoType
                        ?: run.navigationEndpoint
                            ?.browseEndpoint
                            ?.browseEndpointContextSupportedConfigs
                            ?.browseEndpointContextMusicConfig
                            ?.pageType
                        ?: continue

                if (typeLike in typeStr) {
                    filteredRuns.add(run)
                }
            }
        }
        return filteredRuns
    }

    /**
     * Extract library feedback tokens from a list of menu items.
     *
     * This function iterates through ALL toggle menu items and extracts tokens
     * based on their icon types, ensuring we don't confuse library tokens with
     * "Pin to Listen Again" tokens (KEEP/KEEP_OFF).
     *
     * YouTube's icon system (Feb 2026):
     * - BOOKMARK_BORDER: Song NOT in library -> defaultToken = ADD, toggledToken = REMOVE
     * - BOOKMARK: Song IS in library -> defaultToken = REMOVE, toggledToken = ADD
     * - KEEP/KEEP_OFF: "Pin to Listen Again" - COMPLETELY DIFFERENT, must be ignored!
     *
     * @param menuItems The list of menu items to search through
     * @return LibraryFeedbackTokens containing both add and remove tokens
     */
    fun extractLibraryTokensFromMenuItems(menuItems: List<Menu.MenuRenderer.Item>?): LibraryFeedbackTokens {
        if (menuItems == null) return LibraryFeedbackTokens(null, null)

        var addToken: String? = null
        var removeToken: String? = null

        for (item in menuItems) {
            val toggleRenderer = item.toggleMenuServiceItemRenderer ?: continue
            val iconType = toggleRenderer.defaultIcon.iconType

            // Skip KEEP/KEEP_OFF icons (Pin to Listen Again) - these are NOT library actions
            if (iconType == "KEEP" || iconType == "KEEP_OFF") continue

            // Only process library-related icons
            if (!isLibraryIcon(iconType)) continue

            val defaultToken = toggleRenderer.defaultServiceEndpoint.feedbackEndpoint?.feedbackToken
            val toggledToken = toggleRenderer.toggledServiceEndpoint?.feedbackEndpoint?.feedbackToken

            // Determine which token is which based on icon type
            when {
                isAddLibraryIcon(iconType) -> {
                    // BOOKMARK_BORDER or LIBRARY_ADD: default=add, toggled=remove
                    if (addToken == null) addToken = defaultToken
                    if (removeToken == null) removeToken = toggledToken
                }

                isSavedLibraryIcon(iconType) -> {
                    // BOOKMARK or LIBRARY_SAVED/REMOVE: default=remove, toggled=add
                    if (removeToken == null) removeToken = defaultToken
                    if (addToken == null) addToken = toggledToken
                }
            }
        }

        return LibraryFeedbackTokens(addToken, removeToken)
    }

    fun extractArtists(runs: List<Run>?): List<Artist> =
        runs.orEmpty().mapNotNull { run ->
            val endpoint = run.navigationEndpoint?.browseEndpoint ?: return@mapNotNull null
            val pageType = endpoint.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType
            if (run.text.isBlank() ||
                !(
                    pageType == MUSIC_PAGE_TYPE_ARTIST || pageType == MUSIC_PAGE_TYPE_LIBRARY_ARTIST ||
                        pageType == MUSIC_PAGE_TYPE_USER_CHANNEL || pageType == null && endpoint.browseId.startsWith("UC")
                )
            ) {
                null
            } else {
                Artist(run.text.trim(), endpoint.browseId)
            }
        }

    /**
     * Plain-text artist names from a single `splitBySeparator()` section when YouTube Music gives
     * no artist channel link (e.g. `yarikleannn`). Skips linked non-artists, durations, years, and play/view counts.
     */
    fun extractPlainArtists(section: List<Run>?): List<Artist> =
        section
            ?.takeIf { runs -> runs.all { it.navigationEndpoint == null } }
            ?.oddElements()
            ?.mapNotNull { run ->
                val name = run.text.trim()
                if (name.isEmpty() || name.isMetadataToken()) null else Artist(name, null)
            }.orEmpty()

    /**
     * Linked artists from [sections], falling back to plain-text artists from the artist slot
     * (`sections[1]` when a type label like "Song"/"Album" leads, otherwise `sections[0]`).
     */
    fun extractArtistsOrPlain(
        sections: List<List<Run>>?,
        hasTypePrefix: Boolean = false,
    ): List<Artist> {
        if (sections.isNullOrEmpty()) return emptyList()
        return extractArtists(sections.flatten()).ifEmpty {
            val slot = if (hasTypePrefix) sections.getOrNull(1) else sections.firstOrNull()
            extractPlainArtists(slot)
        }
    }

    /**
     * Song artist extractor for surfaces that may or may not prefix the subtitle with a localized
     * type label (`["Song", " • ", "artist", ...]` in unfiltered search vs `["artist", " • ", album, " • ", "1:47"]` in filtered).
     * Does not treat localized metadata-only rows like `["canción", " • ", "14 m reproducciones"]` as artists.
     */
    fun extractSongArtistsOrPlain(sections: List<List<Run>>?): List<Artist> {
        if (sections.isNullOrEmpty()) return emptyList()
        return extractArtists(sections.flatten()).ifEmpty {
            if (sections.size == 1) {
                extractPlainArtists(sections[0])
            } else {
                val second = sections[1]
                val secondIsAlbum = second.any { run ->
                    val ep = run.navigationEndpoint?.browseEndpoint ?: return@any false
                    ep.isAlbumEndpoint || ep.browseId.startsWith("MPREb_")
                }
                if (secondIsAlbum) {
                    extractPlainArtists(sections[0])
                } else {
                    extractPlainArtists(second)
                }
            }
        }
    }

    fun extractDuration(runs: List<Run>?): Int? =
        runs.orEmpty().firstNotNullOfOrNull { run ->
            run.text
                .trim()
                .takeIf { it.isDurationText() }
                ?.parseTime()
        }

    private fun String.isDurationText(): Boolean = matches(Regex("""\d{1,2}[:.,]\d{2}(?:[:.,]\d{2})?"""))

    private fun String.isMetadataToken(): Boolean =
        isDurationText() ||
            matches(Regex("""\d{4}""")) ||
            (first().isDigit() && any(Char::isLetter))
}
