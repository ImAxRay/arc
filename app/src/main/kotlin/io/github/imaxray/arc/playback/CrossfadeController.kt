package io.github.imaxray.arc.playback

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Fades the next song in over the end of the current one on a second ExoPlayer, then hands that
 * player to [MusicService]. Main thread only.
 */
internal class CrossfadeController(
    private val scope: CoroutineScope,
    private val host: Host,
) {
    interface Host {
        val player: ExoPlayer

        /** How long the fade into the next item should be, or 0 for none. */
        fun durationMs(): Long

        /** False when the sleep timer wants playback to stop at the end of this song. */
        fun mayStart(): Boolean

        fun newPlayer(): ExoPlayer

        fun releasePlayer(player: ExoPlayer)

        /** Makes [incoming] the service's player and detaches [outgoing], which keeps fading out. */
        fun swapIn(incoming: ExoPlayer, outgoing: ExoPlayer)

        /** The fade is over and [outgoing] released; [outgoingSessionId] is its audio session. */
        fun finished(outgoingSessionId: Int)

        /** A running fade was cancelled or aborted; restore active player volume and close any faded session. */
        fun onCancelled(fadingSessionId: Int = C.AUDIO_SESSION_ID_UNSET)
    }

    var isCrossfading = false
        private set
    var secondaryPlayer: ExoPlayer? = null
        private set
    var fadingPlayer: ExoPlayer? = null
        private set

    // The song the paused secondary player was preloaded for, if any.
    private var preloadedFor: String? = null
    private var activeDurationMs = 5000L
    private var message: PlayerMessage? = null
    private var preloadMessage: PlayerMessage? = null
    private var job: Job? = null
    private var beforeSwapListener: Player.Listener? = null
    private var beforeSwapPlayer: ExoPlayer? = null

    private val secondaryListener =
        object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Timber.tag(TAG).e(error, "Secondary player error")
                val wasCrossfading = isCrossfading
                if (wasCrossfading) {
                    detachBeforeSwap()
                    job?.cancel()
                    job = null
                    isCrossfading = false
                }
                secondaryPlayer?.let { failedPlayer ->
                    failedPlayer.removeListener(this)
                    failedPlayer.stop()
                    failedPlayer.clearMediaItems()
                    host.releasePlayer(failedPlayer)
                }
                secondaryPlayer = null
                preloadedFor = null
                if (wasCrossfading) {
                    host.onCancelled()
                }
            }
        }

    fun schedule() {
        val player = host.player
        message?.cancel()
        message = null

        val mediaCrossfadeDuration = host.durationMs()

        if (mediaCrossfadeDuration <= 0L || player.duration == C.TIME_UNSET || player.duration <= mediaCrossfadeDuration) {
            if (mediaCrossfadeDuration <= 0L) releasePreloaded()
            return
        }
        if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) return

        val triggerTime = player.duration - mediaCrossfadeDuration
        val mediaTimeRemaining = triggerTime - player.currentPosition
        if (mediaTimeRemaining <= 0) return

        // Get the next song loading well before the fade, or at once for a short song, so a slow
        // network doesn't leave silence between the end of this song and the start of the next.
        preloadMessage?.cancel()
        val preloadAt = triggerTime - PRELOAD_MS
        if (preloadAt <= player.currentPosition) {
            preload()
        } else {
            preloadMessage =
                player.createMessage { _, _ -> preload() }.apply {
                    setLooper(Looper.getMainLooper())
                    setPosition(preloadAt)
                    send()
                }
        }

        val targetMediaId = player.currentMediaItem?.mediaId

        message = player.createMessage { _, _ ->
            val current = host.player
            if (current.isPlaying && current.currentMediaItem?.mediaId == targetMediaId && host.mayStart()) {
                start(mediaCrossfadeDuration)
            }
        }.apply {
            setLooper(Looper.getMainLooper())
            setPosition(triggerTime)
            send()
        }
    }

    /** Stops a pending or running fade, releases secondary/fading players, and restores volume. */
    fun cancel() {
        message?.cancel()
        message = null
        preloadMessage?.cancel()
        preloadMessage = null
        detachBeforeSwap()
        job?.cancel()
        job = null
        val wasCrossfading = isCrossfading
        isCrossfading = false
        releasePreloaded()
        var fadingSessionId = C.AUDIO_SESSION_ID_UNSET
        fadingPlayer?.let { previous ->
            fadingSessionId = previous.audioSessionId
            previous.stop()
            previous.clearMediaItems()
            host.releasePlayer(previous)
        }
        fadingPlayer = null
        if (wasCrossfading) {
            host.onCancelled(fadingSessionId)
        }
    }

    fun release() {
        message?.cancel()
        message = null
        preloadMessage?.cancel()
        preloadMessage = null
        detachBeforeSwap()
        job?.cancel()
        job = null
        secondaryPlayer?.let { pendingPlayer ->
            pendingPlayer.removeListener(secondaryListener)
            host.releasePlayer(pendingPlayer)
        }
        secondaryPlayer = null
        preloadedFor = null
        fadingPlayer?.let(host::releasePlayer)
        fadingPlayer = null
        isCrossfading = false
    }

    private fun detachBeforeSwap() {
        beforeSwapListener?.let { listener ->
            beforeSwapPlayer?.removeListener(listener)
        }
        beforeSwapListener = null
        beforeSwapPlayer = null
    }

    private fun abortBeforeSwap() {
        detachBeforeSwap()
        job?.cancel()
        job = null
        isCrossfading = false
        releasePreloaded()
        host.onCancelled()
    }

    private fun start(durationMs: Long) {
        if (isCrossfading || durationMs <= 0L) return
        activeDurationMs = durationMs
        val player = host.player

        // For repeat-one, crossfade back into the same track
        val targetIndex =
            if (player.repeatMode == REPEAT_MODE_ONE) {
                player.currentMediaItemIndex
            } else {
                player.nextMediaItemIndex
            }
        if (targetIndex == C.INDEX_UNSET) return

        val targetId = player.getMediaItemAt(targetIndex).mediaId
        val preloaded = secondaryPlayer
        // The queue may have been edited since the preload; the player that takes over has to hold the queue as it is now.
        if (preloaded != null && preloadedFor == targetId &&
            preloaded.currentMediaItemIndex == targetIndex && preloaded.mediaIds() == player.mediaIds()
        ) {
            preloaded.copyModesFrom(player)
            preloaded.playWhenReady = true
        } else {
            releasePreloaded()
            if (!prepare(targetIndex, startPlaying = true)) return
        }
        preloadedFor = null

        begin()
    }

    /** Sets up the player that will take over, on [targetIndex]. Returns false if it couldn't be prepared. */
    private fun prepare(targetIndex: Int, startPlaying: Boolean): Boolean {
        val player = host.player
        val secPlayer = host.newPlayer()
        secondaryPlayer = secPlayer
        secPlayer.addListener(secondaryListener)

        val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }

        secPlayer.setMediaItems(items)
        secPlayer.seekTo(targetIndex, 0)
        secPlayer.volume = 0f
        secPlayer.copyModesFrom(player)

        try {
            secPlayer.prepare()
            secPlayer.playWhenReady = startPlaying
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to prepare secondary player for crossfade")
            secPlayer.removeListener(secondaryListener)
            host.releasePlayer(secPlayer)
            secondaryPlayer = null
            return false
        }

        return true
    }

    private fun ExoPlayer.mediaIds() = List(mediaItemCount) { getMediaItemAt(it).mediaId }

    private fun ExoPlayer.copyModesFrom(other: ExoPlayer) {
        repeatMode = other.repeatMode
        shuffleModeEnabled = other.shuffleModeEnabled
        setShuffleOrder(other.shuffleOrder)
        playbackParameters = other.playbackParameters
    }

    /** Arc: starts loading the next song in a silent, paused player, ready for the fade. */
    private fun preload() {
        if (isCrossfading || host.durationMs() <= 0L) return
        val player = host.player
        val targetIndex =
            if (player.repeatMode == REPEAT_MODE_ONE) player.currentMediaItemIndex else player.nextMediaItemIndex
        if (targetIndex == C.INDEX_UNSET) return
        val targetId = player.getMediaItemAt(targetIndex).mediaId
        if (secondaryPlayer != null && preloadedFor == targetId) return
        releasePreloaded()
        if (prepare(targetIndex, startPlaying = false)) preloadedFor = targetId
    }

    /** Drops a preloaded player that's no longer going to be used, like after a skip or a queue change. */
    private fun releasePreloaded() {
        if (isCrossfading) return
        secondaryPlayer?.let { pending ->
            pending.removeListener(secondaryListener)
            host.releasePlayer(pending)
        }
        secondaryPlayer = null
        preloadedFor = null
    }

    private fun swapPlayers(): Int {
        val nextPlayer = secondaryPlayer ?: return C.AUDIO_SESSION_ID_UNSET
        val currentPlayer = host.player

        fadingPlayer = currentPlayer
        secondaryPlayer = null
        nextPlayer.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val fading = fadingPlayer
                    if (isCrossfading && fading != null) {
                        if (isPlaying) fading.play() else fading.pause()
                    } else {
                        nextPlayer.removeListener(this)
                    }
                }
            },
        )
        nextPlayer.removeListener(secondaryListener)
        host.swapIn(nextPlayer, currentPlayer)
        return currentPlayer.audioSessionId
    }

    /**
     * Arc: the next song fades in alongside this one, but the app keeps showing this song until the
     * middle of the fade, once the new one is really playing. A skip or seek before then calls it off.
     */
    private fun begin() {
        val incoming = secondaryPlayer ?: return
        val outgoing = host.player
        isCrossfading = true
        val startVolume = outgoing.volume
        var swapped = false
        val beforeSwap =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) incoming.play() else incoming.pause()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (!swapped) abortBeforeSwap() else detachBeforeSwap()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason != Player.DISCONTINUITY_REASON_SEEK) return
                    if (!swapped) abortBeforeSwap() else detachBeforeSwap()
                }

                // The incoming player holds a copy of the queue, so an edit now would be lost at the swap.
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !swapped) abortBeforeSwap()
                }
            }
        detachBeforeSwap()
        beforeSwapListener = beforeSwap
        beforeSwapPlayer = outgoing
        outgoing.addListener(beforeSwap)

        job =
            scope.launch {
                val speed = outgoing.playbackParameters.speed.coerceAtLeast(0.01f)
                val duration = (activeDurationMs / speed).toLong().coerceAtLeast(200L)
                val steps = 20
                val stepTime = duration / steps
                var previousAudioSessionId = C.AUDIO_SESSION_ID_UNSET
                val swap = {
                    detachBeforeSwap()
                    swapped = true
                    previousAudioSessionId = swapPlayers()
                }

                for (i in 0..steps) {
                    if (!isActive) break
                    while (!host.player.isPlaying && isActive) {
                        delay(100)
                    }
                    if (!isActive) break
                    if (!swapped && i >= steps / 2 && incoming.isPlaying) swap()

                    val progress = i / steps.toFloat()
                    val fadeIn = 1.0f - (1.0f - progress) * (1.0f - progress)
                    val fadeOut = (1.0f - progress) * (1.0f - progress)

                    try {
                        incoming.volume = startVolume * fadeIn
                        outgoing.volume = startVolume * fadeOut
                    } catch (e: Exception) {
                        if (!swapped) {
                            abortBeforeSwap()
                        } else {
                            cleanup(previousAudioSessionId)
                        }
                        return@launch
                    }

                    delay(stepTime)
                }
                if (!isActive) return@launch
                if (!swapped) swap()

                try {
                    outgoing.volume = 0f
                    incoming.volume = startVolume
                } catch (e: Exception) {
                }

                cleanup(previousAudioSessionId)
            }
    }

    private fun cleanup(fadingPlayerSessionId: Int) {
        fadingPlayer?.let { previousPlayer ->
            previousPlayer.stop()
            previousPlayer.clearMediaItems()
            host.releasePlayer(previousPlayer)
        }
        fadingPlayer = null
        job = null
        isCrossfading = false
        host.finished(fadingPlayerSessionId)
    }

    private companion object {
        const val TAG = "MusicService"

        // How far ahead of the crossfade the next song starts loading.
        const val PRELOAD_MS = 20_000L
    }
}
