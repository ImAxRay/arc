package com.metrolist.music.widget

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.utils.getArtistSeparator
import com.metrolist.music.utils.joinToArtistString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/** Pushes the playing song and its progress to the home screen widgets. Main thread only. */
internal class WidgetUpdates(
    private val context: Context,
    private val scope: CoroutineScope,
    private val widgetManager: ArcWidgetManager,
    private val player: () -> Player,
    private val metadata: () -> MediaMetadata?,
    private val liked: () -> Boolean,
    private val playing: () -> Boolean,
) {
    private var inFlight = false
    private var pending = false
    private var progressJob: Job? = null

    fun update() {
        pending = true
        if (inFlight) return
        inFlight = true

        scope.launch {
            try {
                while (pending) {
                    pending = false
                    val metadata = metadata()
                    val player = player()
                    widgetManager.update(
                        ArcWidgetManager.NowPlaying(
                            title = metadata?.title,
                            artist = metadata?.artists?.joinToArtistString(getArtistSeparator(context)) { it.name },
                            artworkUri = metadata?.thumbnailUrl,
                            isPlaying = playing(),
                            moving = player.isPlaying,
                            liked = liked(),
                            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
                            positionMs = player.currentPosition,
                        ),
                    )
                }
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Widget update failed")
            } finally {
                inFlight = false
            }
        }
    }

    /** Moves the progress line while playing; nothing while the screen is off. */
    fun startProgress(screenOff: Boolean) {
        progressJob?.cancel()
        progressJob =
            if (screenOff) {
                null
            } else {
                scope.launch {
                    var step = 0
                    while (isActive) {
                        delay(widgetManager.msToNextTurn() ?: LINE_STEP.inWholeMilliseconds)
                        // The record may have started spinning during that wait: land on a full turn.
                        widgetManager.msToNextTurn()?.takeIf { it in 60L..(ArcWidgetManager.TURN_MS - 60L) }?.let { delay(it) }
                        step++
                        val player = player()
                        if (player.isPlaying) {
                            widgetManager.updateProgress(
                                durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
                                positionMs = player.currentPosition,
                                counter = step % 5 == 0,
                            )
                        }
                    }
                }
            }
    }

    fun stopProgress() {
        progressJob?.cancel()
        progressJob = null
    }

    private companion object {
        const val TAG = "MusicService"
        // About a pixel of the arm's movement at a time; while the record spins, every full turn (1.8 s).
        val LINE_STEP = 1.seconds
    }
}
