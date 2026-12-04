package io.github.imaxray.arc.playback

/**
 * How much of each song to read into the cache ahead of a tap: songs on screen get their first ~3 s, enough
 * to start at once; the next song in the queue gets more. Fewer and smaller on metered networks.
 */
object ReadAheadPlan {
    const val QUEUE_LOOKAHEAD = 3
    private const val WARM_SONGS = 8
    private const val WARM_SONGS_METERED = 3
    private const val WARM_SONGS_ON_SCREEN = 25
    private const val WARM_BYTES = 256 * 1024L
    private const val NEXT_SONG_BYTES = 1024 * 1024L
    private const val START_READ_BYTES = 64 * 1024L
    private const val LOSSLESS_START_BYTES = 400 * 1024L
    private const val WARM_BYTES_METERED = 96 * 1024L

    fun plan(mediaIds: List<String>, why: String, metered: Boolean, isLossless: (String) -> Boolean): List<Pair<String, Long>> {
        val limit = when {
            metered -> WARM_SONGS_METERED
            why == "screen" -> WARM_SONGS_ON_SCREEN
            else -> WARM_SONGS
        }
        return mediaIds.distinct().take(limit).mapIndexed { i, id ->
            id to when {
                isLossless(id) -> if (metered) WARM_BYTES_METERED else LOSSLESS_START_BYTES
                metered -> START_READ_BYTES
                why == "queue" && i == 0 -> NEXT_SONG_BYTES
                why == "queue" -> WARM_BYTES
                else -> START_READ_BYTES
            }
        }
    }
}
