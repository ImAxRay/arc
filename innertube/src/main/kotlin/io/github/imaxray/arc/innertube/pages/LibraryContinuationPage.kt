package io.github.imaxray.arc.innertube.pages

import io.github.imaxray.arc.innertube.models.YTItem

data class LibraryContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
