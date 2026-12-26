package io.github.imaxray.arc.hints

/** Every hint bubble, the most pressing first. */
enum class Hint { SIDE_SWITCH, BUNDLED_LYRICS, LYRICS_HOLD, SEARCH_HOLD, PLAY_HOLD, MINI_COVER }

/** Only one hint is ever up: the one already there stays as long as it has something to say, then the next may come. */
fun pickHint(showing: Hint?, waiting: Set<Hint>): Hint? = showing?.takeIf { it in waiting } ?: waiting.minOrNull()

/** Where a bubble starts, and how far along it the tail sits. */
data class HintPlace(val left: Float, val tail: Float)

/**
 * Puts a bubble [bubble] wide over the point [target], its tail [inset] from the end nearer the screen's edge. A bubble
 * that would leave the screen moves in, and the tail stays on the target.
 */
fun placeHint(target: Float, bubble: Float, screen: Float, inset: Float, margin: Float): HintPlace {
    val wished = if (target > screen / 2) target + inset - bubble else target - inset
    val left = wished.coerceIn(margin, (screen - margin - bubble).coerceAtLeast(margin))
    return HintPlace(left, (target - left).coerceIn(minOf(inset, bubble / 2), (bubble - inset).coerceAtLeast(bubble / 2)))
}
