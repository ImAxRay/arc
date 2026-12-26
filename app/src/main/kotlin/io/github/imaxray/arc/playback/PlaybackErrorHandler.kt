package io.github.imaxray.arc.playback

import android.os.SystemClock
import android.media.MediaCodec
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import io.github.imaxray.arc.arc.AddonStreams
import io.github.imaxray.arc.arc.DriveMusic
import io.github.imaxray.arc.arc.SignedOut
import io.github.imaxray.arc.utils.InnerTubeXPlayer
import io.github.imaxray.arc.utils.reportException
import io.github.imaxray.arc.playback.PlaybackErrorFacts
import io.github.imaxray.arc.playback.PlaybackErrorKind
import io.github.imaxray.arc.playback.PlaybackErrorPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Recovers [MusicService]'s player from playback errors: refreshes streams, clears caches, waits for
 * the network and skips or stops when retries run out. Main thread only.
 */
internal class PlaybackErrorHandler(
    private val scope: CoroutineScope,
    private val songUrlCache: StreamUrlCache,
    private val playerCache: Cache,
    private val waitingForNetworkConnection: MutableStateFlow<Boolean>,
    private val isNetworkConnected: StateFlow<Boolean>,
    private val host: Host,
) {
    interface Host {
        val player: ExoPlayer

        /** False until the service has created its player. */
        val hasPlayer: Boolean
        val isPlayerInitialized: Boolean
        val isCasting: Boolean
        val wasPlayingBeforeAudioFocusLoss: Boolean
        val hasAudioFocus: Boolean

        fun autoSkipNextOnError(): Boolean
    }

    private var consecutivePlaybackErr = 0
    private var retryJob: Job? = null
    private var cacheClearJob: Job? = null
    private var retryCount = 0
    private var initialBufferRecoveryJob: Job? = null
    private var initialBufferRecoveryAttemptedMediaId: String? = null
    // True only when stopOnError() paused playback purely because of a network outage
    // (waitOnNetworkError exhausting its attempts). Lets triggerRetry() know it's safe —
    // and necessary — to explicitly resume playback once connectivity returns, rather than
    // leaving the player "prepared but paused" forever.
    private var pausedDueToNetworkError = false

    private var audioErrorsInRow = 0
    private var lastAudioErrorAt = 0L

    private var currentMediaIdRetryCount = mutableMapOf<String, Int>()

    private fun waitOnNetworkError() {
        if (waitingForNetworkConnection.value) return

        // Always arm the reconnect listener (connectivityObserver.networkStatus.collect)
        // before anything else can return early. Previously, hitting PlaybackErrorPolicy.MAX_NETWORK_RETRIES while
        // still offline called stopOnError() and returned WITHOUT setting
        // waitingForNetworkConnection = true. That meant the "isConnected && waitingFor...
        // -> triggerRetry()" listener never fired once the network actually came back —
        // the player was left paused in a post-error state, and since ExoPlayer requires an
        // explicit prepare() after a fatal error before play() does anything, no song would
        // play again until the app was killed and relaunched (which recreates the player).
        waitingForNetworkConnection.value = true
        pausedDueToNetworkError = false

        if (retryCount >= PlaybackErrorPolicy.MAX_NETWORK_RETRIES) {
            Timber.tag(TAG).w("Max retry count (${PlaybackErrorPolicy.MAX_NETWORK_RETRIES}) reached, pausing until network returns")
            pausedDueToNetworkError = true
            stopOnError()
            retryCount = 0
            // Don't schedule another backoff job — we're out of attempts for now — but stay
            // "waiting" so the connectivity listener can still auto-resume on reconnect.
            retryJob?.cancel()
            return
        }

        retryJob?.cancel()
        retryJob =
            scope.launch {
                val delayMs = PlaybackErrorPolicy.networkRetryDelayMs(retryCount)
                Timber.tag(TAG).d("Waiting ${delayMs}ms before retry attempt ${retryCount + 1}/${PlaybackErrorPolicy.MAX_NETWORK_RETRIES}")
                delay(delayMs)

                if (isNetworkConnected.value && waitingForNetworkConnection.value) {
                    retryCount++
                    triggerRetry()
                }
                // If still offline when the timer fires, just let the job end — we stay
                // "waiting" and the connectivityObserver listener (not this job) is what
                // will catch the eventual reconnection and call triggerRetry().
            }
    }

    fun triggerRetry() {
        waitingForNetworkConnection.value = false
        retryJob?.cancel()
        val shouldResumePlayback = pausedDueToNetworkError
        pausedDueToNetworkError = false

        if (host.player.currentMediaItem != null) {
            // After 3+ failed retries, try to refresh the stream URL by seeking to current position
            // This forces ExoPlayer to re-resolve the data source and get a fresh URL
            if (retryCount > 3) {
                Timber.tag(TAG).d("Retry count > 3, attempting to refresh stream URL")
                val currentPosition = host.player.currentPosition
                host.player.seekTo(host.player.currentMediaItemIndex, currentPosition)
            }
            host.player.prepare()
            if (shouldResumePlayback) {
                // We explicitly paused this ourselves (stopOnError) purely because of the
                // network outage — playWhenReady is now false, so prepare() alone would just
                // sit there "ready but paused" until the user manually pressed play again on
                // this exact item. Resume explicitly so reconnecting actually resumes audio.
                host.player.playWhenReady = true
            }
            // Otherwise (we never force-paused), leave playWhenReady as-is and let the
            // player auto-resume on its own — this avoids stealing audio focus on ordinary
            // mid-stream retries where the user never lost the "should be playing" intent.
        }
    }

    private fun skipOnError() {
        /**
         * Auto skip to the next media item on error.
         *
         * To prevent a "runaway diesel engine" scenario, force the user to take action after
         * too many errors come up too quickly. Pause to show player "stopped" state
         */
        consecutivePlaybackErr += 1
        val nextWindowIndex = host.player.nextMediaItemIndex

        if (consecutivePlaybackErr <= PlaybackErrorPolicy.MAX_CONSECUTIVE_ERRORS && nextWindowIndex != C.INDEX_UNSET) {
            host.player.seekTo(nextWindowIndex, C.TIME_UNSET)
            host.player.prepare()
            if (!host.isCasting) {
                host.player.play()
            }
            return
        }

        host.player.pause()
        consecutivePlaybackErr = 0
    }

    private fun lostDriveSignIn(error: PlaybackException): Boolean =
        SignedOut.drive.value ||
            error.facts().httpResponseCode == 401 ||
            generateSequence<Throwable>(error) { it.cause }.any { it.message?.contains(DriveMusic.NOT_SIGNED_IN) == true }

    private fun skipPastDriveSongs() {
        val player = host.player
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        do {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        } while (index != C.INDEX_UNSET && DriveMusic.isDriveSong(player.getMediaItemAt(index).mediaId))
        if (index == C.INDEX_UNSET) {
            stopOnError()
            return
        }
        player.seekTo(index, C.TIME_UNSET)
        player.prepare()
        if (!host.isCasting) player.play()
    }

    private fun stopOnError() {
        host.player.pause()
    }

    fun updateInitialBufferRecovery(
        @Player.State playbackState: Int,
    ) {
        val mediaId = host.player.currentMediaItem?.mediaId
        val shouldWatch =
            playbackState == Player.STATE_BUFFERING &&
                host.player.playWhenReady &&
                host.player.currentPosition < INITIAL_BUFFER_RECOVERY_POSITION_MS &&
                mediaId != null &&
                initialBufferRecoveryAttemptedMediaId != mediaId

        if (!shouldWatch) {
            initialBufferRecoveryJob?.cancel()
            initialBufferRecoveryJob = null
            return
        }
        if (initialBufferRecoveryJob?.isActive == true) return

        initialBufferRecoveryJob =
            scope.launch {
                delay(INITIAL_BUFFER_RECOVERY_DELAY_MS)
                if (host.player.playbackState != Player.STATE_BUFFERING ||
                    !host.player.playWhenReady ||
                    host.player.currentPosition >= INITIAL_BUFFER_RECOVERY_POSITION_MS ||
                    host.player.currentMediaItem?.mediaId != mediaId
                ) {
                    return@launch
                }

                initialBufferRecoveryAttemptedMediaId = mediaId
                val failedStreamClient = songUrlCache.clientName(mediaId)
                Timber.tag(TAG).w(
                    "Initial stream stalled, refreshing mediaId=%s client=%s",
                    mediaId,
                    failedStreamClient ?: "unknown",
                )
                performAggressiveCacheClearAsync(mediaId)
                refreshStreamAndRetry(
                    mediaId = mediaId,
                    failedStreamClient = failedStreamClient,
                    refreshCipherConfig = false,
                    retryReason = "initial buffer stall",
                )
            }
    }

    private fun PlaybackException.facts(firstFailure: Boolean = false): PlaybackErrorFacts {
        val causeCode = (cause as? PlaybackException)?.errorCode
        return PlaybackErrorFacts(
            httpResponseCode =
                generateSequence(cause) { it.cause }
                    .firstNotNullOfOrNull { (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode },
            messages = listOf(message, cause?.message, cause?.cause?.message),
            audioTrackFailed =
                errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                    errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    causeCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                    causeCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            // ENOENT: the player cache listed a chunk whose file was evicted, so the bare media id was opened as a path
            fileNotFound =
                errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    causeCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    generateSequence(cause) { it.cause }.any { it is OtherFileCachedException } ||
                    // two files joined in the cache read as a broken one: start clean once before blaming the stream client
                    (firstFailure && errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED),
            remoteError = errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR,
            connectionFailed =
                errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    cause is java.net.ConnectException ||
                    cause is java.net.UnknownHostException ||
                    causeCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            streamClientFailed =
                errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
                    errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        )
    }

    fun onPlayerError(error: PlaybackException) {
        Timber.tag("ArcStart").i("player error on ${host.player.currentMediaItem?.mediaId}: ${error.errorCodeName} ${error.cause?.message}")

        if (!host.isPlayerInitialized) {
            Timber.tag(TAG).e(error, "Player error occurred but player not initialized")
            return
        }

        val mediaId = host.player.currentMediaItem?.mediaId
        val resolveFailure = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<com.metrolist.innertubex.extraction.StreamResolveException>().firstOrNull()
        val attempts = resolveFailure?.diagnostics?.attempts?.joinToString(prefix = " [", postfix = "]") { "${it.clientName}: ${it.outcome}" }.orEmpty()
        android.util.Log.w("ArcPlayback", "$mediaId at ${host.player.currentPosition} ms: ${error.errorCodeName} ${error.cause?.message}$attempts")
        val failedStreamClient = mediaId?.let(songUrlCache::clientName)
        Timber
            .tag(TAG)
            .w(error, "Player error occurred for $mediaId: errorCode=${error.errorCode}, message=${error.message}")
        reportException(error)

        // retrying can't fix a lost Drive sign-in: ask for it once and play on past the Drive songs
        if (mediaId != null && DriveMusic.isDriveSong(mediaId) && lostDriveSignIn(error)) {
            SignedOut.drive.value = true
            skipPastDriveSongs()
            return
        }

        if (isDecodingResourcesReclaimedError(error)) {
            handleDecodingResourcesReclaimedError(mediaId)
            return
        }

        if (mediaId != null && hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Song $mediaId has exceeded retry limit, skipping")
            currentMediaIdRetryCount.remove(mediaId)
            handleFinalFailure()
            return
        }

        if (mediaId != null) {
            performAggressiveCacheClearAsync(mediaId)
        }

        when (PlaybackErrorPolicy.classify(error.facts(firstFailure = mediaId != null && mediaId !in currentMediaIdRetryCount), isNetworkConnected.value)) {
            PlaybackErrorKind.AUDIO_RENDERER -> {
                Timber.tag(TAG).d("AudioTrack error detected (${error.errorCode}), performing safe recovery")
                handleAudioRendererError(mediaId)
                return
            }

            PlaybackErrorKind.RANGE_NOT_SATISFIABLE -> {
                Timber.tag(TAG).d("Range Not Satisfiable (416) detected, performing strict recovery")
                handleRangeNotSatisfiableError(mediaId)
                return
            }

            PlaybackErrorKind.PAGE_RELOAD -> {
                Timber.tag(TAG).d("Page reload error detected, performing strict recovery")
                handlePageReloadError(mediaId)
                return
            }

            PlaybackErrorKind.EXPIRED_URL -> {
                Timber.tag(TAG).d("Expired URL (403/410) detected, refreshing stream URL")
                handleExpiredUrlError(mediaId, failedStreamClient)
                return
            }

            PlaybackErrorKind.FILE_NOT_FOUND -> {
                Timber.tag(TAG).d("Cache file missing (ENOENT) detected, refreshing stream")
                handleFileNotFoundError(mediaId)
                return
            }

            PlaybackErrorKind.REMOTE -> {
                Timber.tag(TAG).d("Remote playback error detected (${error.errorCode}), refreshing stream URL")
                handleExpiredUrlError(mediaId, failedStreamClient)
                return
            }

            PlaybackErrorKind.OFFLINE -> {
                Timber.tag(TAG).d("No internet connection, waiting for connection")
                waitOnNetworkError()
                return
            }

            PlaybackErrorKind.NETWORK -> {
                Timber.tag(TAG).d("Network-related error detected while connected, attempting recovery")
                handleGenericIOError(mediaId)
                return
            }

            PlaybackErrorKind.STREAM_CLIENT -> {
                Timber.tag(TAG).d("Stream client error detected (${error.errorCode}), trying the next client")
                handleStreamClientError(mediaId, failedStreamClient)
                return
            }

            PlaybackErrorKind.UNRECOVERABLE -> Unit
        }

        if (host.autoSkipNextOnError()) {
            Timber.tag(TAG).d("Auto-skipping to next track due to unrecoverable error")
            skipOnError()
        } else {
            Timber.tag(TAG).d("Stopping playback due to unrecoverable error")
            stopOnError()
        }
    }

    /**
     * Invalidates the in-memory URL cache immediately and removes cached spans for [mediaId]
     * on [Dispatchers.IO] so `SimpleCache` file deletion never blocks the Main thread.
     */
    private fun performAggressiveCacheClearAsync(mediaId: String) {
        Timber.tag(TAG).d("Performing aggressive cache clear")
        songUrlCache.invalidate(mediaId)
        val previous = cacheClearJob
        cacheClearJob =
            scope.launch(Dispatchers.IO) {
                previous?.join()
                clearPlayerCacheEntries(mediaId)
            }
    }

    private fun clearPlayerCacheEntries(mediaId: String) {
        try {
            playerCache.removeResource(mediaId)
            playerCache.keys
                .filter { it.startsWith(AddonStreams.CACHE_KEY_PREFIX) && it.endsWith(":$mediaId") }
                .forEach(playerCache::removeResource)
            Timber.tag(TAG).d("Cleared player cache")
        } catch (e: Exception) {
            Timber.tag(TAG).e("Failed to clear player cache type=${e::class.simpleName ?: "unknown"}")
        }
    }

    /**
     * Checks if a song has exceeded the retry limit.
     */
    private fun hasExceededRetryLimit(mediaId: String): Boolean {
        return PlaybackErrorPolicy.hasExceededSongRetries(currentMediaIdRetryCount[mediaId] ?: 0)
    }

    /**
     * Increments the retry count for a song.
     */
    private fun incrementRetryCount(mediaId: String) {
        val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
        currentMediaIdRetryCount[mediaId] = currentRetries + 1
        Timber.tag(TAG).d("Retry count for $mediaId: ${currentRetries + 1}/${PlaybackErrorPolicy.MAX_RETRY_PER_SONG}")
    }

    /**
     * Resets the retry count for a song (called on successful playback).
     */
    private fun resetRetryCount(mediaId: String) {
        currentMediaIdRetryCount.remove(mediaId)
    }

    /**
     * Recovers when Android reclaims the MediaCodec audio decoder (ERROR_CODE_DECODING_RESOURCES_RECLAIMED).
     * Keeps cached audio and stream URL intact since the failure is purely codec reclamation.
     */
    private fun handleDecodingResourcesReclaimedError(mediaId: String?) {
        val currentIndex = host.player.currentMediaItemIndex
        val currentPosition = host.player.currentPosition.coerceAtLeast(0L)

        // When reclaimed while paused, park cleanly in STATE_IDLE so the error overlay never sticks
        // and we don't fight a foreground app for codecs; pressing Play re-prepares at currentPosition.
        if (!host.player.playWhenReady) {
            retryJob?.cancel()
            retryJob = null
            host.player.stop()
            if (currentIndex != C.INDEX_UNSET) {
                host.player.seekTo(currentIndex, currentPosition)
            }
            Timber.tag(TAG).d("Codec reclaimed while paused for $mediaId; parked at ${currentPosition}ms")
            return
        }

        if (mediaId == null || currentIndex == C.INDEX_UNSET) {
            stopOnError()
            return
        }

        if (hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Codec reclamation retries exhausted for $mediaId, stopping playback")
            stopOnError()
            return
        }

        incrementRetryCount(mediaId)
        val attempt = currentMediaIdRetryCount[mediaId] ?: 1
        val retryDelayMs = decodingReclaimedRetryDelayMs(attempt)

        retryJob?.cancel()
        retryJob =
            scope.launch {
                delay(retryDelayMs)

                if (!host.isPlayerInitialized ||
                    host.player.currentMediaItem?.mediaId != mediaId ||
                    host.player.currentMediaItemIndex != currentIndex ||
                    host.player.playerError == null
                ) {
                    return@launch
                }

                retryJob = null
                host.player.seekTo(currentIndex, currentPosition)
                host.player.prepare()
                if (!host.isCasting) {
                    host.player.playWhenReady = true
                }
                Timber.tag(TAG).d("Re-prepared $mediaId at ${currentPosition}ms after codec reclamation (attempt $attempt)")
            }
    }

    /**
     * Handles AudioTrack errors (write failed, init failed) with safe recovery.
     * These errors indicate the audio renderer is corrupted and needs careful reset.
     */
    private fun handleAudioRendererError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        // The song's own retry count starts over each time playback gets ready, so it can't stop a broken audio device.
        val now = SystemClock.elapsedRealtime()
        audioErrorsInRow = PlaybackErrorPolicy.audioErrorsInRow(audioErrorsInRow, now - lastAudioErrorAt)
        lastAudioErrorAt = now
        val resume = host.player.playWhenReady && audioErrorsInRow <= PlaybackErrorPolicy.MAX_RETRY_PER_SONG

        retryJob?.cancel()
        retryJob =
            scope.launch {
                try {
                    host.player.pause()
                    Timber.tag(TAG).d("Paused playback due to AudioTrack error")

                    // Wait longer for audio renderer to settle before retry
                    // This prevents the renderer from continuing to fail in a loop
                    delay(PlaybackErrorPolicy.RETRY_DELAY_MS * 3)

                    if (!host.isPlayerInitialized || host.player.currentMediaItem?.mediaId != mediaId) {
                        Timber.tag(TAG).d("Aborting AudioTrack recovery for stale song $mediaId")
                        return@launch
                    }

                    val currentIndex = host.player.currentMediaItemIndex
                    if (currentIndex != C.INDEX_UNSET) {
                        // Seek to current position to force a clean audio renderer reinit
                        val currentPosition = host.player.currentPosition
                        host.player.seekTo(currentIndex, currentPosition)
                        host.player.prepare()

                        Timber.tag(TAG).d("Retrying playback for $mediaId after AudioTrack error")

                        // Right away: onPlaybackReady cancels this job as soon as the player is ready.
                        if ((resume || host.wasPlayingBeforeAudioFocusLoss) && host.hasAudioFocus && !host.isCasting) {
                            host.player.play()
                        }
                        retryJob = null
                    } else {
                        Timber.tag(TAG).w("Invalid media item index during AudioTrack recovery")
                        handleFinalFailure()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error during AudioTrack error recovery")
                    handleFinalFailure()
                }
            }
    }

    /**
     * Handles Range Not Satisfiable (416) errors with strict recovery.
     * This error occurs when cached data doesn't match the actual stream size.
     */
    private fun handleRangeNotSatisfiableError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob =
            scope.launch {
                delay(PlaybackErrorPolicy.RETRY_DELAY_MS)
                cacheClearJob?.join()

                if (!host.isPlayerInitialized || host.player.currentMediaItem?.mediaId != mediaId) {
                    return@launch
                }

                // Force re-prepare from position 0 to avoid range issues
                val currentIndex = host.player.currentMediaItemIndex
                if (currentIndex == C.INDEX_UNSET) {
                    handleFinalFailure()
                    return@launch
                }
                retryJob = null
                host.player.seekTo(currentIndex, 0)
                host.player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after 416 error (from position 0)")
            }
    }

    /**
     * Handles "page needs to be reloaded" errors with strict recovery.
     * This requires clearing decryption caches and getting fresh stream URLs.
     */
    private fun handlePageReloadError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob =
            scope.launch {
                Timber.tag(TAG).d("Handling page reload error for $mediaId")

                // Additional delay for page reload errors as they may be rate-limited
                delay(PlaybackErrorPolicy.RETRY_DELAY_MS * 2)
                cacheClearJob?.join()

                if (!host.isPlayerInitialized || host.player.currentMediaItem?.mediaId != mediaId) {
                    return@launch
                }

                val currentPosition = host.player.currentPosition
                val currentIndex = host.player.currentMediaItemIndex
                if (currentIndex == C.INDEX_UNSET) {
                    handleFinalFailure()
                    return@launch
                }
                retryJob = null
                host.player.seekTo(currentIndex, currentPosition)
                host.player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after page reload error")
            }
    }

    /**
     * Handles expired URL (403/410) errors by clearing caches and retrying.
     */
    private fun handleExpiredUrlError(
        mediaId: String?,
        failedStreamClient: String?,
    ) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        refreshStreamAndRetry(
            mediaId = mediaId,
            failedStreamClient = failedStreamClient,
            refreshCipherConfig = true,
            retryReason = "expired URL error",
        )
    }

    private fun refreshStreamAndRetry(
        mediaId: String,
        failedStreamClient: String?,
        refreshCipherConfig: Boolean,
        retryReason: String,
    ) {
        if (hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Song reached the retry limit during $retryReason")
            currentMediaIdRetryCount.remove(mediaId)
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        songUrlCache.invalidate(mediaId)
        failedStreamClient?.let { InnerTubeXPlayer.markStreamClientFailed(mediaId, it) }
        Timber.tag(TAG).d("Cleared cached URL after $retryReason (client=$failedStreamClient)")

        if (refreshCipherConfig) {
            // A rejection can mean the cipher produced a wrong-but-non-throwing signature. If a
            // rate-limited refresh corrects the table, allow failed clients again on the next resolution.
            scope.launch {
                if (InnerTubeXPlayer.refreshAfterStreamRejection()) {
                    Timber.tag(TAG).d("Player config changed after stream rejection: restoring stream clients")
                    InnerTubeXPlayer.clearStreamClientFailures()
                }
            }
        }

        val retryPosition = host.player.currentPosition
        val retryIndex = host.player.currentMediaItemIndex
        val retryPlayWhenReady = host.player.playWhenReady
        retryJob?.cancel()
        retryJob =
            scope.launch {
                delay(PlaybackErrorPolicy.RETRY_DELAY_MS)
                cacheClearJob?.join()

                if (!host.isPlayerInitialized ||
                    host.player.currentMediaItem?.mediaId != mediaId ||
                    host.player.currentMediaItemIndex != retryIndex ||
                    (host.player.playerError == null && (kotlin.math.abs(host.player.currentPosition - retryPosition) > 2_000L || host.player.playWhenReady != retryPlayWhenReady))
                ) {
                    Timber.tag(TAG).d("Skipping stale retry for $mediaId after $retryReason")
                    return@launch
                }

                retryJob = null
                host.player.seekTo(retryIndex, retryPosition)
                host.player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after $retryReason")
            }
    }

    /**
     * Recovers a track stuck in a playback error (e.g. after the app sat minimized or network changed)
     * by clearing stale URL cache + retry strikes and re-preparing at the current position.
     */
    fun recoverFromErrorAndPlay(
        autoPlay: Boolean = true,
        invalidateUrlCache: Boolean = true,
    ): Boolean {
        if (!host.hasPlayer) return false
        val index = host.player.currentMediaItemIndex
        val mediaId = host.player.currentMediaItem?.mediaId ?: return false
        if (index == C.INDEX_UNSET) return false
        val position = host.player.currentPosition.coerceAtLeast(0L)
        retryJob?.cancel()
        retryJob = null
        waitingForNetworkConnection.value = false
        pausedDueToNetworkError = false
        consecutivePlaybackErr = 0
        retryCount = 0
        resetRetryCount(mediaId)
        if (invalidateUrlCache) {
            songUrlCache.invalidate(mediaId)
        }
        host.player.seekTo(index, position)
        host.player.prepare()
        if (autoPlay) {
            host.player.playWhenReady = true
        }
        Timber.tag(TAG).i("Recovered playback for $mediaId at ${position}ms (autoPlay=$autoPlay)")
        return true
    }

    fun onAppForegrounded() {
        if (!host.hasPlayer) return
        val error = host.player.playerError ?: return
        if (isDecodingResourcesReclaimedError(error)) {
            recoverFromErrorAndPlay(autoPlay = host.player.playWhenReady, invalidateUrlCache = false)
        } else if (isNetworkConnected.value) {
            recoverFromErrorAndPlay(autoPlay = host.player.playWhenReady)
        }
    }

    /**
     * Handles IO_FILE_NOT_FOUND (ENOENT) by purging any cached state for the
     * media item and forcing the resolver to fetch a fresh stream URL.
     *
     * The aggressive cache clear at the top of [onPlayerError] already drops
     * the player cache entry and the cached stream URL, so re-preparing the
     * player here causes the resolver to take the "fetch fresh stream" path
     * instead of attempting another cache read for a file that no longer
     * exists on disk.
     */
    private fun handleFileNotFoundError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob =
            scope.launch {
                cacheClearJob?.join()
                if (!host.isPlayerInitialized || host.player.currentMediaItem?.mediaId != mediaId) {
                    return@launch
                }
                val currentPosition = host.player.currentPosition
                val currentIndex = host.player.currentMediaItemIndex
                if (currentIndex == C.INDEX_UNSET) {
                    Timber.tag(TAG).w("Invalid media item index during file-not-found recovery")
                    handleFinalFailure()
                    return@launch
                }
                retryJob = null
                host.player.seekTo(currentIndex, currentPosition)
                host.player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after IO_FILE_NOT_FOUND")
            }
    }

    private fun handleStreamClientError(
        mediaId: String?,
        failedStreamClient: String?,
    ) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        refreshStreamAndRetry(
            mediaId = mediaId,
            failedStreamClient = failedStreamClient,
            refreshCipherConfig = false,
            retryReason = "stream client error",
        )
    }

    /**
     * Handles generic IO errors with recovery attempt.
     */
    private fun handleGenericIOError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob =
            scope.launch {
                delay(PlaybackErrorPolicy.RETRY_DELAY_MS)
                cacheClearJob?.join()

                if (!host.isPlayerInitialized || host.player.currentMediaItem?.mediaId != mediaId) {
                    return@launch
                }

                val currentPosition = host.player.currentPosition
                val currentIndex = host.player.currentMediaItemIndex
                retryJob = null
                if (currentIndex != C.INDEX_UNSET) {
                    host.player.seekTo(currentIndex, currentPosition)
                }
                host.player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after generic IO error")
            }
    }

    /**
     * Handles final failure when all recovery attempts have been exhausted.
     */
    private fun handleFinalFailure() {
        val autoSkipOnError = host.autoSkipNextOnError()
        val canAdvance = host.player.hasNextMediaItem()

        if (autoSkipOnError && canAdvance) {
            Timber.tag(TAG).d("All recovery attempts exhausted, auto-skipping to next track")
            skipOnError()
        } else {
            Timber.tag(TAG).d("All recovery attempts exhausted, stopping playback")
            stopOnError()
        }
    }
    /** A new song came up: drop the retry and stall watch of the last one. */
    fun onSongChanged() {
        initialBufferRecoveryJob?.cancel()
        initialBufferRecoveryJob = null
        initialBufferRecoveryAttemptedMediaId = null
        retryJob?.cancel()
        retryJob = null
    }

    fun onPlaybackReady() {
        consecutivePlaybackErr = 0
        retryCount = 0
        waitingForNetworkConnection.value = false
        retryJob?.cancel()

        host.player.currentMediaItem?.mediaId?.let { mediaId ->
            resetRetryCount(mediaId)
            Timber.tag(TAG).d("Playback successful for $mediaId, reset retry count")
        }
    }

    fun release() {
        initialBufferRecoveryJob?.cancel()
        initialBufferRecoveryJob = null
        retryJob?.cancel()
        retryJob = null
        cacheClearJob?.cancel()
        cacheClearJob = null
    }

    private companion object {
        const val TAG = "MusicService"
        const val INITIAL_BUFFER_RECOVERY_DELAY_MS = 15_000L
        const val INITIAL_BUFFER_RECOVERY_POSITION_MS = 5_000L
    }
}

internal fun isDecodingResourcesReclaimedError(error: PlaybackException): Boolean {
    if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED) return true
    return generateSequence(error.cause) { it.cause }.any { cause ->
        (cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED ||
            (cause as? MediaCodec.CodecException)?.errorCode == MediaCodec.CodecException.ERROR_RECLAIMED
    }
}

internal fun decodingReclaimedRetryDelayMs(attempt: Int): Long =
    when {
        attempt <= 1 -> 250L
        attempt == 2 -> 1_000L
        else -> 2_500L
    }
