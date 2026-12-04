package io.github.imaxray.arc.queue

import kotlin.random.Random

/**
 * A shuffled play order over [total] queue positions with [current] first. With [playlistFirst], the first
 * [originalSize] positions (the playlist itself) all come before the ones added to it later.
 */
fun shuffledOrder(current: Int, total: Int, originalSize: Int, playlistFirst: Boolean, random: Random = Random): IntArray {
    val split = if (playlistFirst && originalSize in 1 until total) originalSize else total
    val head = if (current in 0 until total) listOf(current) else emptyList()
    val playlist = (0 until split).filter { it != current }.shuffled(random)
    val added = (split until total).filter { it != current }.shuffled(random)
    return (head + playlist + added).toIntArray()
}

/**
 * Songs added from [firstAdded] on go to the end of the current shuffled [order], in the order they came,
 * instead of reshuffling what is already queued (after ink music's Shuffle).
 */
fun appendedOrder(order: List<Int>, firstAdded: Int, total: Int): IntArray {
    val kept = LinkedHashSet<Int>()
    order.filterTo(kept) { it < firstAdded }
    (0 until firstAdded).filterTo(kept) { it !in kept }
    return (kept + (firstAdded until total)).toIntArray()
}
