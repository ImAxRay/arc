package io.github.imaxray.arc.arc

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.exp

/** Where the lyrics tell the edge beside them which line is sung; null where there is no such edge. */
val LocalLyricsEdge = compositionLocalOf<EdgeMotion?> { null }

/**
 * What moves the dotted edge between the player and the page beside it: a slow drift while music plays, a lean with a
 * sideways swipe, a swell next to the line being sung, and waves that run up and down the edge from where a song or line starts.
 * Heights are pixels in the window.
 */
@Stable
class EdgeMotion {
    internal val tick = mutableFloatStateOf(0f)
    internal var drift = 0f
    internal var flow = 0f
    internal var lean = 0f
    internal var lineY = 0f
    internal var line = 0f
    internal val waveY = FloatArray(WAVES)
    internal val waveAge = FloatArray(WAVES) { WAVE_SECONDS }
    internal val waveAmp = FloatArray(WAVES)
    internal val wakeups = Channel<Unit>(Channel.CONFLATED)

    private var lineTarget = Float.NaN
    private var nextWave = 0

    /** [amount] from -1 to 1, to the left or to the right. */
    fun leanTo(amount: Float) {
        val to = amount.coerceIn(-1f, 1f)
        if (to == lean) return
        lean = to
        wakeups.trySend(Unit)
    }

    /** The dots travel along the edge by [dy] pixels, as the lyrics beside them do. */
    fun flowBy(dy: Float) {
        flow += dy
        if (abs(dy) > 2f) wakeups.trySend(Unit)
    }

    /** The line being sung is at [y]; null between lines. */
    fun followLine(y: Float?) {
        lineTarget = y ?: Float.NaN
    }

    fun wave(y: Float, amp: Float) {
        waveY[nextWave] = y
        waveAge[nextWave] = 0f
        waveAmp[nextWave] = amp
        nextWave = (nextWave + 1) % WAVES
        wakeups.trySend(Unit)
    }

    /** True while something moves too fast for the slow drift's few frames a second. */
    internal val busy: Boolean
        get() = lean != 0f || waveAge.any { it < WAVE_SECONDS }

    /** Nothing is left to settle, so a paused edge can stop drawing. */
    internal val still: Boolean
        get() = !busy && (if (lineTarget.isNaN()) line == 0f else line == 1f && abs(lineTarget - lineY) < 1f)

    internal fun step(seconds: Float, playing: Boolean) {
        if (playing) drift = (drift + seconds) % 10_000f
        val follow = 1f - exp(-seconds * 6f)
        val target = lineTarget
        if (!target.isNaN()) lineY = if (line == 0f) target else lineY + (target - lineY) * follow
        val shown = if (target.isNaN()) 0f else 1f
        line += (shown - line) * follow
        if (abs(shown - line) < 0.01f) line = shown
        for (i in 0 until WAVES) waveAge[i] = (waveAge[i] + seconds).coerceAtMost(WAVE_SECONDS)
        tick.floatValue += 1f
    }

    internal companion object {
        const val WAVES = 3
        const val WAVE_SECONDS = 1.8f
    }
}

/** Keeps [edge] moving while it is [shown]. The drift alone gets by on a few frames a second. */
@Composable
internal fun RunEdge(edge: EdgeMotion, playing: Boolean, shown: Boolean) {
    LaunchedEffect(edge, playing, shown) {
        if (!shown) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            if (!edge.busy) {
                if (!playing && edge.still) {
                    edge.wakeups.receive()
                    last = withFrameMillis { it }
                } else {
                    withTimeoutOrNull(DRIFT_FRAME_MS) { edge.wakeups.receive() }
                }
            }
            val now = withFrameMillis { it }
            edge.step(((now - last) / 1000f).coerceIn(0f, 0.12f), playing)
            last = now
        }
    }
}

private const val DRIFT_FRAME_MS = 60L
