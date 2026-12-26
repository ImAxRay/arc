package io.github.imaxray.arc.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import io.github.imaxray.arc.arc.DeviceMusic
import io.github.imaxray.arc.arc.LoopDot
import io.github.imaxray.arc.arc.LoopSection
import io.github.imaxray.arc.arc.MIN_AB_LOOP_MS
import io.github.imaxray.arc.arc.ReverseSliceCapture
import io.github.imaxray.arc.arc.ReversedLoopPlayer
import io.github.imaxray.arc.arc.decodeLocalSliceToStereoPcm
import io.github.imaxray.arc.arc.snapLoopPointMs
import io.github.imaxray.arc.arc.vinyl.VinylAudioBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The A-B loop: a seek-based forward loop, or a gapless forward/reverse loop played from captured PCM
 * by [ReversedLoopPlayer] while ExoPlayer is paused.
 */
internal class AbLoopController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentPlayer: () -> ExoPlayer?,
    private val effectiveVolume: () -> Float = { currentPlayer()?.volume ?: 1f },
    private val requestAudioFocus: () -> Boolean = { true },
    private val onLoopChanged: () -> Unit,
) {
    private val player: ExoPlayer get() = currentPlayer()!!
    private val hasPlayer: Boolean get() = currentPlayer() != null

    private var abLoopMessage: PlayerMessage? = null
    private val _abLoop = MutableStateFlow<LoopSection?>(null)
    val abLoop: StateFlow<LoopSection?> = _abLoop.asStateFlow()
    private val reversedLoopPlayer = ReversedLoopPlayer()
    val reverseLoopPositionMs: StateFlow<Long?> = reversedLoopPlayer.positionMs
    val isReverseLoopPlaying: StateFlow<Boolean> = reversedLoopPlayer.isPlaying
    private var reverseCapture: ReverseSliceCapture? = null
    private var reverseCaptureJob: Job? = null
    private var reverseLoopPaused = false
    private var hasReverseAudioOverride = false
    private var playbackParamsBeforeReverse: PlaybackParameters? = null

    fun onSongChanged(mediaId: String?) {
        if (_abLoop.value != null && _abLoop.value?.mediaId != mediaId) clearAbLoop()
    }

    // ExoPlayer resuming on its own (vinyl handoff, media key) during the PCM loop would play twice.
    fun onPlayerResumed() {
        if (reversedLoopPlayer.isRunning) clearAbLoop(resumePlayer = false)
    }

    fun onSeek() {
        if (reversedLoopPlayer.isRunning) clearAbLoop(resumePlayer = false)
        scheduleAbLoop()
    }

    fun release() {
        abLoopMessage?.cancel()
        abLoopMessage = null
        reverseCaptureJob?.cancel()
        reverseCaptureJob = null
        detachReverseCapture()
        reversedLoopPlayer.stop()
    }

    fun setLoopA(positionMs: Long, snap: Boolean = true) {
        if (!hasPlayer) return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val existing = _abLoop.value?.takeIf { it.mediaId == mediaId }
        val snapOn = snap && (existing?.snapToBeat ?: true)
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val clamped = positionMs.coerceAtLeast(0L).let { if (duration != null) it.coerceAtMost(duration) else it }
        val pointA = snapLoopPointMs(clamped, player.currentPosition, snapOn).coerceAtLeast(0L)
        val existingB = existing?.pointBMs?.takeIf { kotlin.math.abs(it - pointA) >= MIN_AB_LOOP_MS }
        val next = LoopSection(mediaId, pointA, existingB, existing?.snapToBeat ?: true)
        _abLoop.value = next
        applyAbLoopState(auditionSeam = existingB != null)
    }

    fun setLoopB(positionMs: Long, snap: Boolean = true, auditionSeam: Boolean = true) {
        if (!hasPlayer) return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val existing = _abLoop.value?.takeIf { it.mediaId == mediaId }
        val pointA = existing?.pointAMs ?: player.currentPosition.coerceAtLeast(0L)
        val snapOn = snap && (existing?.snapToBeat ?: true)
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val clamped = positionMs.coerceAtLeast(0L).let { if (duration != null) it.coerceAtMost(duration) else it }
        val pointB = snapLoopPointMs(clamped, player.currentPosition, snapOn).coerceAtLeast(0L)
        if (kotlin.math.abs(pointB - pointA) < MIN_AB_LOOP_MS) return
        val next = LoopSection(mediaId, pointA, pointB, existing?.snapToBeat ?: true)
        _abLoop.value = next
        applyAbLoopState(auditionSeam = auditionSeam)
    }

    fun setLoopSection(pointAMs: Long, pointBMs: Long, snap: Boolean = false, auditionSeam: Boolean = true) {
        if (!hasPlayer) return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val existing = _abLoop.value?.takeIf { it.mediaId == mediaId }
        val snapOn = snap && (existing?.snapToBeat ?: true)
        val a = snapLoopPointMs(pointAMs.coerceAtLeast(0L), player.currentPosition, snapOn)
        val b = snapLoopPointMs(pointBMs.coerceAtLeast(0L), player.currentPosition, snapOn)
        if (kotlin.math.abs(b - a) < MIN_AB_LOOP_MS) return
        _abLoop.value = LoopSection(mediaId, a, b, existing?.snapToBeat ?: true)
        applyAbLoopState(auditionSeam = auditionSeam)
    }

    private fun detachReverseCapture() {
        val active = reverseCapture ?: return
        if (VinylAudioBuffer.capture === active) {
            VinylAudioBuffer.capture = null
        }
        reverseCapture = null
    }

    fun nudgeLoopDot(dot: LoopDot, deltaMs: Long) {
        if (!hasPlayer) return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val current = _abLoop.value?.takeIf { it.mediaId == mediaId } ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
        val next =
            when (dot) {
                LoopDot.A -> {
                    val newA = (current.pointAMs + deltaMs).coerceIn(0L, duration)
                    if (current.pointBMs != null && kotlin.math.abs(current.pointBMs - newA) < MIN_AB_LOOP_MS) return
                    current.copy(pointAMs = newA)
                }
                LoopDot.B -> {
                    val oldB = current.pointBMs ?: return
                    val newB = (oldB + deltaMs).coerceIn(0L, duration)
                    if (kotlin.math.abs(newB - current.pointAMs) < MIN_AB_LOOP_MS) return
                    current.copy(pointBMs = newB)
                }
            }
        _abLoop.value = next
        applyAbLoopState(auditionSeam = true)
    }

    fun toggleLoopBeatSnap() {
        val current = _abLoop.value ?: return
        _abLoop.value = current.copy(snapToBeat = !current.snapToBeat)
    }

    fun isReverseLoopRunning(): Boolean = reversedLoopPlayer.isRunning

    fun setVolume(volume: Float) {
        if (reversedLoopPlayer.isRunning) {
            reversedLoopPlayer.setVolume(volume)
        }
    }

    fun setReverseLoopPaused(paused: Boolean) {
        if (!reversedLoopPlayer.isRunning) return
        if (!paused && !requestAudioFocus()) return
        reverseLoopPaused = paused
        reversedLoopPlayer.setPaused(paused)
    }

    fun toggleReverseLoopPlayPause(): Boolean {
        if (!reversedLoopPlayer.isRunning) return false
        setReverseLoopPaused(!reverseLoopPaused)
        return true
    }

    private fun stopReverseLoop(restorePlay: Boolean = false) {
        reverseCaptureJob?.cancel()
        reverseCaptureJob = null
        detachReverseCapture()
        val hadReverseState = reversedLoopPlayer.isRunning || hasReverseAudioOverride || playbackParamsBeforeReverse != null
        if (!hadReverseState) return
        reversedLoopPlayer.stop()
        reverseLoopPaused = false
        playbackParamsBeforeReverse?.let { params ->
            if (hasPlayer) player.playbackParameters = params
        }
        playbackParamsBeforeReverse = null
        if (hasReverseAudioOverride) {
            hasReverseAudioOverride = false
            if (hasPlayer) player.volume = effectiveVolume()
        }
        if (restorePlay && hasPlayer) {
            player.play()
        }
    }

    private fun applyAbLoopState(auditionSeam: Boolean) {
        val loop = _abLoop.value
        if (loop == null || !loop.isActive) {
            stopReverseLoop(restorePlay = false)
            scheduleAbLoop()
            onLoopChanged()
            return
        }
        startOrCaptureSeamlessLoop(loop, auditionSeam)
    }

    private fun startOrCaptureSeamlessLoop(loop: LoopSection, auditionSeam: Boolean) {
        val endMs = loop.endMs ?: return
        val startMs = loop.startMs
        val reversed = loop.isReversed
        val durationSpanMs = (endMs - startMs).coerceAtLeast(MIN_AB_LOOP_MS)
        reverseCaptureJob?.cancel()
        reverseCaptureJob = null
        abLoopMessage?.cancel()
        abLoopMessage = null

        val buffered = VinylAudioBuffer.copyStereoRange(startMs, endMs, player.currentPosition)
        if (buffered != null) {
            detachReverseCapture()
            hasReverseAudioOverride = true
            playbackParamsBeforeReverse?.let { player.playbackParameters = it }
            playbackParamsBeforeReverse = null
            player.pause()
            val focusGranted = requestAudioFocus()
            reverseLoopPaused = !focusGranted
            _abLoop.value = loop.copy(isCapturingReverse = false)
            reversedLoopPlayer.start(
                buffered.first,
                buffered.second,
                startMs,
                endMs,
                reversed = reversed,
                initialVolume = effectiveVolume(),
                startPaused = !focusGranted,
            )
            onLoopChanged()
            return
        }

        val loopMediaId = loop.mediaId
        val localUri = if (DeviceMusic.isDeviceSong(loopMediaId)) DeviceMusic.fileUri(loopMediaId) else null
        if (localUri != null) {
            // Fast CPU-speed decode (~50-150 ms) directly from local file for instant gapless forward or reverse loop.
            reversedLoopPlayer.stop()
            detachReverseCapture()
            hasReverseAudioOverride = true
            if (reversed) _abLoop.value = loop.copy(isCapturingReverse = true)
            reverseCaptureJob =
                scope.launch {
                    val decoded = decodeLocalSliceToStereoPcm(context, localUri, startMs, endMs)
                    reverseCaptureJob = null
                    val current = _abLoop.value
                    if (current == null || current.mediaId != loopMediaId || current.startMs != startMs || current.endMs != endMs) {
                        return@launch
                    }
                    if (decoded != null) {
                        player.pause()
                        val focusGranted = requestAudioFocus()
                        reverseLoopPaused = !focusGranted
                        _abLoop.value = current.copy(isCapturingReverse = false)
                        reversedLoopPlayer.start(
                            decoded.first,
                            decoded.second,
                            startMs,
                            endMs,
                            reversed = reversed,
                            initialVolume = effectiveVolume(),
                            startPaused = !focusGranted,
                        )
                        onLoopChanged()
                    } else {
                        launchStreamCaptureLoop(current, startMs, endMs, durationSpanMs, reversed, auditionSeam)
                    }
                }
            return
        }

        launchStreamCaptureLoop(loop, startMs, endMs, durationSpanMs, reversed, auditionSeam)
    }

    private fun launchStreamCaptureLoop(
        loop: LoopSection,
        startMs: Long,
        endMs: Long,
        durationSpanMs: Long,
        reversed: Boolean,
        auditionSeam: Boolean,
    ) {
        reversedLoopPlayer.stop()
        detachReverseCapture()
        hasReverseAudioOverride = true
        if (playbackParamsBeforeReverse == null) playbackParamsBeforeReverse = player.playbackParameters
        val loopMediaId = loop.mediaId

        val cap = ReverseSliceCapture()
        reverseCapture = cap
        VinylAudioBuffer.capture = cap

        if (reversed) {
            // 2.0f is the fastest speed Android AudioTrack natively honors without throwing/falling back to 1x;
            // VinylTapProcessor sits BEFORE SonicAudioProcessor, so captured PCM is pure 1x audio.
            _abLoop.value = loop.copy(isCapturingReverse = true)
            player.volume = 0f
            player.playbackParameters = PlaybackParameters(2f, 1f)
            player.seekTo(startMs)
            player.play()
        } else {
            // Forward loop: play [A, B] audibly once while capturing it, then switch to 0 ms gapless loop at B.
            _abLoop.value = loop.copy(isCapturingReverse = false)
            playbackParamsBeforeReverse?.let { player.playbackParameters = it }
            playbackParamsBeforeReverse = null
            player.volume = effectiveVolume()
            player.seekTo(startMs)
            player.play()
        }
        onLoopChanged()

        reverseCaptureJob =
            scope.launch {
                val startedWall = android.os.SystemClock.elapsedRealtime()
                val timeoutMs = ((if (reversed) durationSpanMs else durationSpanMs * 2L) + 6_000L).coerceIn(8_000L, 90_000L)
                var readySnapshot: Pair<Int, ShortArray>? = null
                while (isActive) {
                    delay(25L)
                    val cur = _abLoop.value
                    if (cur == null || cur.mediaId != loopMediaId || cur.startMs != startMs || cur.endMs != endMs) {
                        return@launch
                    }
                    val rate = VinylAudioBuffer.sampleRate
                    val targetFrames = if (rate > 0) ((durationSpanMs * rate) / 1000L).toInt().coerceAtLeast(128) else Int.MAX_VALUE
                    val enoughFrames = rate > 0 && cap.cutCount > 0 && cap.capturedFrames >= targetFrames
                    val pastEnd = cap.cutCount > 0 && player.playbackState == Player.STATE_READY && player.currentPosition >= endMs
                    val ended = player.playbackState == Player.STATE_ENDED
                    val timedOut = android.os.SystemClock.elapsedRealtime() - startedWall > timeoutMs
                    if (enoughFrames || pastEnd || ended || timedOut) {
                        readySnapshot = cap.snapshot(maxFrames = targetFrames)
                        break
                    }
                }
                detachReverseCapture()
                playbackParamsBeforeReverse?.let { player.playbackParameters = it }
                playbackParamsBeforeReverse = null
                player.pause()
                val targetVol = effectiveVolume()
                player.volume = targetVol
                reverseCaptureJob = null

                val currentLoop = _abLoop.value
                if (currentLoop == null || currentLoop.mediaId != loopMediaId || currentLoop.startMs != startMs || currentLoop.endMs != endMs) {
                    hasReverseAudioOverride = false
                    return@launch
                }
                if (readySnapshot != null) {
                    _abLoop.value = currentLoop.copy(isCapturingReverse = false)
                    val focusGranted = requestAudioFocus()
                    reverseLoopPaused = !focusGranted
                    reversedLoopPlayer.start(
                        readySnapshot.first,
                        readySnapshot.second,
                        startMs,
                        endMs,
                        reversed = reversed,
                        initialVolume = targetVol,
                        startPaused = !focusGranted,
                    )
                } else {
                    // Fallback to seek-based forward loop if PCM wasn't captured (e.g. 24-bit/offload track).
                    hasReverseAudioOverride = false
                    _abLoop.value = currentLoop.copy(pointAMs = startMs, pointBMs = endMs, isCapturingReverse = false)
                    player.seekTo(startMs)
                    player.play()
                    scheduleAbLoop()
                }
            }
    }

    fun clearAbLoop(resumePlayer: Boolean = true) {
        abLoopMessage?.cancel()
        abLoopMessage = null
        val wasCustomLoop = reversedLoopPlayer.isRunning || reverseCaptureJob?.isActive == true
        stopReverseLoop(restorePlay = resumePlayer && wasCustomLoop)
        if (_abLoop.value != null) {
            _abLoop.value = null
            if (hasPlayer && player.playbackState == Player.STATE_READY) {
                onLoopChanged()
            }
        }
    }

    fun scheduleAbLoop() {
        abLoopMessage?.cancel()
        abLoopMessage = null
        if (!hasPlayer) return
        val loop = _abLoop.value?.takeIf { it.isActive } ?: return
        if (loop.isReversed || reversedLoopPlayer.isRunning || reverseCaptureJob?.isActive == true) return
        val currentId = player.currentMediaItem?.mediaId ?: return
        if (loop.mediaId != currentId) return
        val endMs = loop.endMs ?: return
        val duration = player.duration
        val triggerMs = if (duration != C.TIME_UNSET && duration > 0L) endMs.coerceAtMost(duration) else endMs
        if (player.currentPosition >= triggerMs) return
        abLoopMessage =
            player.createMessage { _, _ ->
                val active = _abLoop.value
                if (active != null && active.isActive && !active.isReversed && player.currentMediaItem?.mediaId == active.mediaId) {
                    player.seekTo(active.startMs)
                    scheduleAbLoop()
                }
            }.apply {
                setLooper(Looper.getMainLooper())
                setPosition(triggerMs)
                send()
            }
    }
}
