package io.github.imaxray.arc.library

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockMosaicTest {
    private val side = 16
    private val cells = IntArray(side * side) { if (it / side < 5) 0 else if ((it / side + it % side) % 7 < 4) 1 else 2 }

    @Test
    fun `blocks cover every coloured cell once and nothing else`() {
        val drawn = IntArray(cells.size)
        BlockMosaic.of(cells, side, seed = 42).forEach { b ->
            for (r in b.row until b.row + b.rows) for (c in b.col until b.col + b.cols) {
                assertEquals(0, drawn[r * side + c])
                drawn[r * side + c] = b.color
            }
        }
        assertArrayEquals(cells, drawn)
    }

    @Test
    fun `sizes are mixed and a seed always gives the same blocks`() {
        val blocks = BlockMosaic.of(IntArray(side * side) { 1 }, side, seed = -7)
        assertTrue(blocks.map { it.rows to it.cols }.toSet().size == 4)
        assertEquals(blocks, BlockMosaic.of(IntArray(side * side) { 1 }, side, seed = -7))
    }
}
