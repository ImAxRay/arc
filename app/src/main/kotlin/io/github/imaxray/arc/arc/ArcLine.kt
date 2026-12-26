package io.github.imaxray.arc.arc

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

internal const val SONG_POINTS = 160
private const val LEAD_POINTS = 24

private val LineLift = 34.dp
private val BendRadius = 24.dp
private val AroundPlay = 138.dp
private val SongStart = 22.dp
private val TitleGap = 8.dp

/**
 * Arc's line, edge to edge like tape between two reels: [lead] comes in from off the screen,
 * [song] is the stretch that stands for the song, and [tail] runs off the other side.
 * Each part always has the same number of points, so one shape can morph into another.
 */
internal class LineShape(val lead: List<Offset>, val song: List<Offset>, val tail: List<Offset>) {
    /** The same line walked from its other end. Left-handed, the mirrored line still has to fill left to right. */
    fun reversed() = LineShape(tail.asReversed(), song.asReversed(), lead.asReversed())
}

/** The lyrics shape, plus the corner it leaves free for the title. */
internal class LyricsLine(val shape: LineShape, val titleLeft: Float, val titleRight: Float, val titleBottom: Float)

// Angles here are on screen: 0 points right and they grow clockwise, since y grows downwards.
private sealed interface Piece {
    val length: Float

    fun at(t: Float): Offset
}

private class Straight(val from: Offset, val to: Offset) : Piece {
    override val length = (to - from).getDistance()

    override fun at(t: Float) = lerp(from, to, t)
}

private class Turn(val centre: Offset, val radius: Float, val from: Float, val to: Float) : Piece {
    override val length = radius * abs(to - from)

    override fun at(t: Float): Offset {
        val angle = from + (to - from) * t
        return Offset(centre.x + radius * cos(angle), centre.y + radius * sin(angle))
    }
}

private fun sample(pieces: List<Piece>, count: Int, width: Float, mirrored: Boolean): List<Offset> {
    val total = pieces.sumOf { it.length.toDouble() }.toFloat()
    return List(count) { index ->
        var along = total * index / (count - 1)
        var point = pieces.last().at(1f)
        for (piece in pieces) {
            if (along <= piece.length || piece === pieces.last()) {
                point = piece.at(if (piece.length > 0f) (along / piece.length).coerceIn(0f, 1f) else 1f)
                break
            }
            along -= piece.length
        }
        if (mirrored) Offset(width - point.x, point.y) else point
    }
}

private fun Density.px(dp: Dp) = dp.toPx()

/** A line at [lineY] bending up into the circle around [centre]. Returns the bend's centre and the angle where they meet. */
private fun bendInto(centre: Offset, radius: Float, lineY: Float, bend: Float): Pair<Offset, Float> {
    val lift = centre.y - lineY
    val bendCentre = Offset(centre.x - sqrt((radius + bend) * (radius + bend) - (lift + bend) * (lift + bend)), lineY - bend)
    return bendCentre to atan2(centre.y - bendCentre.y, centre.x - bendCentre.x)
}

/** The normal player: the thumb arc itself, carried on round its circle down to [bottom] and off the screen at the top. */
internal fun thumbLine(width: Float, bottom: Float, arc: ThumbArc, radius: Float, startAngle: Float, endAngle: Float, lineWidth: Float, mirrored: Boolean): LineShape {
    val below = minOf(-asin(((bottom - arc.pivot.y) / radius).coerceIn(-1f, 1f)), startAngle)
    val exit = arc.angleAtX(if (mirrored) -lineWidth else width + lineWidth, radius) ?: (PI / 2).toFloat()
    fun along(from: Float, to: Float, count: Int) = List(count) { arc.point(from + (to - from) * it / (count - 1), radius) }
    val line =
        LineShape(
            lead = along(below, startAngle, LEAD_POINTS),
            song = along(startAngle, endAngle, SONG_POINTS),
            tail = along(endAngle, maxOf(exit, endAngle), LEAD_POINTS),
        )
    return if (mirrored) line.reversed() else line
}

/** Lyrics mode: along the bottom row, up and over the buttons around [play], then straight out at the side. */
internal fun lyricsLine(width: Float, play: Offset, lineWidth: Float, mirrored: Boolean, density: Density): LyricsLine =
    with(density) {
        val centre = if (mirrored) Offset(width - play.x, play.y) else play
        val around = px(AroundPlay)
        val bend = px(BendRadius)
        val lineY = centre.y - px(LineLift)
        val (bendCentre, meet) = bendInto(centre, around, lineY, bend)
        val start = px(SongStart).coerceAtMost(bendCentre.x)
        val top = 1.5f * PI.toFloat()
        val topY = centre.y - around
        val shape =
            LineShape(
                lead = sample(listOf(Straight(Offset(-lineWidth, lineY), Offset(start, lineY))), LEAD_POINTS, width, mirrored),
                song =
                    sample(
                        listOf(Straight(Offset(start, lineY), Offset(bendCentre.x, lineY)), Turn(bendCentre, bend, PI.toFloat() / 2, meet), Turn(centre, around, meet + PI.toFloat(), top)),
                        SONG_POINTS, width, mirrored,
                    ),
                tail = sample(listOf(Straight(Offset(centre.x, topY), Offset(width + lineWidth, topY))), LEAD_POINTS, width, mirrored),
            ).let { if (mirrored) it.reversed() else it }
        val right = bendCentre.x - px(TitleGap)
        LyricsLine(
            shape = shape,
            titleLeft = if (mirrored) width - right else start,
            titleRight = if (mirrored) width - start else right,
            titleBottom = lineY - lineWidth / 2 - px(TitleGap),
        )
    }

/**
 * Beside the browsing side: up the window's outer edge [edge] px in, from below the screen. The song is the straight climb from
 * [bottom] to [top], so its head always points up; past its end the line leaves over that edge, like the phone's does.
 */
internal fun dockLine(width: Float, height: Float, edge: Float, top: Float, bottom: Float, lineWidth: Float, onLeft: Boolean): LineShape {
    val x = width - edge
    val out = PI.toFloat()
    return LineShape(
        lead = sample(listOf(Straight(Offset(x, height + lineWidth), Offset(x, bottom))), LEAD_POINTS, width, onLeft),
        song = sample(listOf(Straight(Offset(x, bottom), Offset(x, top))), SONG_POINTS, width, onLeft),
        tail =
            sample(
                listOf(Turn(Offset(x + edge, top), edge, out, out * 1.5f), Straight(Offset(width, top - edge), Offset(width + lineWidth, top - edge))),
                LEAD_POINTS, width, onLeft,
            ),
    )
}

/** Buffers reused from frame to frame. */
internal class LinePaths {
    val rest = Path()
    val done = Path()
    val xs = FloatArray(LEAD_POINTS * 2 + SONG_POINTS)
    val ys = FloatArray(xs.size)
    val lengths = FloatArray(xs.size)
    val pinch = Path()
    val px = FloatArray(PINCH_POINTS)
    val py = FloatArray(PINCH_POINTS)
}

// World Pinch detail behind the head, as parts of the line's width: full, waist, neck. A long, shallow taper, so it reads as a hint of the icon, not a notch.
private const val PINCH_POINTS = 40
private const val PINCH_LENGTH = 8f
private const val PINCH_WAIST = 0.82f
private const val PINCH_NECK = 0.9f
private const val PINCH_WAIST_AT = 0.55f

/**
 * Draws the whole line [shape] of the way from [from] to [to]. Everything behind the song's
 * [progress] is filled, everything ahead isn't. [fillIn] runs from 0 to 1 after a song change,
 * so the fill sweeps in from the screen edge up to where the song is. Returns where the song ends.
 */
internal fun DrawScope.drawArcLine(
    from: LineShape,
    to: LineShape,
    shape: Float,
    progress: Float,
    fillIn: Float,
    rest: Brush,
    fill: Brush,
    width: Float,
    paths: LinePaths,
    eyeColor: Color = ArcPalette.Ink,
): Offset {
    val xs = paths.xs
    val ys = paths.ys
    val lengths = paths.lengths
    var count = 0
    for ((a, b) in listOf(from.lead to to.lead, from.song to to.song, from.tail to to.tail)) {
        for (index in a.indices) {
            val point = lerp(a[index], b[index], shape)
            xs[count] = point.x
            ys[count] = point.y
            lengths[count] = if (count == 0) 0f else lengths[count - 1] + hypot(point.x - xs[count - 1], point.y - ys[count - 1])
            count++
        }
    }
    val songStart = from.lead.size
    val songEnd = songStart + from.song.size - 1
    val reached = lengths[songStart] + progress.coerceIn(0f, 1f) * (lengths[songEnd] - lengths[songStart])
    val filled = reached * fillIn.coerceIn(0f, 1f)

    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // The last stretch before the head pinches in like the World Pinch icon; the stroke stops where it starts.
    val pinchLength = minOf(width * PINCH_LENGTH, filled)
    val depth = (filled / (width * PINCH_LENGTH)).coerceIn(0f, 1f)
    val bodyEnd = filled - pinchLength
    fun pointAt(target: Float, out: FloatArray, at: Int, outY: FloatArray) {
        var index = 1
        while (index < count - 1 && lengths[index] < target) index++
        val step = lengths[index] - lengths[index - 1]
        val t = if (step > 0f) ((target - lengths[index - 1]) / step).coerceIn(0f, 1f) else 0f
        out[at] = xs[index - 1] + (xs[index] - xs[index - 1]) * t
        outY[at] = ys[index - 1] + (ys[index] - ys[index - 1]) * t
    }

    // The unplayed track starts at the head, so it never shows round the pinch's waist.
    paths.rest.reset()
    var restStarted = false
    for (index in 1 until count) {
        if (lengths[index] <= filled) continue
        if (!restStarted) {
            val step = lengths[index] - lengths[index - 1]
            val t = if (step > 0f) ((filled - lengths[index - 1]) / step).coerceIn(0f, 1f) else 0f
            paths.rest.moveTo(xs[index - 1] + (xs[index] - xs[index - 1]) * t, ys[index - 1] + (ys[index] - ys[index - 1]) * t)
            restStarted = true
        }
        paths.rest.lineTo(xs[index], ys[index])
    }
    if (restStarted) drawPath(paths.rest, rest, style = stroke)

    paths.done.reset()
    paths.done.moveTo(xs[0], ys[0])
    for (index in 1 until count) {
        if (lengths[index] <= bodyEnd) {
            paths.done.lineTo(xs[index], ys[index])
            continue
        }
        val step = lengths[index] - lengths[index - 1]
        val t = if (step > 0f) (bodyEnd - lengths[index - 1]) / step else 0f
        paths.done.lineTo(xs[index - 1] + (xs[index] - xs[index - 1]) * t, ys[index - 1] + (ys[index] - ys[index - 1]) * t)
        break
    }
    if (filled > 0f) {
        if (bodyEnd > 0f) drawPath(paths.done, fill, style = stroke)
        // early in a song the pinch reaches back to the start, which keeps its round end
        else drawCircle(fill, width / 2f, Offset(xs[0], ys[0]))
        val px = paths.px
        val py = paths.py
        for (i in 0 until PINCH_POINTS) pointAt(bodyEnd + pinchLength * i / (PINCH_POINTS - 1), px, i, py)
        val waist = 1f - depth * (1f - PINCH_WAIST)
        val neck = 1f - depth * (1f - PINCH_NECK)
        fun halfWidth(s: Float): Float {
            fun ease(u: Float) = 0.5f - 0.5f * cos(PI.toFloat() * u)
            val part = if (s <= PINCH_WAIST_AT) 1f + (waist - 1f) * ease(s / PINCH_WAIST_AT) else waist + (neck - waist) * ease((s - PINCH_WAIST_AT) / (1f - PINCH_WAIST_AT))
            return width * part / 2f
        }
        val pinch = paths.pinch
        pinch.reset()
        for (pass in 0..1) {
            val side = if (pass == 0) 1f else -1f
            for (j in 0 until PINCH_POINTS) {
                val i = if (pass == 0) j else PINCH_POINTS - 1 - j
                val a = (i - 1).coerceAtLeast(0)
                val b = (i + 1).coerceAtMost(PINCH_POINTS - 1)
                val dx = px[b] - px[a]
                val dy = py[b] - py[a]
                val len = hypot(dx, dy).takeIf { it > 0f } ?: 1f
                val h = halfWidth(i.toFloat() / (PINCH_POINTS - 1)) * side
                val x = px[i] - dy / len * h
                val y = py[i] + dx / len * h
                if (side > 0f && i == 0) pinch.moveTo(x, y) else pinch.lineTo(x, y)
            }
        }
        pinch.close()
        drawPath(pinch, fill)
        // World Pinch symmetrical bulb head + steady centered eye riding the progress line.
        drawWorldPinchHead(
            center = Offset(px[PINCH_POINTS - 1], py[PINCH_POINTS - 1]),
            headRadius = width * 0.86f,
            bodyBrush = fill,
            eyeColor = eyeColor,
        )
    }
    return Offset(xs[songEnd], ys[songEnd])
}

/** The index of the point in [points] closest to [at], with its distance. */
internal fun nearestPoint(points: List<Offset>, at: Offset): Pair<Int, Float> {
    var best = 0
    var bestDistance = Float.MAX_VALUE
    points.forEachIndexed { index, point ->
        val distance = (point - at).getDistance()
        if (distance < bestDistance) {
            best = index
            bestDistance = distance
        }
    }
    return best to bestDistance
}

/** Time, title and artist in the corner that the lyrics line leaves free. */
@Composable
internal fun ArcLyricsTitle(labels: ArcLabels, positionMs: () -> Long, durationMs: () -> Long, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Bottom) {
        ArcTimeLine(positionMs, durationMs, color, style = ArcType.Telemetry)
        TappableLine(
            text = labels.title,
            style = ArcType.Title.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            onTap = { labels.onTitle() },
            onHold = labels.onTitleHold,
        )
        TappableLine(
            text = labels.artistText,
            style = ArcType.Body,
            color = color.copy(alpha = 0.85f),
            onTap = { offset -> labels.artistAt(offset)?.let { (name, id) -> labels.onArtist(name, id) } },
            onHold = labels.onArtistHold,
        )
    }
}

@Composable
internal fun TappableLine(text: String, style: TextStyle, color: Color, onTap: (Int) -> Unit, onHold: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var shift by remember { mutableStateOf({ 0f }) }
    val currentTap by rememberUpdatedState(onTap)
    val currentHold by rememberUpdatedState(onHold)
    MarqueeText(
        text = text,
        style = style.copy(color = color),
        onLayout = { result, scrolled ->
            layout = result
            shift = scrolled
        },
        modifier =
            Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onTap = { at ->
                        val result = layout ?: return@detectTapGestures currentTap(0)
                        val loop = result.size.width + MarqueeGap.toPx()
                        val x = (at.x + shift()) % loop
                        currentTap(result.getOffsetForPosition(at.copy(x = x)))
                    },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentHold()
                    },
                )
            },
    )
}
