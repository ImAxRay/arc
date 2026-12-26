package io.github.imaxray.arc.playback

enum class PlaybackErrorKind {
    AUDIO_RENDERER,
    RANGE_NOT_SATISFIABLE,
    PAGE_RELOAD,
    EXPIRED_URL,
    FILE_NOT_FOUND,
    REMOTE,
    OFFLINE,
    NETWORK,
    STREAM_CLIENT,
    UNRECOVERABLE,
}

/** What the player error says, read off the platform exception by the app. */
data class PlaybackErrorFacts(
    /** The first HTTP response code in the cause chain. */
    val httpResponseCode: Int? = null,
    /** The error's message and its first two causes' messages. */
    val messages: List<String?> = emptyList(),
    val audioTrackFailed: Boolean = false,
    val fileNotFound: Boolean = false,
    val remoteError: Boolean = false,
    val connectionFailed: Boolean = false,
    val streamClientFailed: Boolean = false,
)

object PlaybackErrorPolicy {
    const val MAX_RETRY_PER_SONG = 3
    const val MAX_NETWORK_RETRIES = 10
    const val MAX_CONSECUTIVE_ERRORS = 5
    const val RETRY_DELAY_MS = 1000L

    private val reloadKeywords =
        listOf(
            "page needs to be reloaded",
            "needs to be reloaded",
            "pagina deve essere ricaricata",
            "la pagina deve essere ricaricata",
            "deve essere ricaricata",
            "page must be reloaded",
        )

    fun isExpiredUrl(httpResponseCode: Int?) = httpResponseCode == 403 || httpResponseCode == 410

    fun isRangeNotSatisfiable(httpResponseCode: Int?) = httpResponseCode == 416

    fun isPageReload(messages: List<String?>): Boolean =
        messages.any { message ->
            val lower = message?.lowercase() ?: return@any false
            reloadKeywords.any { lower.contains(it) }
        }

    /** The order is the recovery priority: the first kind that matches wins. */
    fun classify(
        facts: PlaybackErrorFacts,
        isNetworkConnected: Boolean,
    ): PlaybackErrorKind =
        when {
            facts.audioTrackFailed -> PlaybackErrorKind.AUDIO_RENDERER
            isRangeNotSatisfiable(facts.httpResponseCode) -> PlaybackErrorKind.RANGE_NOT_SATISFIABLE
            isPageReload(facts.messages) -> PlaybackErrorKind.PAGE_RELOAD
            isExpiredUrl(facts.httpResponseCode) -> PlaybackErrorKind.EXPIRED_URL
            facts.fileNotFound -> PlaybackErrorKind.FILE_NOT_FOUND
            facts.remoteError -> PlaybackErrorKind.REMOTE
            !isNetworkConnected -> PlaybackErrorKind.OFFLINE
            facts.connectionFailed -> PlaybackErrorKind.NETWORK
            facts.streamClientFailed -> PlaybackErrorKind.STREAM_CLIENT
            else -> PlaybackErrorKind.UNRECOVERABLE
        }

    /** Audio output errors in a row, this one included; a minute without one starts the count over. */
    fun audioErrorsInRow(before: Int, msSinceLast: Long) = if (msSinceLast < 60_000L) before + 1 else 1

    fun hasExceededSongRetries(retries: Int) = retries >= MAX_RETRY_PER_SONG

    /** Exponential backoff while offline: 3s, 6s, 12s, 24s, then 30s. */
    fun networkRetryDelayMs(retryCount: Int): Long = minOf(3000L * (1 shl retryCount), 30000L)
}
