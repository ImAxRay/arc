package io.github.imaxray.arc.playback

import kotlinx.serialization.Serializable

@Serializable
enum class AlbumTransitionMode {
    DEFAULT,
    GAPLESS,
    CROSSFADE,
}

@Serializable
data class AlbumTransition(
    val mode: AlbumTransitionMode = AlbumTransitionMode.DEFAULT,
    val seconds: Float? = null,
)

object CrossfadePolicy {
    fun normalizeAlbumTitle(title: String?): String? =
        title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /**
     * Resolves the effective crossfade duration in ms for a track transition, or 0L if gapless/off.
     * When [sameAlbum] is true, an explicit [albumOverride] takes precedence over both
     * [globalKeepAlbumsGapless] and [globalEnabled].
     */
    fun resolveDurationMs(
        globalEnabled: Boolean,
        globalDurationSeconds: Float,
        globalKeepAlbumsGapless: Boolean,
        sameAlbum: Boolean,
        albumOverride: AlbumTransition? = null,
    ): Long {
        val defaultMs = (globalDurationSeconds.coerceAtLeast(0f) * 1000f).toLong()
        if (sameAlbum) {
            return when (albumOverride?.mode ?: AlbumTransitionMode.DEFAULT) {
                AlbumTransitionMode.GAPLESS -> 0L
                AlbumTransitionMode.CROSSFADE -> {
                    val customMs = albumOverride?.seconds?.coerceAtLeast(0f)?.let { (it * 1000f).toLong() }
                    customMs ?: defaultMs.takeIf { it > 0L } ?: 3_000L
                }
                AlbumTransitionMode.DEFAULT -> {
                    if (!globalEnabled || globalKeepAlbumsGapless) 0L else defaultMs
                }
            }
        }
        return if (globalEnabled) defaultMs else 0L
    }
}
