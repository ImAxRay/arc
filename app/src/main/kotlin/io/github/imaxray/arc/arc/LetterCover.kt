package io.github.imaxray.arc.arc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import io.github.imaxray.arc.library.BlockMosaic
import io.github.imaxray.arc.library.LetterColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val BAYER_4X4 =
    intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5,
    )

private fun threshold(row: Int, col: Int) = (BAYER_4X4[(row and 3) * 4 + (col and 3)] + 0.5f) / 16f

private const val GROUND = 0xFF16171A.toInt()

/** The same song looks the same everywhere: every wave in its cover comes from its title and artist. */
private class Seed(title: String, artist: String) {
    val bits = (title.hashCode() * 31) xor artist.hashCode()

    /** One of four numbers from 0 to 1. */
    operator fun get(i: Int) = ((bits ushr (8 * i)) and 0xFF) / 255f
}

/** The cover drawn for a song that has none: Home's dithered water in the colours of the title's and the artist's first letters. */
@Composable
fun LetterCover(title: String, artist: String, modifier: Modifier = Modifier) {
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val side = if (size.minDimension < 80 * density) SMALL_CELLS else CELLS
            val blocks = coverBlocks(title, artist, side)
            onDrawBehind {
                drawIntoCanvas { drawBlocks(it.nativeCanvas, size.width, size.height, blocks, side) }
            }
        },
    )
}

/** The same cover as a picture, for the record. */
internal fun letterCoverBitmap(title: String, artist: String, px: Int): Bitmap =
    Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
        drawBlocks(Canvas(it), px.toFloat(), px.toFloat(), coverBlocks(title, artist, CELLS), CELLS)
    }

private const val CELLS = 16
private const val SMALL_CELLS = 10

private fun coverBlocks(title: String, artist: String, side: Int): List<BlockMosaic.Block> {
    val seed = Seed(title, artist)
    val (shallow, deep) = LetterColors.coverOf(title, artist).map { it or (0xFF shl 24) }
    val turn = 2f * PI.toFloat()
    val cells = IntArray(side * side)
    for (col in 0 until side) {
        val u = (col + 0.5f) / side
        val surface = 0.5f + (0.1f + 0.07f * seed[2]) * sin(u * (4f + 2f * seed[3]) + seed[0] * turn) + 0.05f * sin(u * 10f + seed[1] * turn)
        for (row in 0 until side) {
            val depth = (row + 0.5f) / side - surface
            val threshold = threshold(row, col)
            if (depth * 3.2f + 0.5f <= threshold) continue
            cells[row * side + col] = if ((depth - 0.2f) * 4.5f + 0.5f > threshold) deep else shallow
        }
    }
    return BlockMosaic.of(cells, side, seed.bits)
}

private fun drawBlocks(canvas: Canvas, w: Float, h: Float, blocks: List<BlockMosaic.Block>, side: Int) {
    val paint = Paint()
    paint.color = GROUND
    canvas.drawRect(0f, 0f, w, h, paint)
    fun edge(i: Int, of: Float) = (i * of / side).roundToInt().toFloat()
    val gap = (minOf(w, h) / side * 0.14f).coerceAtLeast(1f)
    blocks.forEach {
        paint.color = it.color
        canvas.drawRect(edge(it.col, w), edge(it.row, h), edge(it.col + it.cols, w) - gap, edge(it.row + it.rows, h) - gap, paint)
    }
}

private val NOTES = charArrayOf('·', ':', '♩', '♪', '♫')
private const val GRID = 15

/**
 * The player's picture for a song without a cover: a grid of notes with the letters of its title and artist among them,
 * each in its own colour. The letters gather on one side, [mirror] picks the right one.
 */
@Composable
fun SymbolGrid(title: String, artist: String, modifier: Modifier = Modifier, mirror: Boolean = false) {
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val seed = Seed(title, artist)
            val letters = LetterColors.lettersOf(title + artist)
            val cellW = size.width / GRID
            val cellH = size.height / GRID
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    textSize = minOf(cellW, cellH) * 0.66f
                }
            val notes = Typeface.MONOSPACE
            val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            val baseline = -(paint.descent() + paint.ascent()) / 2
            val phaseA = seed[0] * 2f * PI.toFloat()
            val phaseB = seed[1] * 2f * PI.toFloat()
            val lean = 0.3f + seed[2] * 0.1f
            val cx = if (mirror) 1f - lean else lean
            val cy = 0.42f + seed[3] * 0.1f
            onDrawBehind {
                drawIntoCanvas { canvas ->
                    var next = 0
                    for (row in 0 until GRID) {
                        val v = (row + 0.5f) / GRID
                        for (col in 0 until GRID) {
                            val u = (col + 0.5f) / GRID
                            val far = hypot(u - cx, v - cy)
                            val wave = 0.5f + 0.26f * sin(u * 5.5f + phaseA + cos(v * 4.2f + phaseB)) + 0.24f * cos(far * 7.8f - phaseA)
                            // the distance outweighs the wave, so the letters stay where cx and cy put them
                            val energy = (wave * 0.4f + (1f - far * 1.6f).coerceIn(0f, 1f) * 0.85f).coerceIn(0f, 1f)
                            val level = energy * 1.12f - threshold(row, col) * 0.42f
                            if (level < 0.14f) continue
                            val symbol: Char
                            if (level >= 0.62f) {
                                symbol = letters[next++ % letters.length]
                                paint.typeface = bold
                                paint.color = LetterColors.onDark(LetterColors.of(symbol)) or (0xFF shl 24)
                            } else {
                                symbol = NOTES[if (level >= 0.48f) 3 + ((row + col) and 1) else if (level >= 0.34f) 2 else (row + col) and 1]
                                paint.typeface = notes
                                paint.color = ArcPalette.Chalk.copy(alpha = if (level >= 0.48f) 0.6f else if (level >= 0.34f) 0.4f else 0.24f).toArgb()
                            }
                            canvas.nativeCanvas.drawText(symbol.toString(), (col + 0.5f) * cellW, (row + 0.5f) * cellH + baseline, paint)
                        }
                    }
                }
            }
        },
    )
}
