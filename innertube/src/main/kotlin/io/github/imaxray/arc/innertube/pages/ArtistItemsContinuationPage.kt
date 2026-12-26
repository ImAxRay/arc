package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.YTItem

data class ArtistItemsContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
