package io.github.imaxray.arc.arc.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.abs
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.ArcMotion
import io.github.imaxray.arc.arc.ArcPalette
import io.github.imaxray.arc.arc.ArcType
import io.github.imaxray.arc.arc.GlowArea
import io.github.imaxray.arc.arc.LocalArcCorners
import io.github.imaxray.arc.arc.LocalLiquidField
import io.github.imaxray.arc.arc.LocalPressGlow
import io.github.imaxray.arc.arc.LocalWaterRipples
import io.github.imaxray.arc.arc.liquidFloat
import io.github.imaxray.arc.arc.rememberVisualsStill
import androidx.compose.ui.layout.positionInRoot
import io.github.imaxray.arc.constants.ThumbnailCornerRadius
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Height of [ModuleHeader], so modules that fit themselves to the screen can leave room for it. */
val ModuleHeaderHeight = 48.dp

/** How far a Home tile submerges into dark liquid under the finger. */
private const val TILE_SUBMERGE_SCALE = 0.955f
private const val TILE_SUBMERGE_DP = 3.6f
private const val TILE_LIQUID_ROCK = 5.8f

/** A press that starts this soon after touch-down; a scroll moves past the touch slop before then and shows nothing. */
private const val PRESS_DELAY_MS = 60L

/**
 * Every Home tile's Liquid feel: buoyant depth drift on tilt/scroll, and a gentle submerge-and-bob
 * rebound on press without harsh press glows. Nothing happens when a touch turns into a scroll, and
 * the only haptic is long-press. Completely still in Saver mode.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.homeTile(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    cover: String? = null,
    glowArea: GlowArea = GlowArea.Whole,
    glowCorner: Dp = ThumbnailCornerRadius,
): Modifier {
    val still = rememberVisualsStill()
    val liquid = LocalLiquidField.current
    val glow = LocalPressGlow.current
    val ripples = LocalWaterRipples.current
    val corners = LocalArcCorners.current
    val effectiveCorner =
        if (glowCorner == io.github.imaxray.arc.constants.DialCornerRadius || glowCorner == ThumbnailCornerRadius) {
            corners.tileDp
        } else {
            glowCorner
        }
    val rippleTint = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.red * 0.299f + MaterialTheme.colorScheme.background.green * 0.587f + MaterialTheme.colorScheme.background.blue * 0.114f < 0.5f
    val context = androidx.compose.ui.platform.LocalContext.current
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val layoutDensity = LocalDensity.current
    val scale = remember { Animatable(1f) }
    val submerge = remember { Animatable(0f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val bobSpring = remember { androidx.compose.animation.core.spring<Float>(dampingRatio = 0.48f, stiffness = 360f) }

    fun press(at: Offset, size: IntSize) {
        if (still) return
        val x = (at.x / size.width.coerceAtLeast(1) - 0.5f) * 2f
        val y = (at.y / size.height.coerceAtLeast(1) - 0.5f) * 2f
        scope.launch { scale.animateTo(TILE_SUBMERGE_SCALE, tween(95)) }
        scope.launch { submerge.animateTo(1f, tween(95)) }
        scope.launch { tiltY.animateTo(x.coerceIn(-1f, 1f) * TILE_LIQUID_ROCK, tween(95)) }
        scope.launch { tiltX.animateTo(-y.coerceIn(-1f, 1f) * TILE_LIQUID_ROCK, tween(95)) }
        val cornerPx = with(layoutDensity) { effectiveCorner.toPx() }
        glow?.press(placed[0], cornerPx, glowArea, cover)
        ripples?.startHold(
            target = placed[0],
            cornerPx = cornerPx,
            area = glowArea,
            density = layoutDensity.density,
            cover = cover,
            context = context,
            scope = scope,
            dark = dark,
            fallback = rippleTint,
        )
    }

    fun release(emitSwell: Boolean = true) {
        glow?.release()
        ripples?.endHold(emitSwell = emitSwell)
        if (still) return
        scope.launch { scale.animateTo(1f, bobSpring) }
        scope.launch { submerge.animateTo(0f, bobSpring) }
        scope.launch { tiltX.animateTo(0f, bobSpring) }
        scope.launch { tiltY.animateTo(0f, bobSpring) }
    }

    return liquidFloat(liquid, seed = cover)
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            translationY += submerge.value * TILE_SUBMERGE_DP.dp.toPx()
            rotationX = tiltX.value
            rotationY = tiltY.value
            alpha = 1f - 0.08f * submerge.value.coerceIn(0f, 1f)
            cameraDistance = 14f * density
        }.onPlaced { placed[0] = it }
        .pointerInput(still) {
        if (still) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            // null: still held after the delay; true: lifted already (a quick tap); false: it became a scroll
            val early =
                withTimeoutOrNull(PRESS_DELAY_MS) {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        if (!change.pressed) return@withTimeoutOrNull true
                        if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull false
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
            when (early) {
                false -> return@awaitEachGesture
                true -> {
                    scope.launch {
                        press(down.position, size)
                        kotlinx.coroutines.delay(90)
                        release(emitSwell = true)
                    }
                    return@awaitEachGesture
                }
                null -> press(down.position, size)
            }
            var dragged = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if ((change.position - down.position).getDistance() > slop) {
                    dragged = true
                    break
                }
            }
            release(emitSwell = !dragged)
        }
    }.then(
        // Submerge-and-bob is the press feedback; no ripple behind rounded tiles.
        if (onLongClick == null) {
            Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)
        } else {
            Modifier.combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (!still) {
                        scope.launch { scale.animateTo(ArcMotion.LIFTED_SCALE, ArcMotion.snappy()) }
                        scope.launch { submerge.animateTo(-0.5f, ArcMotion.snappy()) }
                    }
                    onLongClick()
                },
            )
        },
    )
}

/** A Home module's title: small caps name, a play button when the module can play as a queue, a chevron when it opens a page. */
@Composable
fun ModuleHeader(
    title: String,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val edit = LocalHomeEdit.current
    val untitled = LocalModuleKey.current?.let { it in LocalUntitled.current } == true
    // a hidden name still shows faintly while editing, so the module can be found and held
    if (untitled && !LocalHomeEditing.current) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .height(ModuleHeaderHeight)
                .graphicsLayer { alpha = if (untitled) 0.5f else 1f }
                .then(
                    when {
                        edit != null -> Modifier.combinedClickable(onClick = onClick ?: {}, onLongClick = edit.enter)
                        onClick != null -> Modifier.clickable(onClick = onClick)
                        else -> Modifier
                    },
                )
                .padding(start = 20.dp, end = 12.dp),
    ) {
        Text(
            title.uppercase(),
            style = ArcType.CapsLabel,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onPlay != null) {
            IconButton(onClick = onPlay) {
                Icon(painterResource(R.drawable.play), contentDescription = stringResource(R.string.play_all), tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
        if (onClick != null) {
            Icon(
                painterResource(R.drawable.navigate_next),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp).size(22.dp),
            )
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

/**
 * Page dots: the current page's dot is stretched into a pill, and the pill flows into the next dot as the pager moves.
 * Reads the pager's position while drawing, so a swipe redraws this without recomposing anything.
 */
/**
 * Pager fling that settles on the nearest page when let go slowly, at once and slowing down. On the phone Compose's own
 * sent a page turned 97% back a whole page now and then, and its spring from rest looked like the settle came late.
 * Real flings keep Compose's snap, but hand no speed on afterwards, where it played as a late stretch of the page.
 */
@Composable
fun rememberPageFling(state: PagerState): TargetedFlingBehavior {
    val fling = PagerDefaults.flingBehavior(state)
    val minVelocity = with(LocalDensity.current) { 400.dp.toPx() }
    return remember(state, fling, minVelocity) {
        object : TargetedFlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float, onRemainingDistanceUpdated: (Float) -> Unit): Float {
                if (abs(initialVelocity) >= minVelocity) {
                    with(fling) { performFling(initialVelocity, onRemainingDistanceUpdated) }
                    return 0f
                }
                val info = state.layoutInfo
                val distance = -state.currentPageOffsetFraction * (info.pageSize + info.pageSpacing)
                var done = 0f
                animate(0f, distance, animationSpec = tween(220, easing = LinearOutSlowInEasing)) { value, _ -> done += scrollBy(value - done) }
                return 0f
            }
        }
    }
}

@Composable
fun PageDots(state: PagerState, modifier: Modifier = Modifier) {
    val idle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val active = MaterialTheme.colorScheme.primary
    val pages = state.pageCount
    Spacer(
        modifier
            .width(PageDot * pages + (PagePill - PageDot) + PageDotGap * (pages - 1))
            .height(24.dp)
            .drawBehind {
                val dot = PageDot.toPx()
                val stretch = PagePill.toPx() - dot
                val gap = PageDotGap.toPx()
                val top = (size.height - dot) / 2
                val position = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, (pages - 1).toFloat())
                var x = 0f
                for (page in 0 until pages) {
                    val near = (1f - abs(position - page)).coerceIn(0f, 1f)
                    val width = dot + stretch * near
                    drawRoundRect(lerp(idle, active, near), Offset(x, top), Size(width, dot), CornerRadius(dot / 2))
                    x += width + gap
                }
            },
    )
}

private val PageDot = 6.dp
private val PagePill = 20.dp
private val PageDotGap = 6.dp

/** Height of [HomeDayHeader], kept fixed so the dial under it can fit the rest of the screen. */
internal val DayHeaderHeight = 84.dp

/**
 * "SATURDAY · 14 NOV" in small caps over a thin greeting for the time of day; the top of Home. It fades out as Home
 * scrolls up, read while drawing so scrolling never recomposes it.
 */
@Composable
fun HomeDayHeader(
    listState: LazyListState,
    onIdleArcAnchor: (Offset) -> Unit = {},
) {
    // Home stays composed in the background, so the day and greeting are read again whenever the app comes back
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now().truncatedTo(ChronoUnit.HOURS), lifecycle) {
        lifecycle.currentStateFlow.collect { if (it == Lifecycle.State.RESUMED) value = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS) }
    }
    val greeting =
        when (now.hour) {
            in 5..11 -> R.string.arc_home_morning
            in 12..17 -> R.string.arc_home_afternoon
            in 18..22 -> R.string.arc_home_evening
            else -> R.string.arc_home_night
        }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(DayHeaderHeight)
                .graphicsLayer {
                    alpha =
                        if (listState.firstVisibleItemIndex > 0) {
                            0f
                        } else {
                            1f - (listState.firstVisibleItemScrollOffset / (DayHeaderHeight.toPx() * 0.7f)).coerceIn(0f, 1f)
                        }
                }.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
    ) {
        Column(verticalArrangement = Arrangement.Bottom, modifier = Modifier.weight(1f)) {
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE · d MMM")).uppercase(),
                style = ArcType.CapsLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                stringResource(greeting),
                style = ArcType.PageTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(
            modifier =
                Modifier
                    .size(34.dp)
                    .onPlaced { coords ->
                        val topLeft = coords.positionInRoot()
                        onIdleArcAnchor(Offset(topLeft.x + coords.size.width * 0.5f, topLeft.y + coords.size.height * 0.5f))
                    },
        )
    }
}
