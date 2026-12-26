package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.AlbumItem

data class ExplorePage(
    val newReleaseAlbums: List<AlbumItem>,
    val moodAndGenres: List<MoodAndGenres.Item>,
)
