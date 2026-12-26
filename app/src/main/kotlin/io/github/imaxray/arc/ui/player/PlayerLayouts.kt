/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.player

import io.github.imaxray.arc.arc.ScaledForTablets
import io.github.imaxray.arc.arc.RunEdge
import io.github.imaxray.arc.arc.PlaySize
import io.github.imaxray.arc.arc.PlayHoldState
import io.github.imaxray.arc.arc.PlayButton
import io.github.imaxray.arc.arc.LocalLyricsEdge
import io.github.imaxray.arc.arc.FloatingIcon
import io.github.imaxray.arc.arc.CapsuleButton
import io.github.imaxray.arc.R
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.annotation.DrawableRes
import io.github.imaxray.arc.arc.playerDockWidth
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import io.github.imaxray.arc.arc.dissolveIntoPage
import io.github.imaxray.arc.arc.HomeWaterStyle
import io.github.imaxray.arc.arc.RunWater
import io.github.imaxray.arc.arc.rememberVisualsStill
import io.github.imaxray.arc.arc.LocalDockWater
import io.github.imaxray.arc.arc.WaterRipples
import io.github.imaxray.arc.arc.rememberFoldMix
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import io.github.imaxray.arc.arc.rememberOutputIcon
import io.github.imaxray.arc.arc.showOutputSwitcher
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.arc.CornerExtras
import io.github.imaxray.arc.arc.CoverCorner
import io.github.imaxray.arc.arc.CoverGlow
import io.github.imaxray.arc.arc.meltIntoGlow
import io.github.imaxray.arc.arc.rememberNeighbourArt
import io.github.imaxray.arc.arc.widthWithoutPlay
import io.github.imaxray.arc.arc.StatusLine
import io.github.imaxray.arc.arc.rememberCoverArt
import io.github.imaxray.arc.arc.playerExtras
import io.github.imaxray.arc.arc.animatedPanelSide
import io.github.imaxray.arc.arc.CapsuleSize
import io.github.imaxray.arc.arc.vinyl.VinylPlayer
import io.github.imaxray.arc.extensions.togglePlayPause
import io.github.imaxray.arc.extensions.toggleRepeatMode
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.ui.component.BottomSheetState
import io.github.imaxray.arc.ui.component.Lyrics

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.unit.Dp

/** The turntable layout, with the same bottom buttons as the cover layout. */
@Composable
internal fun AnimatedVisibilityScope.VinylLayout(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    isPlaying: Boolean,
    isCasting: Boolean,
    isListenTogetherGuest: Boolean,
    showInlineLyrics: Boolean,
    navBottomInset: Dp,
    contentColor: Color,
    liked: State<Boolean>,
    repeatMode: Int,
    turntable: Boolean,
    recordAlone: Boolean,
    panelOnLeft: Boolean,
    sideBySide: Boolean,
    onPrevious: () -> Unit,
    onHoldLabel: () -> Unit,
    onToggleLyrics: () -> Unit,
    openLyricsMenuByHold: () -> Unit,
    openPlayerMenu: () -> Unit,
    onArtist: (String) -> Unit,
    onAlbum: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val reversePosState = playerConnection.reverseLoopPositionMs.collectAsStateWithLifecycle()
    VinylPlayer(
        mediaMetadata = mediaMetadata.value,
        isPlaying = isPlaying,
        canControl = !isListenTogetherGuest,
        scratchPlayer = playerConnection.player.takeUnless { isCasting },
        showLyrics = showInlineLyrics,
        bottomInset = navBottomInset + CapsuleSize + 24.dp,
        positionProvider = { reversePosState.value ?: progress.effectivePosition },
        durationProvider = { progress.duration },
        contentColor = contentColor,
        onTogglePlay = playerConnection::togglePlayPause,
        onPrevious = onPrevious,
        onNext = playerConnection::seekToNext,
        onBeforeScratch = {
            if (playerConnection.service.abLoops.isReverseLoopRunning() || playerConnection.abLoop.value != null) {
                playerConnection.clearAbLoop(resumePlayer = false)
            }
        },
        liked = liked.value,
        onToggleLike = playerConnection::toggleLike,
        turntable = turntable,
        recordAlone = recordAlone,
        leftHanded = animatedPanelSide(panelOnLeft),
        sideBySide = sideBySide,
        onHoldLabel = onHoldLabel,
        bottomBar = {
            val shuffled by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()
            // Same buttons at the same spots as the normal player, so switching layouts moves nothing.
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = navBottomInset),
            ) {
                CornerExtras(
                    extras =
                        playerExtras(
                            shuffled = shuffled,
                            repeatMode = repeatMode,
                            lyricsOpen = showInlineLyrics,
                            canControl = !isListenTogetherGuest,
                            onShuffle = { playerConnection.player.shuffleModeEnabled = !shuffled },
                            onRepeat = { playerConnection.player.toggleRepeatMode() },
                            onLyrics = onToggleLyrics,
                            onLyricsMenu = openLyricsMenuByHold,
                            onMenu = openPlayerMenu,
                            outputIcon = rememberOutputIcon(),
                            onOutput = { showOutputSwitcher(context) },
                        ),
                    side = if (sideBySide) 0f else animatedPanelSide(panelOnLeft),
                    width = if (sideBySide) widthWithoutPlay(maxWidth) else maxWidth,
                    content = Color.White,
                )
            }
        },
        onOpenArtist = onArtist,
        onOpenAlbum = onAlbum,
        onSeek = progress::seekTo,
        lyrics = {
            InlineLyricsView(
                mediaMetadata = mediaMetadata.value,
                showLyrics = true,
                sliderPositionProvider = { progress.sliderPosition },
            )
        },
        modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
    )
}

/** The cover (or the lyrics in its place) with the space the arc layer draws its controls into. */
@Composable
internal fun CoverLayout(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    state: BottomSheetState,
    showInlineLyrics: Boolean,
    coverSquare: Boolean,
    short: Boolean,
    bareCover: Boolean,
    isListenTogetherGuest: Boolean,
    coverBottom: MutableFloatState,
    coverSwipeShift: Animatable<Float, AnimationVector1D>,
    coverSwipe: androidx.compose.runtime.State<Modifier>,
    coverSlide: CoverSlide,
    bottomInset: Dp,
    onCoverTap: () -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val hasSong by remember { derivedStateOf { mediaMetadata.value != null } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .padding(bottom = bottomInset)
                .animateContentSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                (if (coverSquare) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.weight(1f).then(if (short) Modifier.clipToBounds() else Modifier))
                    .onGloballyPositioned { coverBottom.floatValue = it.boundsInParent().bottom }
                    // the cover grid follows the swipe itself; lyrics have no neighbours, so they move as one
                    .graphicsLayer { translationX = if (showInlineLyrics || coverSwipe.value === Modifier) coverSwipeShift.value else coverSlide.leftover },
        ) {
            if (bareCover) CoverPeeks(coverSwipeShift) { mediaMetadata.value?.id }
            // A split-screen window has no room for the whole square, so the cover fills the width and loses its lower part.
            val cropped = short && !showInlineLyrics
            Box(if (cropped) Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).aspectRatio(1f) else Modifier) {
                CoverOrLyrics(mediaMetadata, progress, state, showInlineLyrics, isListenTogetherGuest, coverSwipeShift, coverSwipe, coverSlide, onCoverTap, belowTopRow = short)
            }
        }

        if (hasSong) controls()

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * A window about as wide as it is tall, or wider: the cover on one half, the names, line and buttons along the other one's
 * edge. With the lyrics open the cover moves over to the controls, so that half is the docked player and the other one is
 * all lyrics. The covered half breaks up into the other in dots, further the flatter a foldable lies; bent like a book,
 * each half keeps to itself.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SideBySideLayout(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    state: BottomSheetState,
    showInlineLyrics: Boolean,
    isListenTogetherGuest: Boolean,
    isPlaying: Boolean,
    panelOnLeft: Boolean,
    sideFade: () -> Float,
    ground: GroundColors,
    coverSwipeShift: Animatable<Float, AnimationVector1D>,
    coverSwipe: androidx.compose.runtime.State<Modifier>,
    coverSlide: CoverSlide,
    onCoverTap: () -> Unit,
    /** Lyrics are read from as far away as the rest of a tablet's player, the panel is held in a hand. */
    lyricsScale: Float,
    controls: @Composable (top: Dp) -> Unit,
) {
    val mix = rememberFoldMix(active = state.isExpanded)
    val density = LocalDensity.current
    val windowMiddle = LocalWindowInfo.current.containerSize.height * 0.4f
    val ownWater = remember { WaterRipples(shared = true) }
    val water = LocalDockWater.current ?: ownWater
    val still = rememberVisualsStill()
    RunEdge(water.edge, playing = isPlaying, shown = state.isExpanded && !still)
    if (!still) {
        RunWater(water, HomeWaterStyle.SWELLS, covered = !state.isExpanded)
        // folding and swiping stir the dots like scrolling does
        var lastMix by remember { mutableFloatStateOf(mix) }
        LaunchedEffect(mix) {
            water.pushFlow((mix - lastMix) * 400f, 0f)
            lastMix = mix
        }
        LaunchedEffect(water) {
            var last = 0f
            val reach = with(density) { SwipeLean.toPx() }
            snapshotFlow { coverSwipeShift.value }.collect {
                if (state.isExpanded) water.edge.leanTo(it / reach)
                water.pushFlow((it - last) * 0.5f, 0f)
                last = it
            }
        }
        val songId = mediaMetadata.value?.id
        var lastSong by remember { mutableStateOf(songId) }
        LaunchedEffect(songId) {
            if (songId != lastSong && state.isExpanded) water.edge.wave(windowMiddle, SONG_WAVE)
            lastSong = songId
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = sideFade() }.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))) {
        // about square, like an open foldable, the two halves are its two pages, so the cover keeps to one
        // on a tablet the panel is exactly the docked player, so opening the full one leaves it where it was
        val dock = playerDockWidth(maxWidth, maxHeight)
        val coverRoom =
            when {
                dock > 0.dp -> maxWidth - dock
                maxWidth < maxHeight * 1.2f -> maxWidth * 0.5f
                else -> minOf(maxHeight, maxOf(maxWidth * 0.5f, maxWidth - ControlsWidth))
            }
        val coverSide = minOf(coverRoom, maxHeight)
        val panelWidth = maxWidth - coverRoom
        val statusBar = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
        // too short for a cover above the controls, so there it lies behind them
        val behind = maxHeight < 560.dp
        val panelSeam = DockSeam * mix
        val panelCover = if (behind) minOf(panelWidth, maxHeight) else minOf(panelWidth - panelSeam, maxHeight * 0.48f)
        val reach = minOf(panelWidth * 0.5f, MixReach) * mix
        val art = rememberCoverArt(mediaMetadata.value?.thumbnailUrl, upcoming = coverSlide.nextArt, titleOnLeft = panelOnLeft)
        val previousArt = rememberNeighbourArt(coverSlide.previousArt, panelOnLeft)
        val nextArt = rememberNeighbourArt(coverSlide.nextArt, panelOnLeft)

        /** The cover in a top corner with its glow filling [width], whose last [seam] is dots. [veil] is where controls start on top of it. */
        @Composable
        fun CornerCover(side: Dp, width: Dp, seam: Dp, onRight: Boolean, shown: Boolean, veil: Dp?) {
            val density = LocalDensity.current
            val sidePx = with(density) { side.toPx() }
            val corner = remember(sidePx, onRight) { CoverCorner(sidePx, onRight) }
            val below = side < maxHeight
            val alpha = animateFloatAsState(if (shown) 1f else 0f, tween(LYRICS_FADE_MS), label = "cornerCover")
            val visible by remember { derivedStateOf { alpha.value > 0f } }
            if (!visible) return
            Box(
                Modifier
                    .align(if (onRight) Alignment.TopEnd else Alignment.TopStart)
                    .width(width)
                    .fillMaxHeight()
                    .graphicsLayer { this.alpha = alpha.value }
                    .clipToBounds()
                    .dissolveIntoPage(water, onLeft = !onRight, seam = seam),
            ) {
                CoverGlow(
                    art = art,
                    coverBottom = { sidePx },
                    pivot = Offset.Zero,
                    cutRadius = { 0f },
                    alpha = { 1f },
                    shift = { coverSwipeShift.value },
                    slide = { if (coverSwipeShift.value != 0f) 0f else coverSlide.offset },
                    slideStride = { coverSlide.stride },
                    beside = { if (it > 0) nextArt else previousArt },
                    corner = corner,
                )
                Box(
                    Modifier
                        .align(if (onRight) Alignment.TopEnd else Alignment.TopStart)
                        .size(side)
                        .meltIntoGlow(corner, below = below, sideways = mix)
                        .graphicsLayer { translationX = if (coverSwipe.value === Modifier) coverSwipeShift.value else coverSlide.leftover },
                ) {
                    CoverPeeks(coverSwipeShift) { mediaMetadata.value?.id }
                    PlayerCover(progress, state, isListenTogetherGuest, coverSwipeShift, coverSwipe, coverSlide, onCoverTap)
                }
                if (veil != null) {
                    Box(Modifier.fillMaxSize().coverVeil({ ground.near.value }, with(density) { veil.toPx() }))
                } else if (seam >= 1.dp) {
                    val fold = with(density) { (if (onRight) seam else width - seam).toPx() }
                    val inwards = with(density) { 56.dp.toPx() } * if (onRight) -1f else 1f
                    Box(Modifier.fillMaxSize().coverVeilBeside({ ground.near.value }, fold, fold + inwards))
                }
            }
        }
        CornerCover(coverSide, coverRoom + reach, reach + coverRoom - coverSide, onRight = panelOnLeft, shown = !showInlineLyrics, veil = null)
        CornerCover(panelCover, panelWidth, panelSeam, onRight = !panelOnLeft, shown = showInlineLyrics, veil = if (behind) 0.dp else panelCover)
        AnimatedVisibility(
            visible = showInlineLyrics,
            enter = fadeIn(tween(LYRICS_FADE_MS)),
            exit = fadeOut(tween(LYRICS_FADE_MS)),
            modifier =
                Modifier
                    .align(if (panelOnLeft) Alignment.TopEnd else Alignment.TopStart)
                    .width(coverRoom)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
                    .padding(top = 48.dp),
        ) {
            ScaledForTablets(lyricsScale) {
                CompositionLocalProvider(LocalLyricsEdge provides water.edge.takeUnless { still }) {
                    InlineLyricsView(mediaMetadata = mediaMetadata.value, showLyrics = true, sliderPositionProvider = { progress.sliderPosition })
                }
            }
        }
        // under the small cover whether it shows or not, so opening the lyrics or the docked player moves no control
        val top = if (behind) statusBar + 14.dp else panelCover
        Box(Modifier.align(if (panelOnLeft) Alignment.CenterStart else Alignment.CenterEnd).width(panelWidth).fillMaxHeight().clipToBounds()) { controls(top) }
        val coverOnLeft = panelOnLeft == showInlineLyrics
        StatusLine(dark = coverOnLeft && art?.statusBright == true)
    }
}

/** Lyrics in a split screen or on a flip phone's outer screen: just play and the way back to the cover, one in each corner. */
@Composable
internal fun TinyLyricsControls(
    @DrawableRes mainIcon: Int,
    onMain: () -> Unit,
    playHold: PlayHoldState,
    accent: () -> Color,
    onAccent: () -> Color,
    content: Color,
    playOnLeft: Boolean,
    onLyrics: () -> Unit,
    onLyricsMenu: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(TinyLyricsRow).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val play = @Composable { PlayButton(mainIcon, onMain, playHold.hold, accent, onAccent, Modifier) }
        val lyrics = @Composable { FloatingIcon(CapsuleButton(R.drawable.lyrics, onLyrics, onLongClick = onLyricsMenu, active = true), content, Modifier, toggle = true, touchWidth = PlaySize, touchHeight = PlaySize) }
        if (playOnLeft) play() else lyrics()
        if (playOnLeft) lyrics() else play()
    }
}

internal val TinyLyricsRow = 72.dp

/** Which side the controls are shown on, and how visible they are: changing sides fades one arrangement out and the other in. */
@Composable
internal fun rememberSideFade(onLeft: Boolean, fades: Boolean): Pair<Boolean, State<Float>> {
    var shown by remember { mutableStateOf(onLeft) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(onLeft, fades) {
        if (shown != onLeft && fades) alpha.animateTo(0f, tween(SIDE_OUT_MS))
        shown = onLeft
        if (fades) alpha.animateTo(1f, tween(SIDE_IN_MS)) else alpha.snapTo(1f)
    }
    return (if (fades) shown else onLeft) to alpha.asState()
}

private const val SIDE_OUT_MS = 130
private const val SIDE_IN_MS = 240

/** How far a flat foldable's cover runs over the fold into the controls. */
private val MixReach = 200.dp

/** Enough for the names, the queue and the buttons; what is left over goes to the cover. */
private val ControlsWidth = 400.dp

@Composable
private fun CoverOrLyrics(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    state: BottomSheetState,
    showInlineLyrics: Boolean,
    isListenTogetherGuest: Boolean,
    coverSwipeShift: Animatable<Float, AnimationVector1D>,
    coverSwipe: androidx.compose.runtime.State<Modifier>,
    coverSlide: CoverSlide,
    onCoverTap: () -> Unit,
    /** Keeps the lyrics clear of the clock, for windows too short to fade them out in between. */
    belowTopRow: Boolean,
) {
    val sliderPositionProvider = remember(progress) { { progress.sliderPosition } }
    AnimatedContent(
        targetState = showInlineLyrics,
        label = "Lyrics",
        transitionSpec = { fadeIn(tween(LYRICS_FADE_MS)) togetherWith fadeOut(tween(LYRICS_FADE_MS)) },
    ) { showLyrics ->
        if (showLyrics) {
            Box(if (belowTopRow) Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)) else Modifier) {
                InlineLyricsView(
                    mediaMetadata = mediaMetadata.value,
                    showLyrics = showLyrics,
                    sliderPositionProvider = sliderPositionProvider,
                )
            }
        } else {
            PlayerCover(progress, state, isListenTogetherGuest, coverSwipeShift, coverSwipe, coverSlide, onCoverTap)
        }
    }
}

@Composable
private fun PlayerCover(
    progress: PlayerProgress,
    state: BottomSheetState,
    isListenTogetherGuest: Boolean,
    coverSwipeShift: Animatable<Float, AnimationVector1D>,
    coverSwipe: androidx.compose.runtime.State<Modifier>,
    coverSlide: CoverSlide,
    onCoverTap: () -> Unit,
) {
    val sliderPositionProvider = remember(progress) { { progress.sliderPosition } }
    val isExpandedProvider = remember(state) { { state.isExpanded } }
    Thumbnail(
        sliderPositionProvider = sliderPositionProvider,
        modifier = Modifier.nestedScroll(state.preUpPostDownNestedScrollConnection).then(coverSwipe.value),
        isPlayerExpanded = isExpandedProvider,
        isListenTogetherGuest = isListenTogetherGuest,
        fullBleed = true,
        onCoverTap = onCoverTap,
        swipeShift = coverSwipeShift,
        // the player's own swipe takes over when it is there, so the cover never pages on its own
        pagerSwipe = coverSwipe.value === Modifier,
        slide = coverSlide,
    )
}
