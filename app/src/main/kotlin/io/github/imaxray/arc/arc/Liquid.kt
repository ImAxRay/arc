package io.github.imaxray.arc.arc

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.imaxray.arc.utils.rememberPreference
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

val ArcLiquidMotionKey = booleanPreferencesKey("arcLiquidMotion")

/**
 * Shared buoyant 3D state for a screen floating on dark liquid: gentle tilt pitch/yaw, vertical
 * scroll inertia, horizontal swipe banking, and a barely-there slow 3D bob phase.
 * Read only inside graphicsLayer / draw blocks to avoid recomposition.
 */
@Stable
class LiquidField {
    var tiltX by mutableFloatStateOf(0f)
    var tiltY by mutableFloatStateOf(0f)
    var scrollDrift by mutableFloatStateOf(0f)
    var swipeDrift by mutableFloatStateOf(0f)
    var swimSec by mutableFloatStateOf(0f)

    internal var swipeTarget = 0f

    // The breathing stops this long after the last scroll, swipe or tilt, so a resting Home draws nothing.
    internal var activeUntilMs = 0L
    internal val wake = Channel<Unit>(Channel.CONFLATED)

    internal fun poke() {
        activeUntilMs = SystemClock.uptimeMillis() + LIQUID_BREATH_IDLE_MS
        wake.trySend(Unit)
    }

    /** Feed horizontal module swipe progress (e.g. Speed Dial pager delta) smoothly without jitter on fast flings. */
    fun pushSwipe(deltaPages: Float) {
        // Ignore discontinuous jumps (e.g. pager snapping across pages or initial settle).
        if (abs(deltaPages) > 0.45f || abs(deltaPages) < 0.0008f) return
        val impulse = (deltaPages * 4.8f).coerceIn(-0.42f, 0.42f)
        swipeTarget = (swipeTarget * 0.68f + impulse).coerceIn(-0.82f, 0.82f)
        poke()
    }
}

private const val LIQUID_BREATH_IDLE_MS = 8_000L

/** Shared liquid field for the current screen; null when Liquid motion is off or in Saver mode. */
val LocalLiquidField = staticCompositionLocalOf<LiquidField?> { null }

/**
 * Tracks calm phone tilt and optional list scroll inertia while resumed.
 * Completely still (returns null) when Saver mode is active or Liquid motion is disabled.
 */
@Composable
fun rememberLiquidField(
    listState: LazyListState? = null,
    activeWhilePlayerExpanded: Boolean = false,
): LiquidField? {
    val enabled by rememberPreference(ArcLiquidMotionKey, true)
    val still = rememberVisualsStill()
    if (!enabled || still) return null

    val field = remember { LiquidField() }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val covered = !activeWhilePlayerExpanded && ArcLineSignals.playerExpanded

    DisposableEffect(lifecycle, context, covered) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor =
            sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                ?: sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val matrix = FloatArray(9)
        var baseX = Float.NaN
        var baseY = 0f

        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val upX: Float
                    val upY: Float
                    if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
                        SensorManager.getRotationMatrixFromVector(matrix, event.values)
                        upX = matrix[6]
                        upY = matrix[7]
                    } else {
                        upX = event.values[0] / SensorManager.GRAVITY_EARTH
                        upY = event.values[1] / SensorManager.GRAVITY_EARTH
                    }
                    if (baseX.isNaN()) {
                        baseX = upX
                        baseY = upY
                    }
                    baseX += (upX - baseX) * LIQUID_REST_DRIFT
                    baseY += (upY - baseY) * LIQUID_REST_DRIFT

                    val targetX = (-(upX - baseX) * LIQUID_TILT_GAIN).coerceIn(-1f, 1f)
                    val targetY = (-(upY - baseY) * LIQUID_TILT_GAIN).coerceIn(-1f, 1f)
                    val nextX = field.tiltX + (targetX - field.tiltX) * LIQUID_SMOOTH
                    val nextY = field.tiltY + (targetY - field.tiltY) * LIQUID_SMOOTH
                    if (abs(nextX - field.tiltX) > LIQUID_EPSILON || abs(nextY - field.tiltY) > LIQUID_EPSILON) field.poke()
                    if (abs(nextX - field.tiltX) > LIQUID_EPSILON) field.tiltX = nextX
                    if (abs(nextY - field.tiltY) > LIQUID_EPSILON) field.tiltY = nextY
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

        var listening = false
        fun start() {
            if (listening || covered || sensor == null) return
            listening = sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }

        fun stop() {
            if (listening) sensors?.unregisterListener(listener)
            listening = false
            baseX = Float.NaN
            field.tiltX = 0f
            field.tiltY = 0f
        }

        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> start()
                    Lifecycle.Event.ON_PAUSE -> stop()
                    else -> Unit
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }

    if (listState != null) {
        val driftAnim = remember { Animatable(0f) }
        LaunchedEffect(listState) {
            var lastIndex = listState.firstVisibleItemIndex
            var lastOffset = listState.firstVisibleItemScrollOffset
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collectLatest { (index, offset) ->
                    val deltaPx =
                        if (index == lastIndex) {
                            (offset - lastOffset).toFloat()
                        } else {
                            ((index - lastIndex) * 90).toFloat()
                        }
                    lastIndex = index
                    lastOffset = offset
                    val impulse = (-deltaPx * 0.018f).coerceIn(-1f, 1f)
                    if (abs(impulse) > 0.02f) {
                        field.poke()
                        val combined = (field.scrollDrift * 0.65f + impulse * 0.55f).coerceIn(-1f, 1f)
                        field.scrollDrift = combined
                        driftAnim.snapTo(combined)
                        delay(45L)
                        driftAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 210f),
                        ) {
                            field.scrollDrift = value
                        }
                    }
                }
        }
    }

    // Drives the slow breathing and the lean with sideways swipes. Paused under the open player and in Saver mode.
    LaunchedEffect(covered) {
        if (covered) return@LaunchedEffect
        field.poke()
        var lastMs = SystemClock.uptimeMillis()
        while (true) {
            if (SystemClock.uptimeMillis() >= field.activeUntilMs && field.swipeDrift == 0f && field.swipeTarget == 0f) {
                // Asleep until the next scroll, swipe or tilt; the bob carries on from where it stopped.
                field.wake.receive()
                lastMs = SystemClock.uptimeMillis()
                continue
            }
            val nowMs = SystemClock.uptimeMillis()
            val dt = ((nowMs - lastMs) / 1000f).coerceIn(0.001f, 0.08f)
            lastMs = nowMs
            field.swimSec = (field.swimSec + dt) % 3600f

            // A second-order low-pass, so a fast swipe of the speed dial leans without a jump.
            val follow = 1f - kotlin.math.exp(-dt * 14f)
            val nextSwipe = field.swipeDrift + (field.swipeTarget - field.swipeDrift) * follow
            field.swipeTarget *= kotlin.math.exp(-dt * 6.5f)
            if (abs(field.swipeTarget) < 0.003f) field.swipeTarget = 0f
            field.swipeDrift = if (abs(nextSwipe) < 0.003f && field.swipeTarget == 0f) 0f else nextSwipe

            val waitMs = if (field.swipeDrift != 0f || field.swipeTarget != 0f) 14L else 44L
            delay(waitMs)
            withFrameMillis { }
        }
    }

    return field
}

/**
 * PS Vita LiveArea-inspired 3D buoyant float over dark liquid:
 * - Subtle per-tile 3D pitch & yaw (`rotationX` / `rotationY`) responding to tilt, scroll inertia,
 *   horizontal swipe banking, and a slow, calm breathing bob.
 * - Zero-cost no-op when [field] is null (Saver mode or Liquid off).
 */
fun Modifier.liquidFloat(
    field: LiquidField?,
    seed: Any? = null,
    weight: Float = 1f,
): Modifier {
    if (field == null) return this
    return composed {
        val feel = remember(seed, weight) { LiquidBuoyancy.from(seed?.hashCode() ?: 0, weight) }
        graphicsLayer {
            val maxShiftPx = LIQUID_MAX_DRIFT_DP.dp.toPx()
            val maxScrollPx = LIQUID_MAX_SCROLL_DP.dp.toPx()
            val swimPx = LIQUID_SWIM_DP.dp.toPx()
            val t = field.swimSec
            val swimX = sin(t * feel.freqX + feel.phase) * swimPx * 0.65f
            val swimY = cos(t * feel.freqY + feel.phase * 1.3f) * swimPx
            val swimPitch = sin(t * feel.freqY * 0.92f + feel.phase * 0.8f) * VITA_SWIM_TILT_DEG * feel.tiltScale
            val swimYaw = cos(t * feel.freqX * 0.88f + feel.phase * 1.4f) * VITA_SWIM_TILT_DEG * feel.tiltScale

            translationX = field.tiltX * maxShiftPx * feel.driftX + field.swipeDrift * maxScrollPx * 0.85f * feel.driftX + swimX
            translationY = field.tiltY * maxShiftPx * feel.driftY + field.scrollDrift * maxScrollPx * feel.scroll + swimY

            // Genuine 3D floating pebble pitch & yaw (calm at rest, deeper banking on tilt/scroll/swipe).
            rotationX = (-field.tiltY * VITA_TILT_DEG * feel.driftY + field.scrollDrift * VITA_SCROLL_PITCH_DEG * feel.scroll + swimPitch).coerceIn(-12f, 12f)
            rotationY = (field.tiltX * VITA_TILT_DEG * feel.driftX - field.swipeDrift * VITA_SWIPE_YAW_DEG * feel.driftX + swimYaw).coerceIn(-12f, 12f)
            rotationZ = field.tiltX * feel.rockDeg + swimYaw * 0.12f
            cameraDistance = 11.5f * density
        }
    }
}

/**
 * Minimalistic PS Vita-style 3D pill/pebble rim bevel + overhead specular catchlight + floating
 * elevation shadow so tiles read as tactile 3D objects suspended above the dark liquid surface
 * without muddy glass refraction. Completely static (0 FPS) in Saver mode.
 */
fun Modifier.vitaBubbleChrome(
    cornerDp: Dp,
    field: LiquidField? = null,
    circular: Boolean = false,
    elevationDp: Dp = 6.dp,
    subtle: Boolean = false,
): Modifier {
    val shape: Shape = if (circular) CircleShape else RoundedCornerShape(cornerDp)
    val sheenTop = if (subtle) 0.045f else 0.09f
    val sheenMid = if (subtle) 0.012f else 0.025f
    val rimLight = if (subtle) 0.11f else 0.17f
    val rimMid = if (subtle) 0.03f else 0.05f
    val rimDark = if (subtle) 0.16f else 0.26f
    return this
        .shadow(
            elevation = if (subtle) 3.dp else elevationDp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = if (subtle) 0.45f else 0.62f),
            spotColor = Color.Black.copy(alpha = if (subtle) 0.55f else 0.74f),
        )
        // Draws the tile flat into its own layer, so liquidFloat's 3D tilt moves one picture: a rounded clip or rim
        // under perspective is rasterised on the CPU and uploaded again every frame.
        .then(if (field != null) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier)
        .drawWithContent {
            drawContent()
            val tx = (field?.tiltX ?: 0f).coerceIn(-1f, 1f)
            val ty = (field?.tiltY ?: 0f).coerceIn(-1f, 1f)
            val radius = if (circular) min(size.width, size.height) * 0.5f else min(cornerDp.toPx(), min(size.width, size.height) * 0.5f)
            val cr = CornerRadius(radius, radius)

            // Quiet overhead 3D dome light sheen that glides subtly as the tile tilts without glaring on tight grids.
            val lightX = size.width * (0.28f - tx * 0.18f)
            val lightY = size.height * (0.14f - ty * 0.14f)
            val sheenBrush =
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = sheenTop),
                    0.46f to Color.White.copy(alpha = sheenMid),
                    1f to Color.Transparent,
                    center = Offset(lightX, lightY),
                    radius = min(size.width, size.height) * 0.88f,
                )
            drawRoundRect(brush = sheenBrush, cornerRadius = cr)

            // A faint rim, so tiles close together stay apart.
            val strokePx = 0.9.dp.toPx()
            val rimBrush =
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = rimLight),
                    0.38f to Color.White.copy(alpha = rimMid),
                    0.68f to Color.Black.copy(alpha = rimDark * 0.45f),
                    1f to Color.Black.copy(alpha = rimDark),
                    start = Offset(size.width * (0.15f - tx * 0.12f), 0f),
                    end = Offset(size.width * (0.85f - tx * 0.12f), size.height),
                )
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                size = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                cornerRadius = CornerRadius((radius - strokePx * 0.5f).coerceAtLeast(0f)),
                style = Stroke(width = strokePx),
            )
        }
}

private class LiquidBuoyancy(
    val driftX: Float,
    val driftY: Float,
    val scroll: Float,
    val rockDeg: Float,
    val tiltScale: Float,
    val phase: Float,
    val freqX: Float,
    val freqY: Float,
) {
    companion object {
        fun from(hash: Int, weight: Float): LiquidBuoyancy {
            val a = (hash and 0xFF) / 255f
            val b = ((hash ushr 8) and 0xFF) / 255f
            val c = ((hash ushr 16) and 0xFF) / 255f
            val sign = if ((hash and 1) == 0) 1f else -1f
            return LiquidBuoyancy(
                driftX = (0.68f + 0.54f * a) * weight,
                driftY = (0.64f + 0.48f * b) * weight,
                scroll = (0.65f + 0.65f * c) * weight,
                rockDeg = sign * (0.25f + 0.28f * b) * weight,
                tiltScale = (0.72f + 0.46f * c) * weight,
                phase = a * 6.283f,
                // Slow 11-15s calm buoyant breathing period so tiles drift smoothly, never jitter.
                freqX = 0.40f + 0.14f * b,
                freqY = 0.35f + 0.13f * c,
            )
        }
    }
}

private const val LIQUID_REST_DRIFT = 0.014f
private const val LIQUID_TILT_GAIN = 1.85f
private const val LIQUID_SMOOTH = 0.14f
private const val LIQUID_EPSILON = 0.002f
private const val LIQUID_MAX_DRIFT_DP = 5.8f
private const val LIQUID_MAX_SCROLL_DP = 4.2f
private const val LIQUID_SWIM_DP = 0.48f
private const val VITA_SWIM_TILT_DEG = 1.65f
private const val VITA_TILT_DEG = 7.4f
private const val VITA_SCROLL_PITCH_DEG = 6.2f
private const val VITA_SWIPE_YAW_DEG = 6.8f
