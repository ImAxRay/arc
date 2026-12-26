package io.github.imaxray.arc.arc

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.layout.layout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

private class ScrollProxy(
    val fraction: () -> Float,
    val canScroll: () -> Boolean,
    val isScrolling: () -> Boolean,
    val jump: suspend (Float) -> Unit,
    val count: () -> Int = { 0 },
)

/**
 * The titled groups on the page being scrolled, so its scroll bar can name the group under the finger the way
 * Niagara's side strip does. Provided around a settings page; each settings group adds itself.
 */
class ScrollSections {
    internal val groups = mutableStateMapOf<String, LayoutCoordinates>()
    // Resource ids, not the groups' painters: a vector painter drawn at two sizes blurs its other copy.
    internal val icons = HashMap<String, Int>()
    internal var viewport: LayoutCoordinates? = null
    /** Blank space below the page so a group near the end can still sit at the top after a bar jump. */
    internal var tail by mutableIntStateOf(0)
}

val LocalScrollSections = compositionLocalOf<ScrollSections?> { null }

/** Puts a titled block on the page's scroll bar, shown there as its [icon] (a dot without one). */
@Composable
fun Modifier.scrollSection(title: String?, @DrawableRes icon: Int? = null): Modifier {
    val sections = LocalScrollSections.current ?: return this
    if (title.isNullOrBlank()) return this
    SideEffect { if (icon != null) sections.icons[title] = icon else sections.icons.remove(title) }
    DisposableEffect(sections, title) {
        onDispose {
            sections.groups.remove(title)
            sections.icons.remove(title)
        }
    }
    return onGloballyPositioned { sections.groups[title] = it }
}

/** Sliders follow the hand the controls are set for: the panel's side of the screen, whichever way the language runs. */
@Composable
internal fun sliderOnLeft(): Boolean = (LocalLayoutDirection.current == LayoutDirection.Rtl) != LocalPanelLeft.current

/** Keeps [room] free on the slider's side. */
@Composable
internal fun Modifier.sliderRoom(room: Dp): Modifier = if (LocalPanelLeft.current) padding(start = room) else padding(end = room)

/** [verticalScroll] with Arc's scroll bar: on a page of two or more groups, the groups' icons down the edge; else the line with its dot. */
@Composable
fun Modifier.arcScroll(state: ScrollState = rememberScrollState(), insets: PaddingValues = PaddingValues()): Modifier {
    val sections = LocalScrollSections.current
    val grouped by remember(sections) { derivedStateOf { (sections?.groups?.size ?: 0) >= 2 } }
    if (sections != null && grouped) {
        return groupBar(state, sections).onPlaced { sections.viewport = it }.verticalScroll(state).layout { measurable, constraints ->
            val page = measurable.measure(constraints)
            layout(page.width, page.height + sections.tail) { page.place(0, 0) }
        }.sliderRoom(RailClearance)
    }
    val proxy = remember(state) {
        ScrollProxy(
            fraction = { if (state.maxValue in 1 until Int.MAX_VALUE) state.value.toFloat() / state.maxValue else 0f },
            canScroll = { state.maxValue in 1 until Int.MAX_VALUE },
            isScrolling = { state.isScrollInProgress },
            jump = { state.scrollTo((it * state.maxValue).roundToInt()) },
        )
    }
    return arcScrollbar(proxy, insets, persistent = false).verticalScroll(state)
}

/** Where a column of [n] slots stands on the edge: centred between [top] and [bottom], slots at most [maxPitch] apart. */
internal class RailColumn(val n: Int, private val top: Float, private val bottom: Float, maxPitch: Float) {
    val pitch = minOf(maxPitch, (bottom - top) / n.coerceAtLeast(1))

    fun y(slot: Float) = (top + bottom) / 2 + (slot - (n - 1) / 2f) * pitch

    fun slot(y: Float) = (y - (top + bottom) / 2) / pitch + (n - 1) / 2f
}

/** A finger on a column at the edge: which slot it picked and how far the column bows out to it. */
internal class RailTouch {
    var holding by mutableStateOf(false)
    var picked by mutableIntStateOf(-1)
    var fingerY by mutableFloatStateOf(0f)
    var reach by mutableFloatStateOf(0f)
    val grab = Animatable(0f)
}

/**
 * Dragging along either edge picks slots of the column, a tick each; [onPick] gets every new one. A tap within
 * [tapZone] of the column's edge picks the slot under it ([onTap]). Any other tap goes through to what is under it.
 */
@Composable
internal fun Modifier.railTouch(
    touch: RailTouch,
    key: Any,
    tapZone: Dp,
    near: Dp = 40.dp,
    far: Dp = 40.dp,
    column: PointerInputScope.() -> RailColumn?,
    onTap: (Int) -> Unit,
    onPick: (Int) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    val onLeft = sliderOnLeft()
    val still by rememberUpdatedState(rememberVisualsStill())
    val currentColumn by rememberUpdatedState(column)
    val currentTap by rememberUpdatedState(onTap)
    val currentPick by rememberUpdatedState(onPick)

    fun grabTo(target: Float) = scope.launch {
        if (still) touch.grab.snapTo(target) else touch.grab.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 500f))
    }

    return pointerInput(touch, key, onLeft) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val fromEdge = if (onLeft) down.position.x else size.width - down.position.x
            val fromFar = size.width - fromEdge <= far.toPx()
            if ((fromEdge > near.toPx() && !fromFar) || currentColumn() == null) return@awaitEachGesture
            // a tap goes through to whatever is under the edge; only a vertical drag takes the bar
            var taken = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (taken) {
                            change.consume()
                        } else if (!fromFar && fromEdge <= tapZone.toPx()) {
                            val column = currentColumn()
                            val slot = column?.slot(down.position.y)
                            if (column != null && slot != null && slot in -0.5f..(column.n - 0.5f)) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                currentTap(slot.roundToInt().coerceIn(0, column.n - 1))
                                change.consume()
                            }
                        }
                        break
                    }
                    if (!taken) {
                        val moved = change.position - down.position
                        if (abs(moved.y) > slop && abs(moved.y) > abs(moved.x)) {
                            taken = true
                            touch.picked = -1
                            touch.holding = true
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            grabTo(1f)
                        } else if (abs(moved.x) > slop) {
                            break
                        } else {
                            continue
                        }
                    }
                    val column = currentColumn() ?: break
                    touch.fingerY = change.position.y
                    touch.reach = if (fromFar) {
                        BarReachFar.toPx()
                    } else {
                        val x = if (onLeft) change.position.x else size.width - change.position.x
                        (x - 8.dp.toPx()).coerceIn(BarReachMin.toPx(), size.width * BAR_REACH_MAX)
                    }
                    val i = column.slot(touch.fingerY).roundToInt().coerceIn(0, column.n - 1)
                    if (i != touch.picked) {
                        if (touch.picked >= 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        touch.picked = i
                        currentPick(i)
                    }
                    change.consume()
                }
            } finally {
                if (taken) {
                    touch.holding = false
                    grabTo(0f)
                }
            }
        }
    }
}

/** Draws the page with everything outside [top]..[bottom] faded into [ground] by [veil] (0 to 1). */
internal fun ContentDrawScope.drawOnly(top: Float, bottom: Float, veil: Float, ground: Color) {
    // The part that stays is drawn once: twice would double its see-through tiles while the fade runs.
    clipRect(top = top, bottom = bottom, clipOp = ClipOp.Difference) {
        if (veil < 1f) this@drawOnly.drawContent()
        drawRect(ground.copy(alpha = veil.coerceIn(0f, 1f)))
    }
    clipRect(top = top, bottom = bottom) { this@drawOnly.drawContent() }
}

/**
 * Draws the column as one curve bowed out to the finger (flat in Saver). [slot] draws each one: its centre, and how
 * near the finger is, 0 to 1. Returns the crest, where the bubble goes.
 */
internal fun DrawScope.drawRail(column: RailColumn, touch: RailTouch, still: Boolean, onLeft: Boolean, edge: Float, slot: DrawScope.(Int, Offset, Float) -> Unit): Offset {
    val edgeX = if (onLeft) edge else size.width - edge
    val out = if (onLeft) 1f else -1f
    val at = column.slot(touch.fingerY).coerceIn(-0.5f, column.n - 0.5f)
    val lift = if (still) 0f else touch.grab.value.coerceIn(0f, 1.2f)
    val crestY = column.y(at)
    // one raised-cosine bow over the whole column: wide enough that both ends sit near the edge
    val span = maxOf(crestY - column.y(0f), column.y(column.n - 1f) - crestY) + 0.75f * column.pitch
    for (i in 0 until column.n) {
        val cy = column.y(i.toFloat())
        val bow = abs(cy - crestY).let { if (it < span) (1f + cos(PI * it / span).toFloat()) / 2f else 0f }
        val d = abs(i - at)
        val near = if (d < 1.5f) cos(d / 1.5f * (PI / 2)).toFloat() * lift else 0f
        slot(i, Offset(edgeX + out * touch.reach * bow * lift, cy), near)
    }
    return Offset(edgeX + out * touch.reach * lift, crestY)
}

/** The icon column's crest reaches at least this far in, and follows the finger out to [BAR_REACH_MAX] of the width. */
private val BarReachMin = 36.dp
private const val BAR_REACH_MAX = 0.5f

/** Crest of a drag started on the far edge: fixed, since that finger is nowhere near the column. */
private val BarReachFar = 56.dp

/** The cards stop this far short of the edge, so the icon column sits beside them, not on them. */
internal val RailClearance = 16.dp

/**
 * Settings pages, like Niagara's letter strip: each group's icon down the edge, still while the page scrolls, the
 * current group's in the accent colour. Dragging along the edge picks a group by its slot (a tick each), shows only
 * that group just under the top bar (every group at the same spot) with its name in a bubble beside the crest, and the
 * whole icon column bows out towards the finger as one curve, the picked icon under it (flat in Saver). A drag along
 * the far edge works the same column with a fixed bow. Letting go leaves the group where it was shown.
 */
@Composable
private fun Modifier.groupBar(state: ScrollState, sections: ScrollSections): Modifier {
    val scope = rememberCoroutineScope()
    val onLeft = sliderOnLeft()
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    val still by rememberUpdatedState(rememberVisualsStill())
    val touch = remember { RailTouch() }
    var pickedName by remember { mutableStateOf<String?>(null) }
    var jump by remember { mutableStateOf<Job?>(null) }
    val context = LocalContext.current
    val iconImages = remember { HashMap<Int, ImageBitmap?>() }
    val barsTop by rememberUpdatedState(LocalPlayerAwareWindowInsets.current.getTop(LocalDensity.current).toFloat())

    /** How much of the page's top the top bar covers: most pages scroll under it, some start below it. */
    fun covered(): Float = sections.viewport?.takeIf { it.isAttached }?.let { (barsTop - it.positionInWindow().y).coerceAtLeast(0f) } ?: 0f

    /** The page's groups top to bottom, with their bounds in the viewport. */
    fun groups(): List<Pair<String, Rect>> {
        val viewport = sections.viewport?.takeIf { it.isAttached } ?: return emptyList()
        return sections.groups.mapNotNull { (name, coords) ->
            if (coords.isAttached) name to viewport.localBoundingBoxOf(coords, clipBounds = false) else null
        }.sortedBy { it.second.top }
    }

    // the blank tail goes once the page is scrolled back up past it, so nothing on screen moves
    LaunchedEffect(state, sections) {
        snapshotFlow { !touch.holding && sections.tail > 0 && state.value <= state.maxValue - sections.tail }
            .collect { if (it) sections.tail = 0 }
    }

    // waits for the tail to be laid out, so a group near the end can reach the top
    fun jumpTo(target: Int) {
        jump?.cancel()
        jump = scope.launch {
            withTimeoutOrNull(300) { snapshotFlow { state.maxValue }.first { it >= target } }
            state.scrollTo(target)
        }
    }

    fun Density.column(n: Int, height: Float) = RailColumn(n, covered() + 48.dp.toPx(), height - 48.dp.toPx(), 40.dp.toPx())

    fun show(i: Int) {
        val group = groups().getOrNull(i) ?: return
        val target = (group.second.top + state.value - covered()).roundToInt().coerceAtLeast(0)
        sections.tail = (target - (state.maxValue - sections.tail)).coerceAtLeast(0)
        jumpTo(target)
    }

    return this
        .railTouch(
            touch,
            key = state,
            tapZone = RailClearance + 12.dp,
            column = { groups().size.takeIf { it >= 2 && state.maxValue in 1 until Int.MAX_VALUE }?.let { column(it, size.height.toFloat()) } },
            onTap = { show(it) },
        ) { i ->
            pickedName = groups().getOrNull(i)?.first
            show(i)
        }
        .drawWithContent {
            state.value // the current group and the picked group's bounds follow the scroll
            val list = groups()
            val g = touch.grab.value
            val cover = covered()
            val shown = if (g > 0f) list.firstOrNull { it.first == pickedName }?.second else null
            if (shown == null) drawContent() else drawOnly(shown.top.coerceAtLeast(cover), shown.bottom.coerceAtMost(size.height), g, colors.background)
            val n = list.size
            if (n < 2 || state.maxValue !in 1 until Int.MAX_VALUE) return@drawWithContent
            val current = if (touch.holding && touch.picked >= 0) touch.picked else list.indexOfLast { it.second.top <= cover + (size.height - cover) * 0.3f }.coerceAtLeast(0)
            val iconSize = 16.dp.toPx()
            val crest = drawRail(column(n, size.height), touch, still, onLeft, 14.dp.toPx()) { i, at, near ->
                val s = iconSize * (1f + 0.6f * near)
                val tint = when {
                    i == current && touch.holding -> {
                        drawCircle(colors.primary, s * 0.95f, at)
                        colors.onPrimary
                    }
                    i == current -> colors.primary
                    else -> colors.onSurface.copy(alpha = 0.38f + 0.4f * g.coerceIn(0f, 1f))
                }
                val icon = sections.icons[list[i].first]?.let { id -> iconImages.getOrPut(id) { iconImage(context, id, (iconSize * 1.6f).roundToInt()) } }
                if (icon == null) {
                    drawCircle(tint, 2.5.dp.toPx() * (1f + 0.6f * near), at)
                } else {
                    drawImage(
                        icon,
                        dstOffset = IntOffset((at.x - s / 2).roundToInt(), (at.y - s / 2).roundToInt()),
                        dstSize = IntSize(s.roundToInt(), s.roundToInt()),
                        colorFilter = ColorFilter.tint(tint),
                    )
                }
            }
            if (touch.holding) pickedName?.let {
                drawBubble(measurer, it, crest.x + (if (onLeft) 24 else -24).dp.toPx(), crest.y, onLeft, colors.primaryContainer, colors.onPrimaryContainer, 26f)
            }
        }
}

/** Arc's scroll bar over a lazy list with no groups to name. Long lists keep a handle to grab, like Google Photos. */
@Composable
fun Modifier.arcScrollbar(state: LazyListState, insets: PaddingValues = PaddingValues()): Modifier {
    val fade = rememberTopFade(state)
    val proxy = remember(state) {
        fun range(): Int = (state.layoutInfo.totalItemsCount - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)
        ScrollProxy(
            fraction = {
                val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
                val part = if (first != null && first.size > 0) state.firstVisibleItemScrollOffset.toFloat() / first.size else 0f
                ((state.firstVisibleItemIndex + part) / range()).coerceIn(0f, 1f)
            },
            canScroll = { state.canScrollForward || state.canScrollBackward },
            isScrolling = { state.isScrollInProgress },
            jump = {
                state.scrollToItem((it * range()).roundToInt().coerceIn(0, (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)))
                fade()
            },
            count = { state.layoutInfo.totalItemsCount },
        )
    }
    return arcScrollbar(proxy, insets, persistent = true)
}

@Composable
fun Modifier.arcScrollbar(state: LazyGridState, insets: PaddingValues = PaddingValues()): Modifier {
    val fade = rememberTopFade(state)
    val proxy = remember(state) {
        fun range(): Int = (state.layoutInfo.totalItemsCount - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)
        ScrollProxy(
            fraction = { (state.firstVisibleItemIndex.toFloat() / range()).coerceIn(0f, 1f) },
            canScroll = { state.canScrollForward || state.canScrollBackward },
            isScrolling = { state.isScrollInProgress },
            jump = {
                state.scrollToItem((it * range()).roundToInt().coerceIn(0, (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)))
                fade()
            },
            count = { state.layoutInfo.totalItemsCount },
        )
    }
    return arcScrollbar(proxy, insets, persistent = true)
}

/** Sets how far the page counts as scrolled for the fade behind the floating top icons (0 at the top, else negative). */
val LocalTopFade = staticCompositionLocalOf<(Float) -> Unit> { {} }

/**
 * The top fade only hears finger scrolls. This clears it whenever the list is back at its top; call the result after
 * a jump to bring it in.
 */
@Composable
internal fun rememberTopFade(state: ScrollableState): () -> Unit {
    val set = LocalTopFade.current
    LaunchedEffect(state, set) {
        snapshotFlow { state.canScrollBackward }.collect { if (!it) set(0f) }
    }
    return remember(state, set) { { if (state.canScrollBackward) set(-100_000f) } }
}

private const val HANDLE_FROM_ITEMS = 60

@Composable
private fun Modifier.arcScrollbar(
    proxy: ScrollProxy,
    insets: PaddingValues,
    persistent: Boolean,
): Modifier {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slop = LocalViewConfiguration.current.touchSlop
    val onLeft = sliderOnLeft()
    val line = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val handleFill = MaterialTheme.colorScheme.secondaryContainer
    val handleInk = MaterialTheme.colorScheme.onSecondaryContainer
    val bubble = MaterialTheme.colorScheme.primaryContainer

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var touched by remember { mutableIntStateOf(0) }
    val shown = remember { Animatable(0f) }
    val grab by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 600f), label = "scrollGrab")
    val count by remember(proxy) { derivedStateOf { proxy.count() } }
    val handle = persistent && count >= HANDLE_FROM_ITEMS

    LaunchedEffect(proxy) {
        var first = true
        snapshotFlow { Triple(proxy.isScrolling(), dragging, touched) }.collectLatest { (scrolling, held, _) ->
            if (first) {
                first = false
                return@collectLatest
            }
            if (proxy.canScroll()) shown.animateTo(1f, tween(120))
            if (!scrolling && !held) {
                delay(1400)
                shown.animateTo(0f, tween(320))
            }
        }
    }

    val top = with(density) { insets.calculateTopPadding().toPx() + 12.dp.toPx() }
    val bottom = with(density) { insets.calculateBottomPadding().toPx() + 12.dp.toPx() }

    return this
        .pointerInput(proxy, top, bottom, handle, onLeft) {
            val strip = 28.dp.toPx()
            val handleX = 14.dp.toPx()
            val reachY = 40.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!proxy.canScroll()) return@awaitEachGesture
                val fromEdge = if (onLeft) down.position.x else size.width - down.position.x
                val span = size.height - top - bottom
                if (span <= 0f || fromEdge > strip) return@awaitEachGesture
                touched++
                val handleY = top + span * proxy.fraction()
                val onHandle = handle && abs(fromEdge - handleX) < strip && abs(down.position.y - handleY) < reachY
                // a tap goes through to whatever is under the edge (a row's menu); only a vertical drag takes the bar
                var taken = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (taken) change.consume()
                            break
                        }
                        if (!taken) {
                            val moved = change.position - down.position
                            if (abs(moved.y) > slop && abs(moved.y) > abs(moved.x)) {
                                taken = true
                                dragging = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (abs(moved.x) > slop) {
                                break
                            } else {
                                continue
                            }
                        }
                        val offset = if (onHandle) down.position.y - handleY else 0f
                        dragFraction = ((change.position.y - offset - top) / span).coerceIn(0f, 1f)
                        val f = dragFraction
                        scope.launch { proxy.jump(f) }
                        change.consume()
                    }
                } finally {
                    dragging = false
                }
            }
        }
        .drawWithContent {
            drawContent()
            val alpha = shown.value
            if (alpha <= 0f && !handle) return@drawWithContent
            val span = size.height - top - bottom
            if (span <= 0f) return@drawWithContent
            val fraction = if (dragging) dragFraction else proxy.fraction()
            val y = top + span * fraction
            val inset = if (handle) 14.dp.toPx() else 6.dp.toPx()
            val x = if (onLeft) inset else size.width - inset
            if (handle) {
                if (alpha > 0f) drawPill(line.copy(alpha = 0.12f * alpha), x, top, top + span, 2.dp.toPx())
                drawHandle(x, y, if (dragging) accent else handleFill.copy(alpha = 0.75f + 0.25f * alpha), if (dragging) bubble else handleInk, 1f + 0.12f * grab)
            } else {
                val width = 2.dp.toPx() + 2.dp.toPx() * grab
                drawPill(line.copy(alpha = 0.14f * alpha), x, top, top + span, width)
                drawPill((if (dragging) accent else line).copy(alpha = (if (dragging) 1f else 0.55f) * alpha), x, top, y, width)
                drawCircle(if (dragging) accent else line.copy(alpha = 0.8f * alpha), radius = 3.dp.toPx() + 5.dp.toPx() * grab, center = Offset(x, y))
            }
        }
}

private fun DrawScope.drawHandle(x: Float, y: Float, fill: Color, ink: Color, scale: Float) {
    val w = 22.dp.toPx() * scale
    val h = 46.dp.toPx() * scale
    drawRoundRect(fill, Offset(x - w / 2, y - h / 2), Size(w, h), CornerRadius(w / 2))
    val stroke = 1.8.dp.toPx()
    val arm = 4.dp.toPx()
    val gap = 6.dp.toPx()
    drawLine(ink, Offset(x - arm, y - gap + arm / 2), Offset(x, y - gap - arm / 2), stroke)
    drawLine(ink, Offset(x, y - gap - arm / 2), Offset(x + arm, y - gap + arm / 2), stroke)
    drawLine(ink, Offset(x - arm, y + gap - arm / 2), Offset(x, y + gap + arm / 2), stroke)
    drawLine(ink, Offset(x, y + gap + arm / 2), Offset(x + arm, y + gap - arm / 2), stroke)
}

private fun DrawScope.drawPill(color: Color, x: Float, from: Float, to: Float, width: Float) {
    if (to <= from) return
    drawRoundRect(color, Offset(x - width / 2, from), Size(width, to - from), CornerRadius(width / 2))
}

internal fun DrawScope.drawBubble(measurer: TextMeasurer, text: String, x: Float, y: Float, onLeft: Boolean, fill: Color, ink: Color, fontSize: Float) {
    val layout = measurer.measure(text, TextStyle(fontSize = fontSize.sp, fontWeight = FontWeight.Light, color = ink), maxLines = 1)
    val pad = 14.dp.toPx()
    val w = layout.size.width + pad * 2
    val h = layout.size.height + pad
    val left = (if (onLeft) x + 8.dp.toPx() else x - 8.dp.toPx() - w).coerceIn(8.dp.toPx(), (size.width - w - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
    val topY = (y - h / 2).coerceIn(0f, size.height - h)
    drawRoundRect(fill, Offset(left, topY), Size(w, h), CornerRadius(h / 2))
    drawText(layout, topLeft = Offset(left + pad, topY + pad / 2))
}

/** Gives the page inside its own [ScrollSections], so its scroll bar names that page's groups. */
@Composable
fun WithScrollSections(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalScrollSections provides remember { ScrollSections() }, content = content)
}

val ArcDeviceGroupKey = androidx.datastore.preferences.core.stringPreferencesKey("arcDeviceGroup")

/** Ways to group the phone's own songs, each with a header per group in the list and a mark on the scroll bar. */
enum class DeviceGroup(val label: Int) {
    FOLDER(io.github.imaxray.arc.R.string.arc_folders),
    FORMAT(io.github.imaxray.arc.R.string.arc_group_format),
    SIZE(io.github.imaxray.arc.R.string.arc_group_size),
}

fun sizeBand(bytes: Long): String {
    val mb = bytes / 1_000_000.0
    return when {
        mb >= 100 -> "100 MB +"
        mb >= 50 -> "50–100 MB"
        mb >= 20 -> "20–50 MB"
        mb >= 10 -> "10–20 MB"
        mb >= 5 -> "5–10 MB"
        else -> "< 5 MB"
    }
}

/** A group's name inside a long list, in the small caps of the scroll bar's marks (a month, a letter, a folder). */
@Composable
fun ListSectionHeader(name: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
    ) {
        androidx.compose.material3.Text(
            name.uppercase(),
            style = ArcType.CapsLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        androidx.compose.foundation.layout.Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

private fun iconImage(context: Context, @DrawableRes id: Int, px: Int): ImageBitmap? =
    AppCompatResources.getDrawable(context, id)?.toBitmap(px, px)?.asImageBitmap()
