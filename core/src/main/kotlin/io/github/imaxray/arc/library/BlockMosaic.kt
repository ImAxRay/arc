package io.github.imaxray.arc.library

/** Joins neighbouring cells of one colour into blocks of mixed sizes, for the covers drawn for songs without one. */
object BlockMosaic {
    data class Block(val row: Int, val col: Int, val rows: Int, val cols: Int, val color: Int)

    /** [cells] is a square grid, row by row, 0 for an empty cell. The same [seed] always gives the same blocks. */
    fun of(cells: IntArray, side: Int, seed: Int): List<Block> {
        val taken = BooleanArray(cells.size)
        val blocks = mutableListOf<Block>()
        for (at in cells.indices) {
            val color = cells[at]
            if (color == 0 || taken[at]) continue
            val row = at / side
            val col = at % side
            val (tall, wide) =
                when (scramble(seed + at) % 100) {
                    in 0..33 -> 2 to 2
                    in 34..51 -> 1 to 2
                    in 52..69 -> 2 to 1
                    else -> 1 to 1
                }
            val fits =
                row + tall <= side && col + wide <= side &&
                    (0 until tall * wide).all { i -> (at + i / wide * side + i % wide).let { cells[it] == color && !taken[it] } }
            val block = if (fits) Block(row, col, tall, wide, color) else Block(row, col, 1, 1, color)
            for (r in 0 until block.rows) for (c in 0 until block.cols) taken[at + r * side + c] = true
            blocks += block
        }
        return blocks
    }

    private fun scramble(n: Int): Int {
        var x = n
        x = (x xor (x ushr 16)) * 0x45d9f3b
        x = (x xor (x ushr 16)) * 0x45d9f3b
        return (x xor (x ushr 16)) and Int.MAX_VALUE
    }
}
