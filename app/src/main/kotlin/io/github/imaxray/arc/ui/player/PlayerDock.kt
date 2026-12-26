package io.github.imaxray.arc.ui.player

import io.github.imaxray.arc.arc.ArcLabels
import androidx.media3.common.C
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.snapshotFlow
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.arc.rememberVisualsStill
import io.github.imaxray.arc.arc.RunEdge
import io.github.imaxray.arc.arc.PlaySize
import io.github.imaxray.arc.arc.NextUpHeight
import io.github.imaxray.arc.arc.NextUpCard
import io.github.imaxray.arc.arc.NextUp
import io.github.imaxray.arc.arc.IconTarget
import io.github.imaxray.arc.arc.HomeWaterStyle
import io.github.imaxray.arc.arc.ArcHomeWaterStyleKey
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.ArcMotion
import io.github.imaxray.arc.arc.ArcTimeLine
import io.github.imaxray.arc.arc.ArcType
import io.github.imaxray.arc.arc.CapsuleButton
import io.github.imaxray.arc.arc.CoverCorner
import io.github.imaxray.arc.arc.CoverGlow
import io.github.imaxray.arc.arc.FloatingIcon
import io.github.imaxray.arc.arc.LetterCover
import io.github.imaxray.arc.arc.LinePaths
import io.github.imaxray.arc.arc.LocalDockWater
import io.github.imaxray.arc.arc.PlayButton
import io.github.imaxray.arc.arc.PlayHoldState
import io.github.imaxray.arc.arc.TappableLine
import io.github.imaxray.arc.arc.WaterBeyond
import io.github.imaxray.arc.arc.WaterRipples
import io.github.imaxray.arc.arc.coverGroundDither
import io.github.imaxray.arc.arc.dissolveIntoPage
import io.github.imaxray.arc.arc.dockLine
import io.github.imaxray.arc.arc.drawArcLine
import io.github.imaxray.arc.arc.likePop
import io.github.imaxray.arc.arc.meltIntoGlow
import io.github.imaxray.arc.arc.nearestPoint
import io.github.imaxray.arc.arc.playerExtras
import io.github.imaxray.arc.arc.rememberCoverArt
import io.github.imaxray.arc.arc.rememberEndDot
import io.github.imaxray.arc.arc.rememberOutputIcon
import io.github.imaxray.arc.arc.scrubSpeed
import io.github.imaxray.arc.arc.showOutputSwitcher
import io.github.imaxray.arc.arc.swipeUpOpens
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.extensions.toggleRepeatMode
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.ui.component.BottomSheetState
import io.github.imaxray.arc.utils.makeTimeString
import kotlinx.coroutines.launch
import kotlin.math.abs

internal val DockSeam = 72.dp
private val LineEdge = 30.dp
private val LineWidth = 14.dp
private val LineTouch = 62.dp

// The side panel's buttons stand on one grid: a column beside the line and a row along the bottom, sharing the button in the corner.
private val GridStep = 60.dp
private val GridEdge = 92.dp
private val GridBottom = 40.dp
/** Text starts where the dotted edge ends, however far the edge moves. */
private val PageEdge = DockSeam

/**
 * The player as one half of a wide window, next to whatever is being browsed. The hand on this side plays, the other one
 * looks for music, so there is no mini player and the tabs sit across. Tapping the cover opens the full player.
 */
@Composable
internal fun PlayerDock(
    width: Dp,
    onLeft: Boolean,
    pageColor: Color,
    sheet: BottomSheetState,
    song: State<MediaMetadata?>,
    progress: PlayerProgress,
    @DrawableRes mainIcon: Int,
    isPlaying: Boolean,
    liked: State<Boolean>,
    songRowId: State<String?>,
    repeatMode: Int,
    canControl: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    playHold: PlayHoldState,
    onMain: () -> Unit,
    onLyrics: () -> Unit,
    onLyricsMenu: () -> Unit,
    onMenu: () -> Unit,
    onAlbum: () -> Unit,
    onArtist: (String) -> Unit,
    onQueue: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val metadata = song.value ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val ownWater = remember { WaterRipples(shared = true) }
    val water = LocalDockWater.current ?: ownWater
    val ground = remember { GroundColors() }
    CoverGroundUpdates(ground, song, on = true, panelOnLeft = onLeft, pureBlack = false)
    val content = MaterialTheme.colorScheme.onBackground
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val shuffled by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()

    val waterStyle by rememberEnumPreference(ArcHomeWaterStyleKey, HomeWaterStyle.SWELLS)
    RunEdge(water.edge, playing = isPlaying, shown = !sheet.isExpanded && waterStyle != HomeWaterStyle.OFF && !rememberVisualsStill())

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (sheet.isExpanded) 0f else 1f }) {
        BoxWithConstraints(Modifier.align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd).width(width).fillMaxHeight().clipToBounds()) {
            val outer = if (onLeft) Alignment.TopStart else Alignment.TopEnd
            val side = minOf(maxWidth - DockSeam, maxHeight * 0.48f)
            val sidePx = with(density) { side.toPx() }
            val corner = remember(sidePx, onLeft) { CoverCorner(sidePx, onRight = !onLeft) }
            val art = rememberCoverArt(metadata.thumbnailUrl, upcoming = null, titleOnLeft = onLeft)
            val swipe = remember { Animatable(0f) }

            Box(Modifier.fillMaxSize().dissolveIntoPage(water, onLeft, DockSeam)) {
                Box(Modifier.fillMaxSize().coverGroundDither(enabled = true, near = { ground.near.value }, deep = { ground.deep.value }, alpha = { 1f }))
                CoverGlow(art = art, coverBottom = { sidePx }, pivot = Offset.Zero, cutRadius = { 0f }, alpha = { 1f }, shift = { swipe.value }, corner = corner)
                Box(Modifier.fillMaxSize().coverVeil({ ground.near.value }, sidePx))
                if (!water.onPage) WaterBeyond(water, Modifier.fillMaxSize())
            }
            // next to Home the water runs on through the gaps in the edge
            if (water.onPage) WaterBeyond(water, Modifier.fillMaxSize())
            DockCover(metadata, side, water, ground, swipe, canSkipPrevious && canControl, canSkipNext && canControl, sheet, Modifier.align(outer).meltIntoGlow(corner, below = true))
            // the clock and battery keep the page's colours, so the cover makes way for them
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 20.dp)
                    .background(Brush.verticalGradient(0f to pageColor.copy(alpha = 0.6f), 1f to pageColor.copy(alpha = 0f))),
            )

            SidePanel(
                onLeft = onLeft,
                top = side,
                bottomInset = inset,
                songId = metadata.id,
                progress = progress,
                isPlaying = isPlaying,
                mainIcon = mainIcon,
                onMain = onMain,
                playHold = playHold,
                previous = CapsuleButton(R.drawable.skip_previous, playerConnection::seekToPrevious, enabled = canControl && canSkipPrevious),
                next = CapsuleButton(R.drawable.skip_next, playerConnection::seekToNext, enabled = canControl && canSkipNext),
                like =
                    CapsuleButton(
                        if (liked.value) R.drawable.favorite else R.drawable.favorite_border,
                        playerConnection::toggleLike,
                        tint = if (liked.value) MaterialTheme.colorScheme.error else null,
                        iconModifier = Modifier.likePop(liked.value, metadata.id, known = songRowId.value == metadata.id, greetLiked = true),
                        tickOnPress = false,
                    ),
                extras =
                    playerExtras(
                        shuffled = shuffled,
                        repeatMode = repeatMode,
                        lyricsOpen = false,
                        canControl = canControl,
                        onShuffle = { playerConnection.player.shuffleModeEnabled = !shuffled },
                        onRepeat = { playerConnection.player.toggleRepeatMode() },
                        onLyrics = onLyrics,
                        onLyricsMenu = onLyricsMenu,
                        onMenu = onMenu,
                        outputIcon = rememberOutputIcon(),
                        onOutput = { showOutputSwitcher(context) },
                    ),
                labels =
                    ArcLabels(
                        title = metadata.title,
                        artists = metadata.artists.filter { it.name.isNotBlank() }.map { it.name to it.id },
                        onTitle = onAlbum,
                        onTitleHold = {},
                        onArtist = { name, id -> scope.launch { artistPage(database, metadata, name, id)?.let(onArtist) } },
                        onArtistHold = {},
                    ),
                accent = { ground.accent.value },
                onAccent = { ground.onAccent.value },
                deep = { ground.deep.value },
                content = content,
                canControl = canControl,
                nextUp = rememberNextUp(metadata.id, shuffled, repeatMode, on = canControl, onOpen = onQueue),
            )
        }
    }
}

/**
 * The controls for a hand on one edge of a wide window: the names under [top], the song climbing that edge with the buttons
 * beside it on one grid, and the next song level with the button that skips to it. The line is as tall as the column of
 * buttons, so a thumb reaches all of it. The docked player and the full one on a wide window share it.
 */
@Composable
internal fun SidePanel(
    onLeft: Boolean,
    top: Dp,
    bottomInset: Dp,
    songId: String,
    progress: PlayerProgress,
    isPlaying: Boolean,
    @DrawableRes mainIcon: Int,
    onMain: () -> Unit,
    playHold: PlayHoldState,
    previous: CapsuleButton,
    next: CapsuleButton,
    like: CapsuleButton,
    extras: List<CapsuleButton>,
    labels: ArcLabels,
    accent: () -> Color,
    onAccent: () -> Color,
    deep: () -> Color,
    content: Color,
    canControl: Boolean,
    nextUp: NextUp?,
    details: String? = null,
    note: String? = null,
    onNoteTap: () -> Unit = {},
    handoverLeadMs: Long = 0L,
    /** Room the names leave at the right for the buttons in the window's corner. */
    cornerRoom: Dp = 0.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rowY = maxHeight - bottomInset - GridBottom
        val outer = if (onLeft) Alignment.TopStart else Alignment.TopEnd
        // the song climbs the line, so the next one is up and the last one down
        val column = if (rowY - GridStep * 4 >= 96.dp) listOf(like, previous, null, next) else listOf(previous, null, next)
        val columnY = { slot: Int -> rowY - GridStep * (slot + 1) }
        val columnTop = columnY(column.lastIndex)
        DockLine(progress, songId, isPlaying, handoverLeadMs, onLeft, columnTop, rowY, content, accent, deep, canControl)

        val namesEnd = top + 76.dp + (if (details != null) 18.dp else 0.dp) + (if (note != null) 40.dp else 0.dp)
        val besideColumn = GridEdge + PlaySize / 2 + 12.dp
        // where the window is short, the buttons climb up beside the names
        val namesEdge = if (namesEnd > columnTop - GridStep / 2) besideColumn else LineEdge
        val scrubbing by remember { derivedStateOf { progress.sliderPosition != null } }
        Box(Modifier.offset(y = top + 6.dp).fillMaxWidth().padding(start = if (onLeft) namesEdge else PageEdge, end = if (onLeft) PageEdge else maxOf(namesEdge, cornerRoom))) {
            Column(Modifier.graphicsLayer { alpha = if (progress.sliderPosition != null) 0f else 1f }.fillMaxWidth()) {
                TappableLine(labels.title, ArcType.Title.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold), content, onTap = { labels.onTitle() }, onHold = labels.onTitleHold)
                TappableLine(
                    labels.artistText,
                    ArcType.Body.copy(fontSize = 16.sp, lineHeight = 21.sp),
                    content.copy(alpha = 0.85f),
                    onTap = { at -> labels.artistAt(at)?.let { labels.onArtist(it.first, it.second) } },
                    onHold = labels.onArtistHold,
                )
                ArcTimeLine(progress::arcPosition, { progress.duration.coerceAtLeast(0L) }, content, Modifier.padding(top = 4.dp))
                details?.let { Text(it, style = ArcType.Body.copy(fontSize = 12.sp), color = content.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                note?.let {
                    Text(it, style = ArcType.Body.copy(fontSize = 12.sp), color = content, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onNoteTap).padding(vertical = 4.dp))
                }
            }
            androidx.compose.animation.AnimatedVisibility(scrubbing, enter = fadeIn(tween(80)), exit = fadeOut(tween(160))) { ScrubTime(progress, content) }
        }

        /** Centres a [width] x [height] button on the grid: [across] from the outer edge, [y] from the top. */
        fun Modifier.onGrid(across: Dp, y: Dp, width: Dp, height: Dp) = align(outer).offset(x = (across - width / 2) * if (onLeft) 1f else -1f, y = y - height / 2)

        column.forEachIndexed { slot, button ->
            val y = columnY(slot)
            if (button == null) {
                PlayButton(mainIcon, onMain, playHold.hold, accent, onAccent, Modifier.onGrid(GridEdge, y, PlaySize, PlaySize))
            } else {
                FloatingIcon(button, content, Modifier.onGrid(GridEdge, y, IconTarget, IconTarget))
            }
        }
        val rowStep = minOf(GridStep, (maxWidth - GridEdge - PageEdge) / (extras.size - 1).coerceAtLeast(1))
        extras.asReversed().forEachIndexed { index, button ->
            FloatingIcon(button, content, Modifier.onGrid(GridEdge + rowStep * index, rowY, rowStep, IconTarget), toggle = true, touchWidth = rowStep)
        }

        // level with the button that skips to it, or the next one down that is clear of the names
        val nextSlot = column.indices.lastOrNull { columnY(it) - NextUpHeight / 2 >= namesEnd }
        if (nextUp != null && nextSlot != null) {
            val inner = PageEdge
            NextUpCard(
                nextUp,
                content,
                Modifier.offset(y = columnY(nextSlot) - NextUpHeight / 2).fillMaxWidth().padding(start = if (onLeft) besideColumn else inner, end = if (onLeft) inner else besideColumn).height(NextUpHeight),
            )
        }
    }
}

/** The song after this one for [NextUpCard]; null where there is none, or while not [on]. */
@Composable
internal fun rememberNextUp(songId: String, shuffled: Boolean, repeatMode: Int, on: Boolean, onOpen: () -> Unit): NextUp? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val queueWindows = playerConnection.queueWindows.collectAsStateWithLifecycle()
    val currentWindow = playerConnection.currentWindowIndex.collectAsStateWithLifecycle()
    // the queue list updates on its own after a song change; only a different next song changes the card
    val nextKey by remember(songId) {
        derivedStateOf {
            queueWindows.value
            currentWindow.value
            val index = playerConnection.player.nextMediaItemIndex
            index to (if (index == C.INDEX_UNSET) null else playerConnection.player.getMediaItemAt(index).mediaId)
        }
    }
    return remember(nextKey, shuffled, repeatMode, on) {
        val player = playerConnection.player
        val index = player.nextMediaItemIndex
        if (!on || index == C.INDEX_UNSET || index == player.currentMediaItemIndex) {
            null
        } else {
            val item = player.getMediaItemAt(index)
            val meta = item.mediaMetadata
            NextUp(
                item.mediaId,
                meta.title?.toString().orEmpty(),
                meta.artist?.toString().orEmpty(),
                item.metadata?.thumbnailUrl ?: meta.artworkUri?.toString(),
                onOpen = onOpen,
            ) { player.removeMediaItem(index) }
        }
    }
}

/** The same sideways, for controls next to the cover: from [from] px towards [to] px. */
internal fun Modifier.coverVeilBeside(near: () -> Color, from: Float, to: Float): Modifier =
    drawBehind {
        val color = near()
        drawRect(Brush.horizontalGradient(0f to color.copy(alpha = 0f), 1f to color.copy(alpha = 0.6f), startX = from, endX = to))
    }

/** The cover's own colour over its mirror from [from] px down, so white text reads on any cover. */
internal fun Modifier.coverVeil(near: () -> Color, from: Float): Modifier =
    drawBehind {
        val color = near()
        drawRect(
            Brush.verticalGradient(
                0f to color.copy(alpha = 0f),
                0.5f to color.copy(alpha = 0.72f),
                1f to color.copy(alpha = 0.8f),
                startY = from - 56.dp.toPx(),
                endY = from + 72.dp.toPx(),
            ),
        )
    }

@Composable
private fun DockCover(
    song: MediaMetadata,
    side: Dp,
    water: WaterRipples,
    ground: GroundColors,
    swipe: Animatable<Float, *>,
    canPrevious: Boolean,
    canNext: Boolean,
    sheet: BottomSheetState,
    modifier: Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val previousOk by rememberUpdatedState(canPrevious)
    val nextOk by rememberUpdatedState(canNext)
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var splashed by remember { mutableStateOf(song.id) }
    LaunchedEffect(water) {
        val reach = with(density) { SwipeLean.toPx() }
        snapshotFlow { swipe.value }.collect { water.edge.leanTo(it / reach) }
    }
    LaunchedEffect(song.id) {
        if (splashed == song.id) return@LaunchedEffect
        splashed = song.id
        place?.takeIf { it.isAttached }?.let { water.edge.wave(it.positionInRoot().y + it.size.height / 2f, SONG_WAVE) }
        // by now the ground has faded over to the new cover's colours
        kotlinx.coroutines.delay(GROUND_FADE_MS.toLong())
        water.splash(place, 0f, ground.accent.value)
    }
    Box(
        modifier
            .size(side)
            .onPlaced { place = it }
            .swipeUpOpens(sheet)
            .pointerInput(Unit) {
                val enough = 64.dp.toPx()
                detectHorizontalDragGestures(
                    onDragCancel = { scope.launch { swipe.animateTo(0f, ArcMotion.springy()) } },
                    onDragEnd = {
                        val forward = swipe.value < 0f
                        if (abs(swipe.value) > enough && (if (forward) nextOk else previousOk)) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (forward) playerConnection.seekToNext() else playerConnection.player.seekToPreviousMediaItem()
                        }
                        scope.launch { swipe.animateTo(0f, ArcMotion.springy()) }
                    },
                ) { change, amount ->
                    change.consume()
                    scope.launch { swipe.snapTo(swipe.value + amount * 0.6f) }
                }
            }.clickable(remember { MutableInteractionSource() }, indication = null) { sheet.expandSoft() },
    ) {
        Crossfade(song, animationSpec = tween(GROUND_FADE_MS / 2), label = "dockCover", modifier = Modifier.fillMaxSize().graphicsLayer { translationX = swipe.value }) { shown ->
            if (shown.thumbnailUrl.isNullOrBlank()) {
                LetterCover(shown.title, shown.artists.firstOrNull()?.name.orEmpty())
            } else {
                AsyncImage(model = shown.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** The line itself and the strip along it that a thumb drags. Moving away from it while dragging slows it down. */
@Composable
private fun DockLine(
    progress: PlayerProgress,
    songId: String,
    isPlaying: Boolean,
    handoverLeadMs: Long,
    onLeft: Boolean,
    top: Dp,
    bottom: Dp,
    content: Color,
    accent: () -> Color,
    deep: () -> Color,
    canControl: Boolean,
) {
    val haptics = LocalHapticFeedback.current
    val paths = remember { LinePaths() }
    val endDot = rememberEndDot(songId, { progress.arcPosition() }, progress.duration.coerceAtLeast(0L), handoverLeadMs, isPlaying)
    val fillIn = remember { Animatable(1f) }
    LaunchedEffect(songId) {
        fillIn.snapTo(0f)
        fillIn.animateTo(1f, tween(700))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val line =
            remember(w, h, top, bottom, onLeft, density) {
                with(density) { dockLine(w, h, LineEdge.toPx(), top.toPx(), bottom.toPx(), LineWidth.toPx(), onLeft) }
            }
        Canvas(Modifier.fillMaxSize()) {
            val length = progress.duration.coerceAtLeast(1L)
            val end =
                drawArcLine(
                    line, line, 0f, (progress.arcPosition().toFloat() / length).coerceIn(0f, 1f), fillIn.value,
                    SolidColor(content.copy(alpha = 0.2f)), SolidColor(accent()), LineWidth.toPx(), paths, eyeColor = deep(),
                )
            endDot.draw(this, end, accent(), ledgeLeft = end.x - 20.dp.toPx())
        }
        if (!canControl) return@BoxWithConstraints
        Box(
            Modifier
                .align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                .offset(y = top)
                .width(LineTouch)
                .height(bottom - top + 28.dp)
                .pointerInput(line) {
                    val originX = if (onLeft) 0f else w - size.width
                    val originY = top.toPx()
                    val lineX = if (onLeft) LineEdge.toPx() else w - LineEdge.toPx()
                    val travel = line.song.zipWithNext { a, b -> (b - a).getDistance() }.sum()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = 0f
                        var dragging = false
                        var lastTick = 0
                        var at = progress.arcPosition().toFloat()
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragging) {
                                        progress.seekTo(at.toLong())
                                        change.consume()
                                    } else if (!change.isConsumed) {
                                        val (index, _) = nearestPoint(line.song, change.position + Offset(originX, originY))
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        progress.seekTo((progress.duration * index.toFloat() / (line.song.size - 1)).toLong())
                                    }
                                    break
                                }
                                val dy = change.positionChange().y
                                moved += dy
                                if (!dragging && abs(moved) > viewConfiguration.touchSlop) {
                                    dragging = true
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    lastTick = (at / SCRUB_TICK_MS).toInt()
                                } else if (dragging) {
                                    val speed = scrubSpeed(abs(change.position.x + originX - lineX).toDp())
                                    dockScrubSpeed.floatValue = speed
                                    at = (at - dy / travel * progress.duration * speed).coerceIn(0f, progress.duration.toFloat())
                                    val tick = (at / SCRUB_TICK_MS).toInt()
                                    if (tick != lastTick) {
                                        lastTick = tick
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    }
                                }
                                if (dragging) {
                                    progress.sliderPosition = at.toLong()
                                    change.consume()
                                }
                            }
                        } finally {
                            progress.sliderPosition = null
                            dockScrubSpeed.floatValue = 1f
                        }
                    }
                },
        )
    }
}

/** A swipe this long leans the dotted edge as far as it goes. */
internal val SwipeLean = 110.dp

/** How hard a new song pushes the dotted edge. */
internal const val SONG_WAVE = 1f
private const val SCRUB_TICK_MS = 5_000f
private val dockScrubSpeed = mutableFloatStateOf(1f)

/** Takes the title's place while the line is dragged: where the song will go on, and how finely the finger moves it. */
@Composable
private fun ScrubTime(progress: PlayerProgress, content: Color) {
    var shown by remember { mutableStateOf("") }
    val time = progress.sliderPosition?.let { makeTimeString(it) }
    if (time != null) shown = time
    Column {
        Text(shown, style = ArcType.DisplayHero, color = content, maxLines = 1)
        val speed =
            when (dockScrubSpeed.floatValue) {
                1f -> null
                0.5f -> R.string.arc_scrub_half
                0.25f -> R.string.arc_scrub_quarter
                else -> R.string.arc_scrub_fine
            }
        Text(speed?.let { stringResource(it).uppercase() }.orEmpty(), style = ArcType.CapsLabel, color = content.copy(alpha = 0.7f))
    }
}
