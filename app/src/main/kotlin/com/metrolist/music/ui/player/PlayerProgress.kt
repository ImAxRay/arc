package com.metrolist.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.CastConnectionHandler
import com.metrolist.music.playback.PlayerConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

/** Where the song is and how long it is, for the mini player, the arc and the vinyl. Read the values in lambdas or draw blocks. */
internal class PlayerProgress(
    private val playerConnection: PlayerConnection,
    private val castHandler: CastConnectionHandler?,
    val isCasting: State<Boolean>,
    castPosition: State<Long>,
) {
    // State objects, so the mini player gets them without recomposing on every tick. Seeded from the player so
    // re-entering composition on resume shows the real time instead of flashing 0:00 until the first poll.
    val positionState = mutableLongStateOf(runCatching { playerConnection.player.currentPosition }.getOrDefault(0L))
    val durationState =
        mutableLongStateOf(
            (playerConnection.mediaMetadata.value?.duration?.takeIf { it > 0 }?.toLong()?.times(1000L))
                ?: runCatching { playerConnection.player.duration }.getOrDefault(0L).coerceAtLeast(0L),
        )
    var position by positionState
    var duration by durationState
    var sliderPosition by mutableStateOf<Long?>(null)

    // Track when we last manually set position to avoid Cast overwriting it
    var lastManualSeekTime by mutableLongStateOf(0L)

    // The progress line reads the player every frame while it is on screen and playing, so it glides instead of
    // stepping at the 10 Hz position; -1 means use the polled position. Saver keeps the 10 Hz steps.
    val smoothPosition = mutableLongStateOf(-1L)

    val effectivePosition by derivedStateOf { if (isCasting.value) castPosition.value else position }

    fun arcPosition() = sliderPosition ?: smoothPosition.longValue.takeIf { it >= 0 } ?: effectivePosition

    fun seekTo(target: Long) {
        if (isCasting.value) {
            castHandler?.seekTo(target)
            lastManualSeekTime = System.currentTimeMillis()
        } else {
            playerConnection.player.seekTo(target)
        }
        position = target
    }

    // One rule for the song's length: the song info's whole seconds unless the player's own length is clearly
    // different. Two writers used to swap the end time a second back and forth while a song started.
    fun songLength(): Long {
        val fromPlayer = playerConnection.player.duration.takeIf { it > 0 }
        val fromInfo = playerConnection.mediaMetadata.value?.duration?.takeIf { it > 0 }?.toLong()?.times(1000L)
        return if (fromInfo != null && (fromPlayer == null || abs(fromPlayer - fromInfo) < 1_500L)) fromInfo
        else fromPlayer ?: fromInfo ?: playerConnection.player.duration
    }
}

@Composable
internal fun rememberPlayerProgress(
    playerConnection: PlayerConnection,
    castHandler: CastConnectionHandler?,
    isCasting: State<Boolean>,
    castPosition: State<Long>,
) = remember { PlayerProgress(playerConnection, castHandler, isCasting, castPosition) }

/** Keeps [progress] in step with the player, or with the cast device while casting. */
@Composable
internal fun PlayerProgressUpdates(
    progress: PlayerProgress,
    isPlaying: Boolean,
    isCasting: Boolean,
    expanded: Boolean,
    visualsStill: Boolean,
    playbackState: State<Int>,
    song: State<MediaMetadata?>,
    castPositionState: State<Long>,
    castDurationState: State<Long>,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val songId = song.value?.id
    // the PCM A-B loop drives the position itself, so polling pauses while it plays
    val pcmLoopActive by playerConnection.service.abLoops.isReverseLoopPlaying.collectAsStateWithLifecycle()
    LaunchedEffect(isPlaying, isCasting, expanded, visualsStill, pcmLoopActive) {
        if (isCasting || !isPlaying || !expanded || visualsStill || pcmLoopActive) return@LaunchedEffect
        try {
            while (isActive) withFrameMillis { progress.smoothPosition.longValue = playerConnection.player.currentPosition }
        } finally {
            progress.smoothPosition.longValue = -1L
        }
    }

    LaunchedEffect(isPlaying, isCasting, pcmLoopActive) {
        if (!isCasting && isPlaying && !pcmLoopActive) {
            while (isActive) {
                delay(100)
                if (progress.sliderPosition == null) { // Only update if user isn't dragging
                    progress.position = playerConnection.player.currentPosition
                    // Don't clobber a valid (metadata-derived) duration with 0/UNSET mid-resolve.
                    progress.songLength().takeIf { it > 0 }?.let { progress.duration = it }
                }
            }
        }
    }

    LaunchedEffect(songId) {
        snapshotFlow { playbackState.value }.collect {
            if (!progress.isCasting.value) {
                progress.position = playerConnection.player.currentPosition
                // Prefer the song's known duration (from metadata, available instantly from the restored
                // queue) so the slider range is right even when restored paused / before the stream
                // resolves; fall back to the player's duration once it is known.
                progress.duration = progress.songLength()
            }
        }
    }

    // When casting, use Cast position/duration directly, but wait a bit after manual seeks to let Cast catch up
    LaunchedEffect(isCasting) {
        if (!isCasting) return@LaunchedEffect
        snapshotFlow { castPositionState.value to castDurationState.value }.collect { (castPosition, castDuration) ->
            if (progress.sliderPosition == null && System.currentTimeMillis() - progress.lastManualSeekTime > 1500) {
                progress.position = castPosition
                if (castDuration > 0) progress.duration = castDuration
            }
        }
    }
}
