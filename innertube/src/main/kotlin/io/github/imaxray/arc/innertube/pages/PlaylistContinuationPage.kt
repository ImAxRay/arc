package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.SongItem

data class PlaylistContinuationPage(
    val songs: List<SongItem>,
    val continuation: String?,
)
