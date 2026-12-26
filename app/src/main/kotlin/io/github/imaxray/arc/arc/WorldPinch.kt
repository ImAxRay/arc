package io.github.imaxray.arc.arc

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.constants.MiniPlayerHeight
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reusable geometry buffer for [drawWorldPinchArc] so live progress updates allocate nothing per frame.
 */
class WorldPinchBuffer(internal val segments: Int = 56) {
    internal val path = Path()
    internal val lx = FloatArray(segments + 1)
    internal val ly = FloatArray(segments + 1)
    internal val rx = FloatArray(segments + 1)
    internal val ry = FloatArray(segments + 1)
}

/**
 * World Pinch silhouette constants (100x100 reference grid):
 * fat tail (17.0) -> smooth cosine waist (11.0 at 58%) -> fuller neck (13.0) ->
 * round bulb head (r = 10.4) with one steady centered eye (r = 3.7).
 * Never blinks, no beak, never stands upright.
 */
private const val REF_WAIST_AT = 0.58f
private const val EYE_TO_HEAD_RATIO = 3.7f / 10.4f

/**
 * Draws World Pinch's round bulb head with one steady centered eye.
 */
fun DrawScope.drawWorldPinchHead(
    center: Offset,
    headRadius: Float,
    bodyBrush: Brush,
    eyeColor: Color,
) {
    if (headRadius <= 0.5f) return
    drawCircle(brush = bodyBrush, radius = headRadius, center = center)
    drawCircle(color = eyeColor, radius = headRadius * EYE_TO_HEAD_RATIO, center = center)
}

fun DrawScope.drawWorldPinchHead(
    center: Offset,
    headRadius: Float,
    bodyColor: Color,
    eyeColor: Color,
) = drawWorldPinchHead(center, headRadius, SolidColor(bodyColor), eyeColor)

/**
 * Draws a circular waist-tapered World Pinch curl around [center] at [radius], sweeping from [startDeg]
 * by [sweepDeg]. Used both for the idle brand curl (132° -> 396°) and the MiniPlayer ring progress.
 */
fun DrawScope.drawWorldPinchArc(
    center: Offset,
    radius: Float,
    startDeg: Float,
    sweepDeg: Float,
    tailWidth: Float,
    waistWidth: Float,
    neckWidth: Float,
    headRadius: Float,
    bodyColor: Color,
    eyeColor: Color,
    buffer: WorldPinchBuffer,
    dotRadius: Float = 0f,
    dotColor: Color = ArcPalette.Signal,
) {
    if (dotRadius > 0.5f) {
        drawCircle(color = dotColor, radius = dotRadius, center = center)
    }

    val clampedSweep = sweepDeg.coerceIn(0f, 360f)
    val startRad = startDeg * (PI.toFloat() / 180f)
    val endRad = (startDeg + clampedSweep) * (PI.toFloat() / 180f)

    if (clampedSweep >= 4f) {
        val n = buffer.segments
        val lx = buffer.lx
        val ly = buffer.ly
        val rx = buffer.rx
        val ry = buffer.ry
        val radSpan = clampedSweep * (PI.toFloat() / 180f)

        // Short arcs taper smoothly into the full waist profile so the shape looks right at any length.
        val bodyBlend = ((clampedSweep - 4f) / 48f).coerceIn(0f, 1f)
        val effTail = neckWidth + (tailWidth - neckWidth) * bodyBlend
        val effWaist = neckWidth + (waistWidth - neckWidth) * bodyBlend

        for (i in 0..n) {
            val s = i.toFloat() / n
            val a = startRad + radSpan * s
            val ca = cos(a)
            val sa = sin(a)
            val x = center.x + radius * ca
            val y = center.y + radius * sa

            val w =
                if (s <= REF_WAIST_AT) {
                    val u = s / REF_WAIST_AT
                    val ease = 0.5f - 0.5f * cos(PI.toFloat() * u)
                    effTail + (effWaist - effTail) * ease
                } else {
                    val u = (s - REF_WAIST_AT) / (1f - REF_WAIST_AT)
                    val ease = 0.5f - 0.5f * cos(PI.toFloat() * u)
                    effWaist + (neckWidth - effWaist) * ease
                }
            val halfW = w * 0.5f
            lx[i] = x + ca * halfW
            ly[i] = y + sa * halfW
            rx[i] = x - ca * halfW
            ry[i] = y - sa * halfW
        }

        val path = buffer.path
        path.reset()
        path.moveTo(lx[0], ly[0])
        for (i in 1..n) path.lineTo(lx[i], ly[i])
        for (i in n downTo 0) path.lineTo(rx[i], ry[i])
        path.close()

        drawPath(path = path, color = bodyColor)
        val tailCenter = Offset(center.x + radius * cos(startRad), center.y + radius * sin(startRad))
        drawCircle(color = bodyColor, radius = effTail * 0.5f, center = tailCenter)
    }

    val headCenter = Offset(center.x + radius * cos(endRad), center.y + radius * sin(endRad))
    drawWorldPinchHead(
        center = headCenter,
        headRadius = headRadius,
        bodyColor = bodyColor,
        eyeColor = eyeColor,
    )
}

/**
 * Calm curled World Pinch for Home's idle surface when no mini player is active (one Arc per screen).
 * Drifts gently in breathing curl angle on Liquid surfaces; completely still in Saver mode.
 */
@Composable
fun IdleWorldPinch(
    modifier: Modifier = Modifier,
    bodyColor: Color = ArcPalette.Chalk,
    eyeColor: Color = ArcPalette.Ink,
    dotColor: Color = ArcPalette.Signal,
) {
    val still = rememberVisualsStill()
    val buffer = remember { WorldPinchBuffer(segments = 60) }
    val swayDeg =
        if (still) {
            0f
        } else {
            val transition = rememberInfiniteTransition(label = "idleWorldPinch")
            val v by transition.animateFloat(
                initialValue = -5f,
                targetValue = 5f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "curlSway",
            )
            v
        }

    Canvas(modifier = modifier) {
        val unit = size.minDimension / 100f
        val center = Offset(size.width * 0.5f, size.height * 0.51f)
        drawWorldPinchArc(
            center = center,
            radius = 27.5f * unit,
            startDeg = 132f + swayDeg * 0.6f,
            sweepDeg = 264f + swayDeg * 0.8f,
            tailWidth = 17.0f * unit,
            waistWidth = 11.0f * unit,
            neckWidth = 13.0f * unit,
            headRadius = 10.4f * unit,
            bodyColor = bodyColor,
            eyeColor = eyeColor,
            buffer = buffer,
            dotRadius = 6.8f * unit,
            dotColor = dotColor,
        )
    }
}

/**
 * Hands over between Home's idle World Pinch and the mini player's progress ring
 * so only one Arc is on screen at a time.
 */
object WorldPinchTravel {
    var miniRingAlpha by mutableFloatStateOf(1f)
}

/**
 * Draws the Home World Pinch mascot and animates it gliding to the right edge of the screen and down
 * into the MiniPlayer when playback opens for the first time, and back up along the right edge to its
 * idle spot beside the greeting when the MiniPlayer closes. Completely still in Saver mode.
 */
@Composable
fun HomeWorldPinchOverlay(
    hasSong: Boolean,
    idleAnchor: Offset?,
    idleAlpha: () -> Float,
    bodyColor: Color,
    eyeColor: Color,
    dotColor: Color = ArcPalette.Signal,
    modifier: Modifier = Modifier,
) {
    val still = rememberVisualsStill()
    val buffer = remember { WorldPinchBuffer(segments = 60) }
    val travel = remember { Animatable(if (hasSong) 1f else 0f) }
    var seenHasSong by remember { mutableStateOf(hasSong) }

    LaunchedEffect(hasSong, still) {
        val target = if (hasSong) 1f else 0f
        if (still || seenHasSong == hasSong) {
            travel.snapTo(target)
            WorldPinchTravel.miniRingAlpha = target
            seenHasSong = hasSong
            return@LaunchedEffect
        }
        seenHasSong = hasSong
        if (hasSong) {
            WorldPinchTravel.miniRingAlpha = 0f
            travel.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing)) {
                WorldPinchTravel.miniRingAlpha = ((value - 0.84f) / 0.16f).coerceIn(0f, 1f)
            }
            WorldPinchTravel.miniRingAlpha = 1f
        } else {
            WorldPinchTravel.miniRingAlpha = 0f
            travel.animateTo(0f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
    }

    DisposableEffect(Unit) {
        onDispose { WorldPinchTravel.miniRingAlpha = 1f }
    }

    val swayDeg =
        if (still || hasSong) {
            0f
        } else {
            val transition = rememberInfiniteTransition(label = "homeWorldPinchSway")
            val v by transition.animateFloat(
                initialValue = -5f,
                targetValue = 5f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "sway",
            )
            v
        }

    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = travel.value
        if (t >= 0.995f) return@Canvas
        val start = idleAnchor ?: Offset(size.width - 37.dp.toPx(), 110.dp.toPx())
        val miniCenter =
            Offset(
                x = 45.dp.toPx(),
                y = size.height - navBottomPx - CapsuleNavHeight.toPx() - MiniPlayerHeight.toPx() * 0.5f - 6.dp.toPx(),
            )
        val rightEdgeX = size.width - 14.dp.toPx()

        fun ease(u: Float): Float = if (u < 0.5f) 2f * u * u else 1f - (-2f * u + 2f) * (-2f * u + 2f) * 0.5f

        val pos: Offset
        val rotDeg: Float
        val scale: Float
        val handoffAlpha: Float
        val dotScale: Float

        when {
            t <= 0.001f -> {
                pos = start
                rotDeg = 0f
                scale = 1f
                handoffAlpha = idleAlpha().coerceIn(0f, 1f)
                dotScale = 1f
            }
            t < 0.25f -> {
                // Leg 1: glide out from greeting slot to the right edge of the screen
                val u = ease(t / 0.25f)
                pos = Offset(start.x + (rightEdgeX - start.x) * u, start.y + 10.dp.toPx() * u)
                rotDeg = u * 45f
                scale = 1f - 0.10f * u
                handoffAlpha = 1f
                dotScale = (1f - u * 1.4f).coerceIn(0f, 1f)
            }
            t < 0.72f -> {
                // Leg 2: travel cleanly along the right edge toward the MiniPlayer row
                val u = ease((t - 0.25f) / 0.47f)
                val edgeStartY = start.y + 10.dp.toPx()
                pos =
                    Offset(
                        x = rightEdgeX - sin(u * PI.toFloat()) * 4.dp.toPx(),
                        y = edgeStartY + (miniCenter.y - edgeStartY) * u,
                    )
                rotDeg = 45f + u * 270f
                scale = 0.90f
                handoffAlpha = 1f
                dotScale = 0f
            }
            else -> {
                // Leg 3: sweep across into the MiniPlayer cover ring and hand off
                val u = ease((t - 0.72f) / 0.28f)
                pos =
                    Offset(
                        x = rightEdgeX + (miniCenter.x - rightEdgeX) * u,
                        y = miniCenter.y - sin(u * PI.toFloat()) * 14.dp.toPx(),
                    )
                rotDeg = 315f + u * 45f
                scale = 0.90f + 0.36f * u
                handoffAlpha = (1f - ((u - 0.65f) / 0.35f).coerceIn(0f, 1f))
                dotScale = 0f
            }
        }

        if (handoffAlpha <= 0.01f) return@Canvas
        val iconSize = 34.dp.toPx()
        val unit = iconSize / 100f
        withTransform({
            translate(left = pos.x - iconSize * 0.5f, top = pos.y - iconSize * 0.5f)
            scale(scaleX = scale, scaleY = scale, pivot = Offset(iconSize * 0.5f, iconSize * 0.5f))
            rotate(degrees = rotDeg, pivot = Offset(iconSize * 0.5f, iconSize * 0.5f))
        }) {
            val localCenter = Offset(iconSize * 0.5f, iconSize * 0.51f)
            drawWorldPinchArc(
                center = localCenter,
                radius = 27.5f * unit,
                startDeg = 132f + swayDeg * 0.6f,
                sweepDeg = 264f + swayDeg * 0.8f,
                tailWidth = 17.0f * unit,
                waistWidth = 11.0f * unit,
                neckWidth = 13.0f * unit,
                headRadius = 10.4f * unit,
                bodyColor = bodyColor.copy(alpha = bodyColor.alpha * handoffAlpha),
                eyeColor = eyeColor.copy(alpha = eyeColor.alpha * handoffAlpha),
                buffer = buffer,
                dotRadius = 6.8f * unit * dotScale,
                dotColor = dotColor.copy(alpha = dotColor.alpha * handoffAlpha),
            )
        }
    }
}
