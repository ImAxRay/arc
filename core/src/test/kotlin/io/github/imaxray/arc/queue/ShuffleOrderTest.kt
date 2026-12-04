package io.github.imaxray.arc.queue

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class ShuffleOrderTest {
    @Test
    fun `every song once, current first`() {
        repeat(50) { seed ->
            val order = shuffledOrder(current = 4, total = 10, originalSize = 0, playlistFirst = false, random = Random(seed))
            assertEquals(4, order[0])
            assertEquals((0 until 10).toList(), order.sorted())
        }
    }

    @Test
    fun `playlist first keeps added songs at the end`() {
        repeat(50) { seed ->
            val fromPlaylist = shuffledOrder(2, 10, originalSize = 6, playlistFirst = true, random = Random(seed))
            assertEquals(2, fromPlaylist[0])
            assertEquals((0 until 6).toList(), fromPlaylist.slice(0 until 6).sorted())
            val fromAdded = shuffledOrder(8, 10, originalSize = 6, playlistFirst = true, random = Random(seed))
            assertEquals(8, fromAdded[0])
            assertEquals((0 until 6).toList(), fromAdded.slice(1..6).sorted())
            assertEquals(listOf(6, 7, 9), fromAdded.slice(7..9).sorted())
        }
    }

    @Test
    fun `playlist first is ignored when nothing was added`() {
        val order = shuffledOrder(0, 5, originalSize = 5, playlistFirst = true, random = Random(1))
        assertEquals((0 until 5).toList(), order.sorted())
    }

    @Test
    fun `no current song still gives a full order`() {
        assertEquals((0 until 4).toList(), shuffledOrder(-1, 4, 0, false, Random(3)).sorted())
    }

    @Test
    fun `added songs go to the end in the order they came`() {
        assertArrayEquals(intArrayOf(3, 0, 2, 1, 4, 5, 6), appendedOrder(listOf(3, 0, 2, 1), firstAdded = 4, total = 7))
        // positions the old order missed still play before the added ones
        assertArrayEquals(intArrayOf(2, 0, 1, 3, 4), appendedOrder(listOf(2, 0), firstAdded = 3, total = 5))
    }
}
