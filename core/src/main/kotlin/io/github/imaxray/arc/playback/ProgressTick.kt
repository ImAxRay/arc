package io.github.imaxray.arc.playback

/**
 * How long a progress line can wait before it has moved one of its [steps], so it isn't redrawn while standing still.
 * [maxMs] keeps the time beside it right.
 */
fun progressTickMs(durationMs: Long, steps: Int, maxMs: Long): Long = (durationMs / steps).coerceIn(MIN_TICK_MS, maxMs)

private const val MIN_TICK_MS = 16L
