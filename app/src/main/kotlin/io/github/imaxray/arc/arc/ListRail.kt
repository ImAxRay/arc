package io.github.imaxray.arc.arc

import io.github.imaxray.arc.library.ListRow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.imaxray.arc.R
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.library.ListSections
import io.github.imaxray.arc.library.Sectioned
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs

/**
 * [items] in the groups that fit how they are sorted: letters, artists, days or months, bands of play time. The order
 * stays as given, except by date, where [date] decides. A list that can't be grouped that way is counted instead.
 */
@Composable
fun <T> rememberSectioned(
    items: List<T>,
    sort: Enum<*>,
    descending: Boolean,
    name: (T) -> String,
    artist: (T) -> String? = { null },
    date: (T) -> LocalDateTime? = { null },
    playTime: (T) -> Long? = { null },
    count: (T) -> Int = { 0 },
    seconds: (T) -> Int = { 0 },
    year: (T) -> Int? = { null },
): Sectioned<T> {
    val undated = stringResource(R.string.arc_no_date)
    val neverPlayed = stringResource(R.string.arc_never_played)
    return remember(items, sort, descending, undated, neverPlayed) {
        when (sort.name) {
            "NAME" -> ListSections.byLetter(items, name)
            "ARTIST" -> ListSections.byName(items) { artist(it).orEmpty() }
            "CREATE_DATE", "LAST_UPDATED" ->
                if (items.count { date(it) == null } > items.size / 2) {
                    ListSections.byPosition(items)
                } else {
                    val dated = if (descending) items.sortedByDescending(date) else items.sortedBy(date)
                    ListSections.byDate(dated, LocalDate.now(), Locale.getDefault(), undated, date)
                }
            "PLAY_TIME" -> if (items.all { playTime(it) == null }) ListSections.byPosition(items) else ListSections.byTime(items, neverPlayed) { playTime(it) ?: 0L }
            "SONG_COUNT" -> ListSections.byCount(items, count)
            "LENGTH" -> ListSections.byTime(items, undated) { seconds(it) * 1000L }
            "YEAR" -> ListSections.by(items, year, { it?.toString() ?: undated }, { it?.toString() ?: "?" })
            else -> ListSections.byPosition(items)
        }
    }
}

/** [rememberSectioned] for songs, [date] being whichever date the list is sorted by. */
@Composable
fun <T> rememberSongSections(items: List<T>, sort: Enum<*>, descending: Boolean, date: (T) -> LocalDateTime?, song: (T) -> Song): Sectioned<T> =
    rememberSectioned(
        items,
        sort,
        descending,
        name = { song(it).song.title },
        artist = { song(it).orderedArtists.firstOrNull()?.name },
        date = date,
        playTime = { song(it).song.totalPlayTime },
    )

/** Wider than a settings page's: list rows end in buttons, and the phone's own back swipe starts at the very edge. */
private val ListRailClearance = 32.dp

/** A grid's cells have a margin of their own. */
private val GridRailClearance = 16.dp

/** Library grids sit closer than their cells' own margins, so the covers stay large beside the slider. */
val LibraryGridGap = Arrangement.spacedBy((-8).dp)

/** Keeps a row clear of the slider, when [list] has one. */
@Composable
fun Modifier.railClearance(list: Sectioned<*>): Modifier = if (list.slides && !LocalClearOfRail.current) sliderRoom(ListRailClearance) else this

/** The same for a grid, on both sides, so it stays in the middle. Kept without a slider too: covers are one size on every Library page. */
@Composable
fun PaddingValues.withRail(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        calculateStartPadding(direction) + GridRailClearance,
        calculateTopPadding(),
        calculateEndPadding(direction) + GridRailClearance,
        calculateBottomPadding(),
    )
}

/** A grid's title, chips and sort row, as wide as they are over a list: the room [withRail] keeps is only for the cells. */
@Composable
fun RailHeader(content: @Composable () -> Unit) {
    Box(
        Modifier.layout { measurable, constraints ->
            val out = GridRailClearance.roundToPx()
            val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * out, maxWidth = constraints.maxWidth + 2 * out))
            layout(constraints.maxWidth, placeable.height) { placeable.place(-out, 0) }
        },
    ) { content() }
}

/** The slider over a list that ends in [list]'s rows ([headers]: with a header row per group) and then [after] others. */
@Composable
fun Modifier.listRail(state: LazyListState, insets: PaddingValues, list: Sectioned<*>, headers: Boolean = true, columns: Int = LocalPageColumns.current, after: Int = 0): Modifier {
    if (!list.slides) return arcScrollbar(state, insets)
    val view = remember(state) {
        RailList(
            state,
            first = { state.firstVisibleItemIndex },
            total = { state.layoutInfo.totalItemsCount },
            bounds = { from, until ->
                val start = state.layoutInfo.viewportStartOffset
                val shown = state.layoutInfo.visibleItemsInfo.filter { it.index in from until until }
                if (shown.isEmpty()) null else (shown.first().offset - start).toFloat() to (shown.last().run { offset + size } - start).toFloat()
            },
            jump = { state.scrollToItem(it) },
        )
    }
    return rail(view, insets, list, headers, columns, after)
}

@Composable
fun Modifier.listRail(state: LazyGridState, insets: PaddingValues, list: Sectioned<*>): Modifier {
    // A grid always has the room, so even a short one gets the slider.
    if (list.sections.isEmpty()) return arcScrollbar(state, insets)
    val view = remember(state) {
        RailList(
            state,
            first = { state.firstVisibleItemIndex },
            total = { state.layoutInfo.totalItemsCount },
            bounds = { from, until ->
                val start = state.layoutInfo.viewportStartOffset
                val shown = state.layoutInfo.visibleItemsInfo.filter { it.index in from until until }
                if (shown.isEmpty()) null else (shown.first().offset.y - start).toFloat() to (shown.last().run { offset.y + size.height } - start).toFloat()
            },
            jump = { state.scrollToItem(it) },
        )
    }
    return rail(view, insets, list, headers = false, columns = 1)
}

private class RailList(
    val state: ScrollableState,
    val first: () -> Int,
    val total: () -> Int,
    /** Top and bottom of the rows in this index range that are on screen, or null. */
    val bounds: (Int, Int) -> Pair<Float, Float>?,
    val jump: suspend (Int) -> Unit,
)

/** The slider starts this far under the top bar, below a list's own title, chips and sort row. */
private val RailTop = 176.dp

/** Room at the bottom for the back-to-top circle. */
private val RailBottom = 76.dp
private val StopPitch = 7.dp

/** Marks closer together than this are left out. */
private val MarkGap = 13.sp

/** How long the finger stays on one stop before the page goes there. */
private const val SETTLE_MS = 50L

/** How much of the rest of the list fades out while a group is picked; its neighbours stay readable as a hint. */
private const val RAIL_VEIL = 0.85f

/**
 * The settings pages' slider, for a long list: its groups' short names down the edge, a tick and a jump for each one
 * the finger passes, the picked group alone on the page and its name in a bubble.
 */
@Composable
private fun Modifier.rail(view: RailList, insets: PaddingValues, list: Sectioned<*>, headers: Boolean, columns: Int, after: Int = 0): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val onLeft = sliderOnLeft()
    val still = rememberVisualsStill()
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val colors = MaterialTheme.colorScheme
    val fade = rememberTopFade(view.state)
    val touch = remember(view) { RailTouch() }
    var jump by remember { mutableStateOf<Job?>(null) }
    var height by remember { mutableIntStateOf(0) }

    val (top, bottom) = with(density) {
        val above = insets.calculateTopPadding().toPx()
        val below = height - insets.calculateBottomPadding().toPx()
        val roomy = above + RailTop.toPx() to below - RailBottom.toPx()
        // a phone on its side has no room to spare
        if (roomy.second - roomy.first >= 160.dp.toPx()) roomy else above + 8.dp.toPx() to maxOf(below - 8.dp.toPx(), above + 9.dp.toPx())
    }
    val withHeaders = headers && list.hasHeaders
    val stops = remember(list, top, bottom) { ListSections.stops(list.sections, with(density) { ((bottom - top) / StopPitch.toPx()).toInt() }) }
    val column = remember(stops, top, bottom) { RailColumn(stops.size, top, bottom, with(density) { 28.dp.toPx() }) }

    val marks = remember(stops, column) {
        var lastY = -Float.MAX_VALUE
        stops.mapIndexed { i, stop ->
            val mark = list.sections[stop.section].mark
            val new = stop.part == 0 && (i == 0 || mark != list.sections[stops[i - 1].section].mark)
            mark.takeIf { new && column.y(i.toFloat()) - lastY >= with(density) { MarkGap.toPx() } }?.also { lastY = column.y(i.toFloat()) }
        }
    }

    // which line of the list each item is on: with columns, several share one
    val lines = remember(list, columns, headers) { list.lines(columns, headers) }
    val lineOf = remember(lines) { IntArray(list.items.size).also { at -> lines.forEachIndexed { i, line -> line.forEach { if (it is ListRow.Item) at[it.index] = i } } } }

    // The list's own rows come last but for [after], whatever stands above them.
    fun lead() = view.total() - after - lines.size

    fun rowOf(i: Int) = stops[i].run { lead() + lineOf[item] - if (withHeaders && part == 0) 1 else 0 }

    val currentLead by rememberUpdatedState { lead() }
    val currentTop by rememberUpdatedState(top)
    val shown by remember(view) {
        derivedStateOf {
            // out of the way while the page's own header is still beside it
            val first = currentLead()
            (view.state.canScrollForward || view.state.canScrollBackward) && (view.first() >= first || (view.bounds(first, first + 1)?.first ?: Float.MAX_VALUE) <= currentTop + with(density) { 72.dp.toPx() })
        }
    }
    val alpha by animateFloatAsState(if (shown || touch.holding) 1f else 0f, if (still) snap() else tween(180), label = "rail")

    fun show(i: Int, after: Long = 0) {
        if (i !in stops.indices) return
        jump?.cancel()
        jump = scope.launch {
            delay(after)
            view.jump(rowOf(i).coerceAtLeast(0))
            fade()
        }
    }

    return this
        .onSizeChanged { height = it.height }
        .railTouch(
            touch,
            key = view,
            tapZone = ListRailClearance,
            near = 36.dp,
            far = 24.dp,
            column = { column.takeIf { stops.size > 1 && (shown || touch.holding) } },
            // lambdas, not ::show: two references to a local function count as equal, so the gesture would keep the first one
            onTap = { show(it) },
            // Each jump builds a whole page of rows. A finger moving fast would build dozens nobody sees, so the page waits for it to slow down.
            onPick = { show(it, after = SETTLE_MS) },
        )
        .drawWithContent {
            val g = touch.grab.value
            val picked = stops.getOrNull(touch.picked)
            // nothing stays lit while the picked group is still to come
            val group = if (g > 0f && picked != null) {
                val section = list.sections[picked.section]
                val from = lead() + lineOf[section.start] - if (withHeaders) 1 else 0
                view.bounds(from, lead() + lineOf[section.start + section.size - 1] + 1) ?: (0f to 0f)
            } else {
                null
            }
            if (group == null) drawContent() else drawOnly(group.first, group.second, g * RAIL_VEIL, colors.background)
            if (alpha == 0f || stops.size < 2) return@drawWithContent

            val current = if (touch.holding && picked != null) touch.picked else {
                val first = view.first()
                stops.indices.lastOrNull { rowOf(it) <= first } ?: 0
            }
            val style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium)
            // The current group's mark always shows, at its first stop, or under the finger; the marks it would touch make way.
            val currentMark = list.sections[stops[current].section].mark
            val lit = if (touch.holding) current else (current downTo 0).takeWhile { list.sections[stops[it].section].mark == currentMark }.last()
            val litY = column.y(lit.toFloat())
            val clear = if (touch.holding) 16.dp.toPx() else MarkGap.toPx()
            val crest = drawRail(column, touch, still, onLeft, 20.dp.toPx()) { i, at, near ->
                val held = i == lit && touch.holding
                val mark = if (i == lit) currentMark else marks[i]?.takeIf { abs(at.y - litY) >= clear }
                val size = 1f + 0.6f * near
                val tint = when {
                    held -> colors.onPrimary
                    i == lit -> colors.primary
                    else -> colors.onSurface.copy(alpha = 0.55f + 0.3f * g.coerceIn(0f, 1f))
                }
                val text = measurer.measure(mark ?: return@drawRail, style, maxLines = 1)
                if (held) drawCircle(colors.primary, maxOf(12.dp.toPx(), text.size.width * size / 2 + 5.dp.toPx()), at)
                scale(size, at) {
                    drawText(text, tint, Offset(at.x - text.size.width / 2f, at.y - text.size.height / 2f), alpha = tint.alpha * alpha)
                }
            }
            if (touch.holding && picked != null) {
                val name = list.sections[picked.section].name.let { if (it.length > 22) it.take(21).trimEnd() + "…" else it }
                val label = if (picked.parts > 1) "$name  ${picked.part + 1}/${picked.parts}" else name
                drawBubble(measurer, label, crest.x + (if (onLeft) 24 else -24).dp.toPx(), crest.y, onLeft, colors.primaryContainer, colors.onPrimaryContainer, 26f)
            }
        }
}
