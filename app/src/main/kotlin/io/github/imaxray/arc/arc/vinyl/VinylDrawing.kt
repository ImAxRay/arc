package io.github.imaxray.arc.arc.vinyl

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.arc.ArcPalette
import io.github.imaxray.arc.arc.drawWorldPinchHead
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt


internal const val LABEL_RATIO = 0.3f
internal const val ARM_OUTER = 0.95f
internal const val ARM_INNER = 0.52f

internal class RecordDrawCache {
    val playTriangle = Path()
    private var lastCenter = Offset.Unspecified
    private var lastGlyph = Float.NaN

    fun triangle(center: Offset, glyph: Float): Path {
        if (center != lastCenter || glyph != lastGlyph) {
            playTriangle.reset()
            playTriangle.moveTo(center.x - glyph * 0.5f, center.y - glyph * 0.8f)
            playTriangle.lineTo(center.x + glyph * 0.85f, center.y)
            playTriangle.lineTo(center.x - glyph * 0.5f, center.y + glyph * 0.8f)
            playTriangle.close()
            lastCenter = center
            lastGlyph = glyph
        }
        return playTriangle
    }
}

internal fun DrawScope.drawRecord(
    center: Offset,
    radius: Float,
    degrees: Float,
    surface: ImageBitmap?,
    grooves: ImageBitmap?,
    art: ImageBitmap?,
    isPlaying: Boolean,
    cache: RecordDrawCache = RecordDrawCache(),
) {
    val topLeft = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt())
    val discSize = IntSize((radius * 2f).roundToInt(), (radius * 2f).roundToInt())
    val labelRadius = radius * LABEL_RATIO

    // Two-stage ambient + contact shadow matching arc_widget_record.xml
    drawCircle(
        brush =
            Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.52f),
                0.76f to Color.Black.copy(alpha = 0.36f),
                0.92f to Color.Black.copy(alpha = 0.08f),
                1f to Color.Transparent,
                center = center + Offset(0f, 10.dp.toPx()),
                radius = radius * 1.16f,
            ),
        radius = radius * 1.16f,
        center = center + Offset(0f, 10.dp.toPx()),
    )
    drawCircle(Color.Black.copy(alpha = 0.45f), radius * 1.015f, center + Offset(0f, 3.dp.toPx()))
    if (surface == null) drawCircle(Color(0xFF0B0B0D), radius, center)

    rotate(degrees, center) {
        surface?.let {
            drawImage(it, dstOffset = topLeft, dstSize = discSize, filterQuality = FilterQuality.Medium)
        }
    }
    grooves?.let { drawImage(it, dstOffset = topLeft, dstSize = discSize, filterQuality = FilterQuality.Medium) }

    rotate(degrees, center) {
        drawCircle(ArcPalette.Ink, labelRadius, center)
        art?.let { image ->
            drawImage(
                image,
                dstOffset = IntOffset((center.x - labelRadius).roundToInt(), (center.y - labelRadius).roundToInt()),
                dstSize = IntSize((labelRadius * 2f).roundToInt(), (labelRadius * 2f).roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
        }
    }
    // Brushed metallic center spindle pin with collar shadow & specular catchlight (matching widget).
    val pinR = (radius * 0.028f).coerceAtLeast(3.5.dp.toPx())
    drawCircle(Color.Black.copy(alpha = 0.55f), pinR * 1.55f, center + Offset(pinR * 0.18f, pinR * 0.25f))
    drawCircle(
        brush =
            Brush.linearGradient(
                0f to Color(0xFFF5F4F0),
                0.48f to Color(0xFFAEB3BC),
                1f to Color(0xFF3D414A),
                start = center - Offset(pinR, pinR),
                end = center + Offset(pinR, pinR),
            ),
        radius = pinR,
        center = center,
    )
    drawCircle(Color.White.copy(alpha = 0.78f), pinR * 0.26f, center - Offset(pinR * 0.28f, pinR * 0.28f))

    if (!isPlaying) {
        val glyph = labelRadius * 0.34f
        drawCircle(Color.Black.copy(alpha = 0.5f), glyph * 1.5f, center)
        drawPath(cache.triangle(center, glyph), ArcPalette.Chalk)
    }
}

internal class TonearmGeometry(
    val pivot: Offset,
    val elbow: Offset,
    val tip: Offset,
    val radius: Float,
    val mirrored: Boolean,
)

internal fun needleReach(progress: Float): Float = ARM_OUTER - (ARM_OUTER - ARM_INNER) * progress.coerceIn(0f, 1f)

/**
 * World Pinch tonearm entering horizontally from the right edge of the screen (left edge when
 * [mirrored]), sweeping smoothly down-inward onto the upper vinyl grooves into the symmetrical
 * bulb head at radial distance `radius * needleReach(progress)`.
 */
internal fun tonearmGeometry(center: Offset, radius: Float, width: Float, progress: Float, mirrored: Boolean = false): TonearmGeometry {
    val side = if (mirrored) -1f else 1f
    val reach = radius * needleReach(progress)
    val headDx = -side * radius * WIDGET_HEAD_DX
    val headDy = -sqrt((reach * reach - headDx * headDx).coerceAtLeast(0f))
    val tip = Offset(center.x + headDx, center.y + headDy)

    val bendSpan = radius * RIGHT_EDGE_BEND_SPAN
    val elbowY = tip.y - radius * RIGHT_EDGE_ELBOW_LIFT
    val elbowX = tip.x + side * bendSpan
    val edgeX =
        if (mirrored) {
            kotlin.math.min(-radius * 0.25f, elbowX - radius * 0.35f)
        } else {
            kotlin.math.max(width + radius * 0.25f, elbowX + radius * 0.35f)
        }
    val pivot = Offset(edgeX, elbowY)
    val elbow = Offset(elbowX, elbowY)
    return TonearmGeometry(pivot = pivot, elbow = elbow, tip = tip, radius = radius, mirrored = mirrored)
}

internal fun distanceToSegment(point: Offset, start: Offset, end: Offset): Float {
    val segment = end - start
    val lengthSquared = segment.x * segment.x + segment.y * segment.y
    if (lengthSquared == 0f) return (point - start).getDistance()
    val fromStart = point - start
    val along = ((fromStart.x * segment.x + fromStart.y * segment.y) / lengthSquared).coerceIn(0f, 1f)
    return (point - (start + segment * along)).getDistance()
}

internal fun distanceToTonearm(point: Offset, arm: TonearmGeometry): Float =
    kotlin.math.min(
        distanceToSegment(point, arm.pivot, arm.elbow),
        distanceToSegment(point, arm.elbow, arm.tip),
    )

private const val WIDGET_HEAD_DX = 5.78f / 50f
private const val RIGHT_EDGE_BEND_SPAN = 0.44f
private const val RIGHT_EDGE_ELBOW_LIFT = 0.13f

/**
 * Draws the World Pinch tonearm entering cleanly from the right edge (left edge when mirrored):
 * a smooth waist-tapered horizontal shaft sweeping along a cubic Bézier curve directly into the
 * center of the World Pinch bulb head and its eye (so they stay together at
 * any screen size or density).
 */
internal fun DrawScope.drawTonearm(arm: TonearmGeometry) {
    val side = if (arm.mirrored) -1f else 1f
    val tip = arm.tip
    val thin = 1.dp.toPx()
    val headRadius = (arm.radius * 0.036f).coerceIn(thin * 9.5f, thin * 14.5f)

    // World Pinch proportions (wTail / wMid / wNeck relative to headR).
    val wEdge = headRadius * 1.46f
    val wWaist = headRadius * 0.96f
    val wNeck = headRadius * 1.22f

    val bendSpan = (arm.radius * RIGHT_EDGE_BEND_SPAN).coerceAtLeast(headRadius * 4.5f)
    val elbowY = arm.elbow.y
    val p0 = Offset(tip.x + side * bendSpan, elbowY)
    val p1 = Offset(tip.x + side * bendSpan * 0.44f, elbowY)
    val p2 = Offset(tip.x + side * bendSpan * 0.16f, tip.y - (tip.y - elbowY) * 0.06f)
    val p3 = tip

    // Always extend past the screen edge (plus margin for retract animation) so the shaft exits cleanly.
    val edgeX =
        if (arm.mirrored) {
            kotlin.math.min(-thin * 72f, p0.x - headRadius * 2f)
        } else {
            kotlin.math.max(size.width + thin * 72f, p0.x + headRadius * 2f)
        }

    val straightSteps = 4
    val curveSteps = 26
    val total = straightSteps + curveSteps + 1
    val ptsX = FloatArray(total)
    val ptsY = FloatArray(total)
    val widths = FloatArray(total)

    // Straight horizontal segment from off-screen edge into p0.
    for (i in 0 until straightSteps) {
        val u = i / straightSteps.toFloat()
        ptsX[i] = edgeX + (p0.x - edgeX) * u
        ptsY[i] = elbowY
        // Gentle taper from edge toward waist.
        val s = u * 0.35f
        widths[i] = wEdge + (wWaist - wEdge) * (0.5f - 0.5f * cos(s * PI.toFloat()))
    }

    // Smooth cubic Bézier sweeping from p0 all the way to p3 == tip (exact head center).
    for (i in 0..curveSteps) {
        val u = i / curveSteps.toFloat()
        val inv = 1f - u
        val b0 = inv * inv * inv
        val b1 = 3f * inv * inv * u
        val b2 = 3f * inv * u * u
        val b3 = u * u * u
        val idx = straightSteps + i
        ptsX[idx] = b0 * p0.x + b1 * p1.x + b2 * p2.x + b3 * p3.x
        ptsY[idx] = b0 * p0.y + b1 * p1.y + b2 * p2.y + b3 * p3.y

        // Smooth cosine waist pinch around u = 0.38, then gentle flare into wNeck at the head.
        val w =
            if (u < 0.38f) {
                val f = u / 0.38f
                val s = 0.35f + 0.65f * f
                wEdge + (wWaist - wEdge) * (0.5f - 0.5f * cos(s * PI.toFloat()))
            } else {
                val f = (u - 0.38f) / 0.62f
                wWaist + (wNeck - wWaist) * (0.5f - 0.5f * cos(f * PI.toFloat()))
            }
        widths[idx] = w
    }

    val lx = FloatArray(total)
    val ly = FloatArray(total)
    val rx = FloatArray(total)
    val ry = FloatArray(total)
    for (i in 0 until total) {
        val prev = (i - 1).coerceAtLeast(0)
        val next = (i + 1).coerceAtMost(total - 1)
        val dx = ptsX[next] - ptsX[prev]
        val dy = ptsY[next] - ptsY[prev]
        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        val nx = -dy / d
        val ny = dx / d
        val halfW = widths[i] * 0.5f
        lx[i] = ptsX[i] + nx * halfW
        ly[i] = ptsY[i] + ny * halfW
        rx[i] = ptsX[i] - nx * halfW
        ry[i] = ptsY[i] - ny * halfW
    }

    val bodyPath =
        Path().apply {
            moveTo(lx[0], ly[0])
            for (i in 1 until total) lineTo(lx[i], ly[i])
            for (i in total - 1 downTo 0) lineTo(rx[i], ry[i])
            close()
        }

    val shadowOffset = Offset(-side * thin * 2.5f, thin * 7f)
    val shadowPath =
        Path().apply {
            moveTo(lx[0] + shadowOffset.x, ly[0] + shadowOffset.y)
            for (i in 1 until total) lineTo(lx[i] + shadowOffset.x, ly[i] + shadowOffset.y)
            for (i in total - 1 downTo 0) lineTo(rx[i] + shadowOffset.x, ry[i] + shadowOffset.y)
            close()
        }

    // Soft cast shadow onto the grooved vinyl below
    drawPath(shadowPath, Color.Black.copy(alpha = 0.44f))
    drawCircle(Color.Black.copy(alpha = 0.44f), headRadius * 1.05f, tip + shadowOffset)

    // Tapered Chalk World Pinch arm body (terminates directly inside the head center)
    drawPath(bodyPath, ArcPalette.Chalk)

    // World Pinch's round bulb head with one steady centered eye
    drawWorldPinchHead(
        center = tip,
        headRadius = headRadius,
        bodyColor = ArcPalette.Chalk,
        eyeColor = ArcPalette.Ink,
    )
}
