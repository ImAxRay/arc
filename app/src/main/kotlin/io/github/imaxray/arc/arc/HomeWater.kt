package io.github.imaxray.arc.arc

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.imaxray.arc.utils.rememberEnumPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

val ArcHomeWaterStyleKey = stringPreferencesKey("arcHomeWaterStyle")
val ArcCornerStyleKey = stringPreferencesKey("arcCornerStyle")

enum class HomeWaterStyle {
    SWELLS,
    RIPPLES,
    GLYPHS,
    CONTOURS,
    OFF,
}

enum class ArcCornerStyle(val tileDp: Dp, val pillDp: Dp, val sheetDp: Dp) {
    PEBBLE(tileDp = 24.dp, pillDp = 28.dp, sheetDp = 26.dp),
    HARDWARE(tileDp = 8.dp, pillDp = 14.dp, sheetDp = 22.dp),
    SHARP(tileDp = 4.dp, pillDp = 8.dp, sheetDp = 16.dp),
    ROUNDED(tileDp = 14.dp, pillDp = 28.dp, sheetDp = 28.dp),
}

/** Shared corner geometry token for Home tiles, MiniPlayer, and Player menu. */
val LocalArcCorners = androidx.compose.runtime.staticCompositionLocalOf { ArcCornerStyle.PEBBLE }

internal class LiquidImpulse(
    var cx: Float,
    var cy: Float,
    var velX: Float,
    var velY: Float,
    val halfW: Float,
    val halfH: Float,
    val corner: Float,
    val bornMs: Long,
    var color: Color,
    val amp: Float = 1f,
    var target: LayoutCoordinates? = null,
    val area: GlowArea = GlowArea.Whole,
    val density: Float = 1f,
)

/**
 * Movement-and-pebble dark-liquid surface controller:
 * - Uses a conflated wakeup channel so updating scroll/impulses NEVER recomposes the backdrop or
 *   cancels the animation loop, while sleeping at 0% CPU when completely idle.
 * - Follows the scroll by the pixel, stronger the faster it goes.
 * - Pebble ripples originate around the pebble's rounded-box perimeter, follow the pebble when
 *   scrolled/swiped, and coast forward with carried fluid momentum as they spread and fade.
 */
@Stable
class WaterRipples(
    /** Home and the player docked beside it draw the same water; the dock then runs it for both. */
    internal val shared: Boolean = false,
) {
    internal var overlay: LayoutCoordinates? = null

    /** Where the water starts in the window, so the dock's part carries on from Home's. */
    internal var origin = Offset.Zero
    internal var field: LiquidField? = null

    /** Home is on screen and draws its own part of the shared water. */
    internal var onPage by androidx.compose.runtime.mutableStateOf(false)

    /** The dotted edge between the two. */
    internal val edge = EdgeMotion()

    /** Changes with every moving frame. Read only while drawing, so ticking never recomposes anything. */
    internal val tick = mutableFloatStateOf(0f)

    internal fun place(coordinates: LayoutCoordinates) {
        overlay = coordinates
        origin = coordinates.positionInRoot()
    }
    internal val active = ArrayList<LiquidImpulse>(MAX_IMPULSES)
    internal val wakeChannel = Channel<Unit>(Channel.CONFLATED)

    // Follows a scroll or swipe at once and coasts to a stop after it.
    internal var scrollOffsetX = 0f
    internal var scrollOffsetY = 0f
    internal var coastVelX = 0f
    internal var coastVelY = 0f
    internal var lastPushMs = 0L

    internal var motionEnergy = 0f
    internal var motionPhase = 0f

    internal var holding = 0f
    internal var holdTarget = 0f
    internal var holdCoords: LayoutCoordinates? = null
    internal var holdArea: GlowArea = GlowArea.Whole
    internal var holdDensity: Float = 1f
    internal var holdX = 0f
    internal var holdY = 0f
    internal var holdVelX = 0f
    internal var holdVelY = 0f
    internal var holdHalfW = 24f
    internal var holdHalfH = 24f
    internal var holdCorner = 24f
    internal var holdColor: Color = ArcPalette.Chalk

    private fun signalWake() {
        wakeChannel.trySend(Unit)
    }

    fun wake(amount: Float) {
        val clamped = amount.coerceIn(0f, 1f)
        if (clamped > motionEnergy + 0.008f) {
            motionEnergy = clamped
            signalWake()
        }
    }

    /** Push immediate surface translation + speed-scaled reactivity from vertical scrolling or horizontal module swiping. */
    fun pushFlow(dxPx: Float, dyPx: Float, energyBoost: Float = 0.78f) {
        val cx = dxPx.coerceIn(-90f, 90f)
        val cy = dyPx.coerceIn(-90f, 90f)
        val mag = hypot(cx, cy)
        if (mag < 0.35f) return

        val nowMs = SystemClock.uptimeMillis()
        val dtSec = if (lastPushMs == 0L) 0.016f else ((nowMs - lastPushMs) / 1000f).coerceIn(0.008f, 0.08f)
        lastPushMs = nowMs

        // Moves 1:1 with the scroll.
        scrollOffsetX += cx
        scrollOffsetY += cy

        // Subtle deceleration tail proportional to recent swipe speed (capped cleanly).
        val instVx = (cx / dtSec * 0.14f).coerceIn(-220f, 220f)
        val instVy = (cy / dtSec * 0.14f).coerceIn(-220f, 220f)
        coastVelX = coastVelX * 0.6f + instVx * 0.4f
        coastVelY = coastVelY * 0.6f + instVy * 0.4f

        // Smooth continuous speed-proportional energy (never binary on/off).
        val speedPxPerSec = mag / dtSec
        val normalized = ((speedPxPerSec - 35f) / 2500f).coerceIn(0f, 1f)
        val targetEnergy = (normalized.pow(0.85f) * energyBoost).coerceIn(0f, 0.96f)
        motionEnergy =
            if (targetEnergy > motionEnergy) {
                motionEnergy + (targetEnergy - motionEnergy) * 0.34f
            } else {
                motionEnergy + (targetEnergy - motionEnergy) * 0.12f
            }
        signalWake()
    }

    internal fun measurePebbleCenter(target: LayoutCoordinates?, area: GlowArea, density: Float): Offset? {
        val o = overlay ?: return null
        val c = target ?: return null
        if (!o.isAttached || !c.isAttached) return null
        val w = c.size.width.toFloat()
        val h = c.size.height.toFloat()
        val localRect =
            when (area) {
                GlowArea.Whole -> Rect(0f, 0f, w, h)
                GlowArea.Cover -> {
                    val inset = 12f * density
                    Rect(inset, inset, (w - inset).coerceAtLeast(inset), (inset + w - 2f * inset).coerceAtLeast(inset))
                }
            }
        val a = o.localPositionOf(c, localRect.topLeft)
        val b = o.localPositionOf(c, localRect.bottomRight)
        return Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
    }

    /** Gently bloom color around a held pebble tile's actual rounded-rect perimeter (never from the tap point). */
    fun startHold(
        target: LayoutCoordinates?,
        cornerPx: Float,
        area: GlowArea = GlowArea.Whole,
        density: Float = 1f,
        cover: String? = null,
        context: Context? = null,
        scope: CoroutineScope? = null,
        dark: Boolean = true,
        fallback: Color = ArcPalette.Chalk,
    ) {
        val o = overlay ?: return
        val c = target ?: return
        if (!o.isAttached || !c.isAttached) return
        val w = c.size.width.toFloat()
        val h = c.size.height.toFloat()
        val localRect =
            when (area) {
                GlowArea.Whole -> Rect(0f, 0f, w, h)
                GlowArea.Cover -> {
                    val inset = 12f * density
                    Rect(inset, inset, (w - inset).coerceAtLeast(inset), (inset + w - 2f * inset).coerceAtLeast(inset))
                }
            }
        val a = o.localPositionOf(c, localRect.topLeft)
        val b = o.localPositionOf(c, localRect.bottomRight)
        val left = min(a.x, b.x)
        val top = min(a.y, b.y)
        val right = max(a.x, b.x)
        val bottom = max(a.y, b.y)
        val rectW = (right - left).coerceAtLeast(1f)
        val rectH = (bottom - top).coerceAtLeast(1f)
        val scale = if (localRect.width > 0f) rectW / localRect.width else 1f

        holdCoords = c
        holdArea = area
        holdDensity = density
        holdX = (left + right) * 0.5f
        holdY = (top + bottom) * 0.5f
        holdVelX = 0f
        holdVelY = 0f
        holdHalfW = rectW * 0.5f
        holdHalfH = rectH * 0.5f
        holdCorner = min(cornerPx * scale, min(holdHalfW, holdHalfH))
        holdColor = cover?.let { GlowTints.cached(it, dark) } ?: fallback
        holdTarget = 1f
        wake(0.24f)
        signalWake()
        if (cover != null && context != null && scope != null && !GlowTints.known(cover)) {
            scope.launch {
                val loaded = GlowTints.load(context, cover, dark)
                if (loaded != null) {
                    holdColor = loaded
                    signalWake()
                }
            }
        }
    }

    /** Release a held pebble tile, smoothly expanding its perimeter ripple while following the pebble & carrying momentum. */
    fun endHold(emitSwell: Boolean = true, amp: Float = 0.54f) {
        val carriedAmp = (max(holding, 0.45f) * amp).coerceIn(0.26f, 0.58f)
        if (emitSwell && (holdTarget > 0.1f || holding > 0.05f)) {
            push(
                LiquidImpulse(
                    cx = holdX,
                    cy = holdY,
                    velX = holdVelX,
                    velY = holdVelY,
                    halfW = holdHalfW,
                    halfH = holdHalfH,
                    corner = holdCorner,
                    bornMs = SystemClock.uptimeMillis(),
                    color = holdColor,
                    amp = carriedAmp,
                    target = holdCoords,
                    area = holdArea,
                    density = holdDensity,
                ),
            )
        }
        holdTarget = 0f
        signalWake()
    }

    /** One wave in [color] out from around [target], such as the cover of a song that just started. */
    fun splash(target: LayoutCoordinates?, cornerPx: Float, color: Color, amp: Float = 0.5f) {
        val center = measurePebbleCenter(target, GlowArea.Whole, 1f) ?: return
        val size = target?.size ?: return
        push(LiquidImpulse(center.x, center.y, 0f, 0f, size.width / 2f, size.height / 2f, cornerPx, SystemClock.uptimeMillis(), color, amp))
    }

    private fun push(impulse: LiquidImpulse) {
        if (active.size >= MAX_IMPULSES) active.removeAt(0)
        active.add(impulse)
        signalWake()
    }

    internal fun stepPhysics(nowMs: Long, dt: Float): Boolean {
        val safeDt = dt.coerceIn(0.004f, 0.06f)

        // Keep held pebble halo glued to the pebble if it moves, recording its velocity.
        if (holding > 0.01f || holdTarget > 0.01f) {
            val live = measurePebbleCenter(holdCoords, holdArea, holdDensity)
            if (live != null) {
                val dx = live.x - holdX
                val dy = live.y - holdY
                holdX = live.x
                holdY = live.y
                holdVelX = holdVelX * 0.55f + (dx / safeDt).coerceIn(-1800f, 1800f) * 0.45f
                holdVelY = holdVelY * 0.55f + (dy / safeDt).coerceIn(-1800f, 1800f) * 0.45f
            }
        }

        // Update active ripples: follow their source pebble while coupled, then coast with carried fluid momentum!
        val drag = exp(-safeDt * 2.2f)
        var i = active.lastIndex
        while (i >= 0) {
            val imp = active[i]
            val ageMs = nowMs - imp.bornMs
            if (ageMs > IMPULSE_LIFE_MS) {
                active.removeAt(i)
                i--
                continue
            }
            val ageSec = ageMs / 1000f
            val live = if (ageSec < PEBBLE_FOLLOW_SEC) measurePebbleCenter(imp.target, imp.area, imp.density) else null
            if (live != null) {
                val dx = live.x - imp.cx
                val dy = live.y - imp.cy
                // Ignore huge layout teleports (e.g. item recycled to another position).
                if (abs(dx) < 280f && abs(dy) < 280f) {
                    imp.cx = live.x
                    imp.cy = live.y
                    val vx = (dx / safeDt).coerceIn(-1800f, 1800f)
                    val vy = (dy / safeDt).coerceIn(-1800f, 1800f)
                    imp.velX = imp.velX * 0.5f + vx * 0.5f
                    imp.velY = imp.velY * 0.5f + vy * 0.5f
                } else {
                    imp.target = null
                }
            } else {
                imp.target = null
                imp.cx += imp.velX * safeDt
                imp.cy += imp.velY * safeDt
                imp.velX *= drag
                imp.velY *= drag
            }
            i--
        }
        return active.isNotEmpty()
    }
}

val LocalWaterRipples = compositionLocalOf<WaterRipples?> { null }

@Composable
fun rememberWaterRipples(): WaterRipples = remember { WaterRipples() }

/**
 * Exact pixel scroll delta between consecutive layout snapshots of a [LazyListState] by comparing
 * any item visible in both frames, so it holds when the first visible item changes.
 */
private fun exactLazyListDelta(
    prevOffsets: MutableMap<Any, Int>,
    items: List<androidx.compose.foundation.lazy.LazyListItemInfo>,
): Float {
    var delta = 0f
    var matched = false
    for (item in items) {
        val prev = prevOffsets[item.key]
        if (prev != null) {
            delta = (prev - item.offset).toFloat()
            matched = true
            break
        }
    }
    prevOffsets.clear()
    for (item in items) {
        prevOffsets[item.key] = item.offset
    }
    return if (matched) delta else 0f
}

/** Exact horizontal pixel scroll delta for a [LazyGridState]. */
private fun exactLazyGridDeltaX(
    prevOffsets: MutableMap<Any, Int>,
    items: List<androidx.compose.foundation.lazy.grid.LazyGridItemInfo>,
): Float {
    var delta = 0f
    var matched = false
    for (item in items) {
        val prev = prevOffsets[item.key]
        if (prev != null) {
            delta = (prev - item.offset.x).toFloat()
            matched = true
            break
        }
    }
    prevOffsets.clear()
    for (item in items) {
        prevOffsets[item.key] = item.offset.x
    }
    return if (matched) delta else 0f
}

/** Feed a horizontal [LazyListState] (e.g. Home YouTube rows, Quick Picks) into the shared dark liquid surface. */
@Composable
fun TrackHorizontalWaterFlow(listState: LazyListState, energyBoost: Float = 0.85f) {
    val ripples = LocalWaterRipples.current ?: return
    LaunchedEffect(listState, ripples) {
        val prevOffsets = HashMap<Any, Int>()
        snapshotFlow {
            Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, listState.layoutInfo.visibleItemsInfo)
        }.collect { (_, _, visible) ->
            val delta = exactLazyListDelta(prevOffsets, visible)
            if (abs(delta) > 0.5f) {
                ripples.pushFlow(dxPx = delta * 0.85f, dyPx = 0f, energyBoost = energyBoost)
            }
        }
    }
}

/** Feed a horizontal [LazyGridState] (e.g. Home Quick picks / Recents grid) into the shared dark liquid surface. */
@Composable
fun TrackHorizontalWaterFlow(gridState: LazyGridState, energyBoost: Float = 0.85f) {
    val ripples = LocalWaterRipples.current ?: return
    LaunchedEffect(gridState, ripples) {
        val prevOffsets = HashMap<Any, Int>()
        snapshotFlow {
            Triple(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, gridState.layoutInfo.visibleItemsInfo)
        }.collect { (_, _, visible) ->
            val delta = exactLazyGridDeltaX(prevOffsets, visible)
            if (abs(delta) > 0.5f) {
                ripples.pushFlow(dxPx = delta * 0.85f, dyPx = 0f, energyBoost = energyBoost)
            }
        }
    }
}

/** Moves [ripples] along for whoever draws them. */
@Composable
internal fun RunWater(ripples: WaterRipples, style: HomeWaterStyle, covered: Boolean) {
    // Single persistent coroutine: sleeps on wakeChannel at 0 FPS when idle, runs smoothly without ever cancelling mid-scroll!
    LaunchedEffect(style, covered) {
        if (covered) return@LaunchedEffect
        val isGlyphs = style == HomeWaterStyle.GLYPHS
        while (true) {
            ripples.wakeChannel.receive()
            var shownMs = 0L
            var lastMs = SystemClock.uptimeMillis()
            while (true) {
                if (isGlyphs) delay(18L)
                withFrameMillis { }
                val nowMs = SystemClock.uptimeMillis()
                val dt = ((nowMs - lastMs) / 1000f).coerceIn(0.001f, 0.06f)
                lastMs = nowMs

                val hasImpulses = ripples.stepPhysics(nowMs, dt)

                // Gentle deceleration coast only after scroll stops (> 45ms since last scroll push).
                val idleSincePush = nowMs - ripples.lastPushMs
                val coastDecay = exp(-dt * 8.5f)
                if (idleSincePush > 45L && (abs(ripples.coastVelX) > 2f || abs(ripples.coastVelY) > 2f)) {
                    ripples.scrollOffsetX += ripples.coastVelX * dt
                    ripples.scrollOffsetY += ripples.coastVelY * dt
                }
                ripples.coastVelX *= coastDecay
                ripples.coastVelY *= coastDecay
                val coasting = abs(ripples.coastVelX) > 2f || abs(ripples.coastVelY) > 2f
                if (!coasting) {
                    ripples.coastVelX = 0f
                    ripples.coastVelY = 0f
                }

                // Smooth pebble hold meniscus rise/fall.
                val holdLerp = 1f - exp(-dt * 11f)
                val nextHold = ripples.holding + (ripples.holdTarget - ripples.holding) * holdLerp
                ripples.holding = if (nextHold < 0.008f && ripples.holdTarget == 0f) 0f else nextHold

                // Calm decay of motion energy back to the quiet resting colorless texture.
                val decay = exp(-dt * 2.8f)
                ripples.motionEnergy = (ripples.motionEnergy * decay).let { if (it < 0.01f) 0f else it }

                // The phase only moves forward, and only while something moves.
                if (ripples.motionEnergy > 0.01f || ripples.holding > 0.01f) {
                    ripples.motionPhase = (ripples.motionPhase + dt * (0.22f + ripples.motionEnergy * 0.72f)) % 10_000f
                }

                val rests = !hasImpulses && !coasting && ripples.motionEnergy <= 0f && ripples.holding <= 0f
                val pressed = hasImpulses || ripples.holding > 0f
                if (pressed || rests || nowMs - shownMs >= WATER_FRAME_MS) {
                    shownMs = nowMs
                    ripples.tick.floatValue = (nowMs / 1000f) % 3600f
                }
                if (rests) break
            }
        }
    }
}

/**
 * Subtle dark-liquid backdrop:
 * - Never recomposes while scrolling or animating (wakes via conflated Channel, sleeps at 0% idle CPU).
 * - Tracks vertical scroll & horizontal module swipes 1:1 with exact pixel deltas.
 * - Pebble ripples radiate smoothly around each pebble's perimeter, follow the pebble while swiped,
 *   and keep their momentum as they gently spread out and fade.
 */
@Composable
fun HomeWaterBackdrop(
    ripples: WaterRipples,
    listState: LazyListState? = null,
    scrollState: ScrollState? = null,
    liquidField: LiquidField? = null,
    styleOverride: HomeWaterStyle? = null,
    modifier: Modifier = Modifier,
) {
    val savedStyle by rememberEnumPreference(ArcHomeWaterStyleKey, HomeWaterStyle.SWELLS)
    val style = styleOverride ?: savedStyle
    val still = rememberVisualsStill()
    val covered = styleOverride == null && ArcLineSignals.playerExpanded
    val density = LocalDensity.current.density

    if (style == HomeWaterStyle.OFF || still) {
        Canvas(modifier.fillMaxSize().onPlaced(ripples::place)) {}
        return
    }

    // Exact per-item pixel delta tracking (never jumps across different-height Home modules).
    if (listState != null) {
        LaunchedEffect(listState) {
            val prevOffsets = HashMap<Any, Int>()
            snapshotFlow {
                Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, listState.layoutInfo.visibleItemsInfo)
            }.collect { (_, _, visible) ->
                val delta = exactLazyListDelta(prevOffsets, visible)
                if (abs(delta) > 0.5f) {
                    ripples.pushFlow(0f, delta * 0.72f, energyBoost = 0.85f)
                }
            }
        }
    }

    if (scrollState != null) {
        LaunchedEffect(scrollState) {
            var lastVal = scrollState.value
            snapshotFlow { scrollState.value }.collect { cur ->
                val delta = (cur - lastVal).toFloat()
                lastVal = cur
                if (abs(delta) > 0.5f) {
                    ripples.pushFlow(0f, delta * 0.72f, energyBoost = 0.85f)
                }
            }
        }
    }

    // Wake texture subtly only on real phone tilt changes (never fires when phone rests still).
    if (liquidField != null) {
        LaunchedEffect(liquidField) {
            var prevX = liquidField.tiltX
            var prevY = liquidField.tiltY
            snapshotFlow { liquidField.tiltX to liquidField.tiltY }.collectLatest { (tx, ty) ->
                val speed = hypot(tx - prevX, ty - prevY)
                prevX = tx
                prevY = ty
                if (speed > 0.025f) {
                    ripples.wake((speed * 6.5f).coerceIn(0.14f, 0.45f))
                }
            }
        }
    }

    androidx.compose.runtime.SideEffect { ripples.field = liquidField }
    if (!ripples.shared) RunWater(ripples, style, covered)
    DisposableEffect(ripples) {
        ripples.onPage = true
        onDispose { ripples.onPage = false }
    }

    if (style == HomeWaterStyle.GLYPHS) {
        GlyphWaterCanvas(ripples = ripples, frameTick = { ripples.tick.floatValue }, liquidField = liquidField, modifier = modifier)
        return
    }

    if (Build.VERSION.SDK_INT >= 33) {
        val shaderHolder = remember { HomeWaterShader() }
        val boost = rememberDaylightBoost()
        val modeId = style.shaderMode
        Canvas(
            modifier
                .fillMaxSize()
                .onPlaced(ripples::place)
                // kept as a finished picture, so the tiles moving above it don't run the shader again
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    @Suppress("UNUSED_VARIABLE")
                    val tick = ripples.tick.floatValue
                    shaderHolder.update(size.width, size.height, density, ripples, modeId, boost.value)
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, shaderHolder.paint)
                    }
                },
        ) {}
    } else {
        // Soft radial pebble-color swell fallback for Android 8-12.
        Canvas(modifier.fillMaxSize().onPlaced(ripples::place)) {
            @Suppress("UNUSED_VARIABLE")
            val tick = ripples.tick.floatValue
            val nowMs = SystemClock.uptimeMillis()
            if (ripples.holding > 0.02f) {
                val r = max(ripples.holdHalfW, ripples.holdHalfH) + 48.dp.toPx() * ripples.holding
                val c = Offset(ripples.holdX, ripples.holdY)
                drawCircle(
                    brush = Brush.radialGradient(0f to ripples.holdColor.copy(alpha = 0.13f * ripples.holding), 1f to Color.Transparent, center = c, radius = r),
                    radius = r,
                    center = c,
                )
            }
            for (imp in ripples.active) {
                val age = ((nowMs - imp.bornMs) / 1000f).coerceAtLeast(0f)
                val radius = max(imp.halfW, imp.halfH) + (12f + age * 92f) * density
                val fade = exp(-age * 1.35f) * imp.amp
                if (fade <= 0.02f) continue
                val center = Offset(imp.cx, imp.cy)
                drawCircle(
                    brush = Brush.radialGradient(0f to imp.color.copy(alpha = 0.15f * fade), 1f to Color.Transparent, center = center, radius = radius),
                    radius = radius,
                    center = center,
                )
            }
        }
    }
}

private val WATER_BAYER =
    intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5,
    )

// Pre-allocated single-char strings so GlyphWaterCanvas creates 0 garbage allocations per frame!
private val WATER_GLYPH_STRINGS = arrayOf("·", ":", "~", "∘", "♪")

private fun sdRoundBoxDp(dx: Float, dy: Float, halfW: Float, halfH: Float, corner: Float): Float {
    val qx = abs(dx) - halfW + corner
    val qy = abs(dy) - halfH + corner
    return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - corner
}

@Composable
private fun GlyphWaterCanvas(
    ripples: WaterRipples,
    frameTick: () -> Float,
    liquidField: LiquidField?,
    modifier: Modifier = Modifier,
) {
    val paint =
        remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.MONOSPACE
                textAlign = Paint.Align.CENTER
            }
        }
    Canvas(modifier.fillMaxSize().onPlaced(ripples::place)) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick()
        val nowMs = SystemClock.uptimeMillis()
        val energy = ripples.motionEnergy
        val holdAmt = ripples.holding
        val phase = ripples.motionPhase
        val invDensity = 1f / density
        val tiltX = (liquidField?.tiltX ?: 0f) * 18f * density
        val tiltY = (liquidField?.tiltY ?: 0f) * 18f * density
        val scrollX = ripples.scrollOffsetX * 0.65f + tiltX
        val scrollY = ripples.scrollOffsetY * 0.68f + tiltY
        val cell = 14.dp.toPx().coerceAtLeast(18f)
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        paint.textSize = cell * 0.64f
        val baseline = -(paint.descent() + paint.ascent()) * 0.5f
        val baseVisibility = 0.44f + 0.56f * energy

        // Precompute hold & impulse bounds in px so cells outside their reach skip sdRoundBox/exp completely!
        val hasHold = holdAmt > 0.02f
        val holdHalfWDp = ripples.holdHalfW * invDensity
        val holdHalfHDp = ripples.holdHalfH * invDensity
        val holdCornerDp = ripples.holdCorner * invDensity
        val holdReachX = ripples.holdHalfW + 85f * density
        val holdReachY = ripples.holdHalfH + 85f * density
        val activeList = ripples.active
        val activeCount = activeList.size
        val chalkRgb = ArcPalette.Chalk.toArgb() and 0x00FFFFFF
        val holdRgb = ripples.holdColor.toArgb() and 0x00FFFFFF
        val phaseA = phase * 0.36f
        val phaseB = phase * 0.20f
        val phaseC = phase * 0.26f

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            for (row in 0 until rows) {
                val py = row * cell + cell * 0.5f
                val wy = (py + scrollY) * invDensity
                val rowBayer = (row and 3) shl 2
                val cosWy = cos(wy * 0.018f - phaseB) * 1.05f
                val wyTerm2 = wy * 0.026f - phaseC
                val inHoldY = hasHold && abs(py - ripples.holdY) <= holdReachY

                for (col in 0 until cols) {
                    val px = col * cell + cell * 0.5f
                    val wx = (px + scrollX) * invDensity
                    val wave =
                        0.48f +
                            0.28f * sin(wx * 0.022f + phaseA + cosWy) +
                            0.24f * cos(wyTerm2 - wx * 0.012f)
                    var v = wave * baseVisibility
                    var pebbleGlow = 0f
                    var tintRgb = chalkRgb

                    if (inHoldY && abs(px - ripples.holdX) <= holdReachX) {
                        val hd = max(0f, sdRoundBoxDp((px - ripples.holdX) * invDensity, (py - ripples.holdY) * invDensity, holdHalfWDp, holdHalfHDp, holdCornerDp))
                        val hGlow = exp(-(hd * hd) / (36f * 36f)) * holdAmt * 0.62f
                        if (hGlow > pebbleGlow) {
                            pebbleGlow = hGlow
                            tintRgb = holdRgb
                        }
                    }
                    for (k in 0 until activeCount) {
                        val imp = activeList[k]
                        val age = ((nowMs - imp.bornMs) / 1000f).coerceAtLeast(0f)
                        if (age > 2.6f) continue
                        val front = 6f + age * 88f
                        val reach = (front + 58f) * density
                        if (abs(px - imp.cx) > imp.halfW + reach || abs(py - imp.cy) > imp.halfH + reach) continue
                        val d = max(0f, sdRoundBoxDp((px - imp.cx) * invDensity, (py - imp.cy) * invDensity, imp.halfW * invDensity, imp.halfH * invDensity, imp.corner * invDensity))
                        val sigma = 20f + age * 18f
                        val band = exp(-((d - front) * (d - front)) / (sigma * sigma))
                        val contrib = band * exp(-age * 1.25f) * imp.amp * 0.72f
                        if (contrib > pebbleGlow) {
                            pebbleGlow = contrib
                            tintRgb = imp.color.toArgb() and 0x00FFFFFF
                        }
                    }
                    v += pebbleGlow

                    val th = (WATER_BAYER[rowBayer + (col and 3)] + 0.5f) * 0.0625f
                    val lvl = v - th * 0.50f
                    if (lvl < 0.08f) continue
                    val idx = (lvl * 4.8f).toInt().coerceIn(0, WATER_GLYPH_STRINGS.lastIndex)
                    val isColored = pebbleGlow > 0.12f
                    val alpha =
                        if (isColored) {
                            (0.22f + lvl * 0.50f).coerceIn(0.14f, 0.66f)
                        } else {
                            (lvl * (0.18f + 0.22f * energy)).coerceIn(0.05f, 0.30f)
                        }
                    val aByte = (alpha * 255f).toInt().coerceIn(0, 255)
                    paint.color = (aByte shl 24) or (if (isColored) tintRgb else chalkRgb)
                    native.drawText(WATER_GLYPH_STRINGS[idx], px, py + baseline, paint)
                }
            }
        }
    }
}

@RequiresApi(33)
/**
 * How much stronger the dither gets in daylight, read from the screen brightness setting (auto brightness moves it
 * too), so no light sensor runs. 1 indoors, up to [DAYLIGHT_BOOST] at full brightness.
 */
@Composable
internal fun rememberDaylightBoost(): State<Float> {
    val resolver = LocalContext.current.contentResolver
    val boost = remember { mutableFloatStateOf(1f) }
    DisposableEffect(resolver) {
        fun read() {
            val level = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
            boost.floatValue = 1f + (DAYLIGHT_BOOST - 1f) * ((level - 0.3f) / 0.6f).coerceIn(0f, 1f)
        }
        read()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = read()
        }
        resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return boost
}

private const val DAYLIGHT_BOOST = 2.6f

internal val HomeWaterStyle.shaderMode: Float
    get() =
        when (this) {
            HomeWaterStyle.RIPPLES -> 0f
            HomeWaterStyle.CONTOURS -> 2f
            HomeWaterStyle.SWELLS, HomeWaterStyle.GLYPHS, HomeWaterStyle.OFF -> 1f
        }

@RequiresApi(33)
internal class HomeWaterShader {
    private val shader = RuntimeShader(WATER_AGSL)
    val paint = Paint().apply { shader = this@HomeWaterShader.shader }
    private val rPos = FloatArray(MAX_IMPULSES * 2)
    private val rBox = FloatArray(MAX_IMPULSES * 4) // halfW_dp, halfH_dp, corner_dp, ageSec
    private val rCol = FloatArray(MAX_IMPULSES * 4) // r, g, b, amp

    fun update(width: Float, height: Float, dp: Float, water: WaterRipples, mode: Float, boost: Float) =
        update(
            width = width,
            height = height,
            dp = dp,
            phase = water.motionPhase,
            scrollX = water.scrollOffsetX,
            scrollY = water.scrollOffsetY,
            energy = water.motionEnergy,
            tiltX = water.field?.tiltX ?: 0f,
            tiltY = water.field?.tiltY ?: 0f,
            holdX = water.holdX,
            holdY = water.holdY,
            holdHalfW = water.holdHalfW,
            holdHalfH = water.holdHalfH,
            holdCorner = water.holdCorner,
            holdAmt = water.holding,
            holdColor = water.holdColor,
            mode = mode,
            boost = boost,
            impulses = water.active,
            nowMs = SystemClock.uptimeMillis(),
        )

    private fun update(
        width: Float,
        height: Float,
        dp: Float,
        phase: Float,
        scrollX: Float,
        scrollY: Float,
        energy: Float,
        tiltX: Float,
        tiltY: Float,
        holdX: Float,
        holdY: Float,
        holdHalfW: Float,
        holdHalfH: Float,
        holdCorner: Float,
        holdAmt: Float,
        holdColor: Color,
        mode: Float,
        boost: Float,
        impulses: List<LiquidImpulse>,
        nowMs: Long,
    ) {
        val safeDp = dp.coerceAtLeast(1f)
        shader.setFloatUniform("res", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("dp", safeDp)
        shader.setFloatUniform("phase", phase)
        shader.setFloatUniform("scroll", scrollX, scrollY)
        shader.setFloatUniform("energy", energy)
        shader.setFloatUniform("tilt", tiltX, tiltY)
        shader.setFloatUniform("holdPos", holdX, holdY)
        shader.setFloatUniform("holdBox", holdHalfW / safeDp, holdHalfH / safeDp, holdCorner / safeDp)
        shader.setFloatUniform("holdCol", holdColor.red, holdColor.green, holdColor.blue, holdAmt)
        shader.setFloatUniform("mode", mode)
        shader.setFloatUniform("boost", boost)
        val count = min(impulses.size, MAX_IMPULSES)
        shader.setFloatUniform("count", count.toFloat())
        for (i in 0 until MAX_IMPULSES) {
            if (i < count) {
                val r = impulses[i]
                rPos[i * 2] = r.cx
                rPos[i * 2 + 1] = r.cy
                rBox[i * 4] = r.halfW / safeDp
                rBox[i * 4 + 1] = r.halfH / safeDp
                rBox[i * 4 + 2] = r.corner / safeDp
                rBox[i * 4 + 3] = ((nowMs - r.bornMs) / 1000f).coerceAtLeast(0f)
                rCol[i * 4] = r.color.red
                rCol[i * 4 + 1] = r.color.green
                rCol[i * 4 + 2] = r.color.blue
                rCol[i * 4 + 3] = r.amp
            } else {
                rBox[i * 4 + 3] = 99f
                rCol[i * 4 + 3] = 0f
            }
        }
        shader.setFloatUniform("rPos", rPos)
        shader.setFloatUniform("rBox", rBox)
        shader.setFloatUniform("rCol", rCol)
        // the brightest the plain water gets, so dots that can't light up are skipped before the costly part
        val quiet = holdAmt <= 0.01f && count == 0
        val brightest =
            when {
                mode < 0.5f -> 1.065f * (0.34f + 0.48f * energy)
                mode < 1.5f -> 0.781f * (0.38f + 0.46f * energy)
                else -> 1.001f * (0.36f + 0.48f * energy)
            }
        shader.setFloatUniform("reach", if (quiet) brightest else 2f)
    }
}

// The plain water drifts slowly, so on fast screens it skips every other frame. Ripples from a press get them all.
private const val WATER_FRAME_MS = 15L
private const val MAX_IMPULSES = 4
private const val IMPULSE_LIFE_MS = 2600L
private const val PEBBLE_FOLLOW_SEC = 0.42f

// Subtle movement-driven Bayer 4x4 dark liquid surface:
// - Fixed world-space axes (they don't turn between a vertical scroll and a side swipe).
// - Airy, less-dense perimeter pebble ripples that spread gracefully and linger instead of vanishing abruptly.
private const val WATER_AGSL = """
uniform float2 res;
uniform float dp;
uniform float phase;
uniform float2 scroll;
uniform float energy;
uniform float2 tilt;
uniform float2 holdPos;
uniform float3 holdBox;
uniform float4 holdCol;
uniform float mode;
uniform float boost;
uniform float count;
uniform float reach;
uniform float2 rPos[4];
uniform float4 rBox[4];
uniform float4 rCol[4];

float bayer2(float2 q) {
    return fract(q.x * 0.5 + q.y * q.y * 0.75);
}

// The 4x4 dither grid 0 8 2 10 / 12 4 14 6 / 3 11 1 9 / 15 7 13 5, worked out instead of looked up.
float bayer4(float2 cell) {
    float2 q = mod(cell, 4.0);
    return bayer2(floor(q * 0.5)) * 0.25 + bayer2(mod(q, 2.0)) + 0.03125;
}

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 xy) {
    float cellPx = max(2.0, floor(dp * 2.2));
    float2 cell = floor(xy / cellPx);
    float th = bayer4(cell);
    if (th >= reach) return half4(0.0);
    float2 p = (cell + 0.5) * cellPx;

    // Spatial coordinates translate 1:1 with exact scroll/swipe pixel deltas and gentle tilt.
    float2 wdp = (p + float2(scroll.x * 0.65 + tilt.x * 20.0 * dp, scroll.y * 0.68 + tilt.y * 20.0 * dp)) / dp;

    // Gentle organic warp tied to fixed world axes + monotonic phase (never rotates or loops).
    float warp = 0.0;
    if (holdCol.w > 0.01 || count > 0.5) {
        warp = sin(wdp.x * 0.025 + phase * 0.35) * 5.0 + cos(wdp.y * 0.023 - phase * 0.28) * 5.0;
    }

    float baseLum = 0.0;
    float baseAlpha = 0.0;

    if (mode < 0.5) {
        // RIPPLES: calm world-space water interference caustics translating smoothly with scroll/swipe.
        float c1 = sin(wdp.x * 0.029 + wdp.y * 0.016 + phase * 0.38);
        float c2 = cos(wdp.y * 0.027 - wdp.x * 0.018 - phase * 0.30);
        float c3 = sin((wdp.x - wdp.y) * 0.016 + phase * 0.20);
        float caustic = max(0.0, (c1 * c2 + 0.32 * c3) * 0.64 + 0.22);
        baseLum = caustic * (0.34 + 0.48 * energy);
        baseAlpha = 0.045 + 0.105 * energy;
    } else if (mode < 1.5) {
        // SWELLS: diagonal swells that don't turn on a side swipe.
        float diagA = wdp.y * 0.82 + wdp.x * 0.57;
        float diagB = wdp.x * 0.82 - wdp.y * 0.57;
        float w1 = sin(diagA * 0.021 + phase * 0.36 + sin(diagB * 0.014 + phase * 0.18) * 1.10);
        float w2 = cos(wdp.y * 0.016 - wdp.x * 0.013 - phase * 0.22);
        float crest = max(0.0, (w1 * 0.56 + w2 * 0.44) * 0.54 + 0.24);
        baseLum = crest * (0.38 + 0.46 * energy);
        baseAlpha = 0.055 + 0.11 * energy;
    } else {
        // CONTOURS: contour lines that move with the scroll or swipe.
        float f = sin(wdp.x * 0.019 + phase * 0.05) * cos(wdp.y * 0.019 - phase * 0.04)
                + 0.42 * sin((wdp.x + wdp.y) * 0.013);
        float contour = 1.0 - min(1.0, abs(fract(f * 2.6) - 0.5) * 5.2);
        baseLum = contour * (0.36 + 0.48 * energy);
        baseAlpha = 0.06 + 0.125 * energy;
    }

    // Colorless Chalk texture for resting & movement; pebble press/release blooms cleanly & airily around the pebble.
    float3 tint = float3(0.953, 0.949, 0.933);
    float pebbleLum = 0.0;
    float colorAmt = 0.0;

    // Slim, airy cover-colored halo hugging the held pebble's perimeter (never a thick dense wall).
    if (holdCol.w > 0.01) {
        float edgeDist = sdRoundBox((p - holdPos) / dp, holdBox.xy, holdBox.z);
        if (edgeDist > -4.0) {
            float hd = max(0.0, edgeDist) + warp * 0.3;
            float hAdd = exp(-pow(hd / 18.0, 2.0)) * 0.42 * holdCol.w;
            if (hAdd > pebbleLum) {
                pebbleLum = hAdd;
                colorAmt = min(1.0, hAdd * 1.65);
                tint = holdCol.rgb;
            }
        }
    }

    // Slim, less-dense cover-colored wave spreading gracefully outward around the pebble & lingering smoothly.
    for (int i = 0; i < 4; i++) {
        if (float(i) >= count) break;
        float4 box = rBox[i];
        float age = box.w;
        float4 col = rCol[i];
        if (col.w <= 0.001 || age > 2.6) continue;

        float edgeDist = sdRoundBox((p - rPos[i]) / dp, box.xy, box.z);
        if (edgeDist < -4.0) continue;
        float dist = max(0.0, edgeDist) + warp * 0.42;
        // Slower graceful dissipation so the ripple spreads out and lingers gently instead of vanishing immediately.
        float fade = exp(-age * 1.15) * col.w;
        float front1 = 5.0 + age * 82.0;
        float width1 = 10.5 + age * 10.0;
        float w1 = exp(-pow((dist - front1) / width1, 2.0));
        float w2 = (mode < 0.5)
            ? exp(-pow((dist - max(0.0, front1 - 24.0)) / (8.5 + age * 8.0), 2.0)) * 0.42 * smoothstep(0.10, 0.36, age)
            : 0.0;
        // Modulated lightly by sparse dither peak (0.58) so the ring reads as airy spread-out dots, not a thick solid band.
        float add = (w1 + w2) * fade * 0.64;
        if (add > pebbleLum) {
            pebbleLum = add;
            colorAmt = min(1.0, add * 1.75);
            tint = col.rgb;
        }
    }

    float lum = baseLum + pebbleLum;
    if (lum <= th) {
        return half4(0.0);
    }
    float a = clamp(baseAlpha * 1.15 * boost + colorAmt * 0.24, 0.0, 0.36 * boost);
    return half4(half3(tint * a), half(a));
}
"""
