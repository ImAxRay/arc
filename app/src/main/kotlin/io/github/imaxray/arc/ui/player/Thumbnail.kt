/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import io.github.imaxray.arc.arc.arcMarquee
import io.github.imaxray.arc.arc.MARQUEE_LOOPS
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.github.imaxray.arc.arc.MotionCover
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.arc.MusicVideoLayer
import androidx.compose.foundation.layout.asPaddingValues
import io.github.imaxray.arc.arc.WatchButton
import io.github.imaxray.arc.arc.VideoState
import io.github.imaxray.arc.arc.VideoView
import io.github.imaxray.arc.arc.rememberSongVideo
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import io.github.imaxray.arc.models.MediaMetadata
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.imaxray.arc.ui.utils.resize
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transformations
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.PlayerHorizontalPadding
import io.github.imaxray.arc.constants.ThumbnailCornerRadius
import io.github.imaxray.arc.listentogether.RoomRole
import io.github.imaxray.arc.ui.component.CastButton
import io.github.imaxray.arc.utils.rememberPreference
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.foundation.interaction.DragInteraction
import kotlinx.coroutines.launch

/**
 * Pre-calculated thumbnail dimensions to avoid repeated calculations during recomposition.
 * All values are computed once and cached.
 */
@Immutable
data class ThumbnailDimensions(
    val itemWidth: Dp,
    val containerSize: Dp,
    val thumbnailSize: Dp,
    val cornerRadius: Dp,
    val padding: Dp = PlayerHorizontalPadding,
)

/**
 * Cached media items data to prevent recalculation on every recomposition.
 */
@Immutable
data class MediaItemsData(
    val items: List<MediaItem>,
    val currentIndex: Int
)

/**
 * Calculate thumbnail dimensions once based on container size.
 * This function is marked as @Stable to indicate it produces stable results.
 * In landscape mode, uses the smaller dimension (height) to ensure square thumbnail fits.
 */
@Stable
private fun calculateThumbnailDimensions(
    containerWidth: Dp,
    containerHeight: Dp = containerWidth,
    horizontalPadding: Dp = PlayerHorizontalPadding,
    cornerRadius: Dp = ThumbnailCornerRadius,
    isLandscape: Boolean = false,
    fullBleed: Boolean = false,
): ThumbnailDimensions {
    if (fullBleed) return ThumbnailDimensions(containerWidth, containerWidth, minOf(containerWidth, containerHeight), 0.dp, padding = 0.dp)
    // In landscape, use height as the constraining dimension for a square thumbnail
    val effectiveSize = if (isLandscape) {
        minOf(containerWidth, containerHeight) - (horizontalPadding * 2)
    } else {
        containerWidth - (horizontalPadding * 2)
    }
    return ThumbnailDimensions(
        itemWidth = containerWidth,
        containerSize = containerWidth,
        thumbnailSize = effectiveSize,
        cornerRadius = cornerRadius * 2
    )
}

/**
 * Get media items for the thumbnail carousel.
 * Calculates previous, current, and next items based on shuffle mode.
 */
@Stable
private fun getMediaItems(
    player: Player,
    swipeThumbnail: Boolean
): MediaItemsData {
    val timeline = player.currentTimeline
    val currentIndex = player.currentMediaItemIndex
    val shuffleModeEnabled = player.shuffleModeEnabled
    
    val currentMediaItem = try {
        player.currentMediaItem
    } catch (e: Exception) { null }
    
    val previousMediaItem = if (swipeThumbnail && !timeline.isEmpty) {
        val previousIndex = timeline.getPreviousWindowIndex(
            currentIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled
        )
        if (previousIndex != C.INDEX_UNSET) {
            try { player.getMediaItemAt(previousIndex) } catch (e: Exception) { null }
        } else null
    } else null

    val nextMediaItem = if (swipeThumbnail && !timeline.isEmpty) {
        val nextIndex = timeline.getNextWindowIndex(
            currentIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled
        )
        if (nextIndex != C.INDEX_UNSET) {
            try { player.getMediaItemAt(nextIndex) } catch (e: Exception) { null }
        } else null
    } else null

    val items = listOfNotNull(previousMediaItem, currentMediaItem, nextMediaItem)
    val currentMediaIndex = items.indexOf(currentMediaItem)
    
    return MediaItemsData(items, currentMediaIndex)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Thumbnail(
    sliderPositionProvider: () -> Long?,
    modifier: Modifier = Modifier,
    isPlayerExpanded: () -> Boolean = { true },
    isLandscape: Boolean = false,
    isListenTogetherGuest: Boolean = false,
    fullBleed: Boolean = false,
    onCoverTap: (() -> Unit)? = null,
    swipeShift: androidx.compose.animation.core.Animatable<Float, *>? = null,
    pagerSwipe: Boolean = true,
    slide: CoverSlide? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current

    // Collect states
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val error by playerConnection.error.collectAsStateWithLifecycle()
    val queueTitle by playerConnection.queueTitle.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()

    // Preferences - computed once
    // Disable swipe for Listen Together guests
    val swipeThumbnail = !isListenTogetherGuest
    val textBackgroundColor = MaterialTheme.colorScheme.onBackground
    
    // Grid state
    val thumbnailLazyGridState = rememberLazyGridState()
    
    // Calculate media items data - memoized
    val mediaItemsData by remember(
        playerConnection.player.currentMediaItemIndex,
        playerConnection.player.shuffleModeEnabled,
        swipeThumbnail,
        mediaMetadata
    ) {
        derivedStateOf {
            getMediaItems(playerConnection.player, swipeThumbnail)
        }
    }
    
    val mediaItems = mediaItemsData.items
    val currentMediaIndex = mediaItemsData.currentIndex

    // Snap behavior - created once per grid state
    val thumbnailSnapLayoutInfoProvider = remember(thumbnailLazyGridState) {
        ThumbnailSnapLayoutInfoProvider(
            lazyGridState = thumbnailLazyGridState,
            positionInLayout = { layoutSize, itemSize ->
                (layoutSize / 2f - itemSize / 2f)
            },
            velocityThreshold = 500f
        )
    }

    // Current item tracking - derived state for efficiency
    val currentItem by remember { derivedStateOf { thumbnailLazyGridState.firstVisibleItemIndex } }

    // Handle swipe to change song. Read in a flow, not in composition, so a swipe doesn't rebuild the cover every frame.
    // Compared by song id with the player itself, so the scroll that follows a song change can't trigger another skip.
    LaunchedEffect(swipeThumbnail) {
        if (!swipeThumbnail) return@LaunchedEffect
        // only a finger can change the song here; the grid's own scroll to the new cover never does
        var dragged = false
        launch { thumbnailLazyGridState.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged = true } }
        // waits for a cover to sit exactly in place: scrolling can pause between letting go and the snap
        snapshotFlow {
            if (thumbnailLazyGridState.isScrollInProgress) null
            else thumbnailLazyGridState.layoutInfo.visibleItemsInfo.firstOrNull { it.offset.x == 0 }?.key
        }
            .collect { settledKey ->
                if (settledKey == null || !dragged) return@collect
                dragged = false
                val settledId = (settledKey as? String)?.substringBefore('#') ?: return@collect
                val player = playerConnection.player
                if (settledId == player.currentMediaItem?.mediaId) return@collect
                val timeline = player.currentTimeline
                if (timeline.isEmpty) return@collect
                val next = timeline.getNextWindowIndex(player.currentMediaItemIndex, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                val previous = timeline.getPreviousWindowIndex(player.currentMediaItemIndex, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                if (next != C.INDEX_UNSET && player.getMediaItemAt(next).mediaId == settledId) {
                    player.seekToNext()
                } else if (previous != C.INDEX_UNSET && player.getMediaItemAt(previous).mediaId == settledId) {
                    player.seekToPreviousMediaItem()
                }
            }
    }

    val gapPx = if (slide != null) with(LocalDensity.current) { CoverGap.roundToPx() } else 0
    val slideTarget = remember { mutableIntStateOf(-1) }
    val gapWater = io.github.imaxray.arc.arc.rememberWaterRipples()
    if (slide != null) {
        // Where the playing song's cover sits while the grid slides, for the glow to follow.
        LaunchedEffect(slide) {
            snapshotFlow {
                val info = thumbnailLazyGridState.layoutInfo
                slide.stride = (info.viewportSize.width + gapPx).toFloat()
                info.visibleItemsInfo.firstOrNull { it.index == slideTarget.intValue }?.offset?.x ?: 0
            }.collect {
                val delta = it - slide.offset
                if (it != 0 && kotlin.math.abs(delta) > 0.5f) gapWater.pushFlow(delta * 0.6f, 0f, energyBoost = 0.85f)
                slide.offset = it.toFloat()
            }
        }
    }

    // With the player's swipe, the grid itself follows the finger, so the next cover and the gap show while it is held.
    val followShift = if (slide != null) swipeShift else null
    // set while the grid takes a finished swipe over, so zeroing the swipe doesn't pull the grid back
    val handingOver = remember { booleanArrayOf(false) }
    if (followShift != null) {
        LaunchedEffect(followShift) {
            snapshotFlow { followShift.value }.collect { shift ->
                if (handingOver[0]) {
                    if (shift == 0f) return@collect
                    handingOver[0] = false // a new swipe during the slide takes the grid from where it is
                }
                // Placed by where the playing cover actually is, so a swipe the grid can't follow (no cover beyond the
                // last song) never leaves it out of line; that part moves the whole cover instead, as a nudge.
                val now = thumbnailLazyGridState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == slideTarget.intValue }?.offset?.x?.toFloat()
                if (now == null) {
                    slide!!.leftover = shift
                    return@collect
                }
                val used = if (now != shift) thumbnailLazyGridState.scrollBy(now - shift) else 0f
                slide!!.leftover = shift - (now - used)
            }
        }
    }
    if (slide != null) {
        SideEffect {
            fun art(i: Int) = mediaItems.getOrNull(i)?.let { it.metadata?.thumbnailUrl ?: it.mediaMetadata.artworkUri?.toString() }
            slide.previousArt = if (currentMediaIndex > 0) art(currentMediaIndex - 1) else null
            slide.nextArt = if (currentMediaIndex >= 0) art(currentMediaIndex + 1) else null
        }
    }
    val positioned = remember { booleanArrayOf(false) }

    // A sideways swipe over the player leaves the cover nudged aside. The grid takes that nudge over before it slides to
    // the new cover, so the old cover carries on from where the finger left it instead of springing back first.
    suspend fun slideTo(index: Int) {
        slideTarget.intValue = index
        if (!positioned[0]) {
            // the first cover after the player opens is just placed, so nothing slides in
            positioned[0] = true
            thumbnailLazyGridState.scrollToItem(index)
            return
        }
        if (followShift != null) {
            // the grid already shows the nudge; zeroing it without moving the grid lets the slide go on from there
            if (followShift.value != 0f) {
                handingOver[0] = true
                followShift.snapTo(0f)
                slide?.leftover = 0f
            }
            // an unhurried glide, so the new cover settles rather than snaps
            val target = thumbnailLazyGridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            if (target != null) {
                thumbnailLazyGridState.animateScrollBy(target.offset.x.toFloat(), tween(SLIDE_MS, easing = FastOutSlowInEasing))
            }
            thumbnailLazyGridState.scrollToItem(index)
            handingOver[0] = false
            return
        }
        val carry = swipeShift?.value ?: 0f
        val old = index + if (carry < 0f) -1 else 1
        val stride = thumbnailLazyGridState.layoutInfo.viewportSize.width + gapPx
        if (carry != 0f && old in mediaItems.indices && stride > gapPx) {
            // the old cover, now beside the new one, sits exactly where the nudge left it
            val at = old * stride - carry.roundToInt()
            swipeShift?.snapTo(0f)
            thumbnailLazyGridState.scrollToItem(at / stride, at % stride)
        }
        thumbnailLazyGridState.animateScrollToItem(index)
    }

    // Update position when song changes
    LaunchedEffect(mediaMetadata, canSkipPrevious, canSkipNext) {
        val index = maxOf(0, currentMediaIndex)
        if (index >= 0 && index < mediaItems.size) {
            try {
                slideTo(index)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                thumbnailLazyGridState.scrollToItem(index)
            }
        }
    }

    LaunchedEffect(playerConnection.player.currentMediaItemIndex) {
        val index = mediaItemsData.currentIndex
        if (index >= 0 && index != currentItem) {
            // Animated like a swipe, so a song that ends on its own doesn't jump to the next cover.
            slideTo(index)
        }
    }

    // Seek effect state
    var showSeekEffect by remember { mutableStateOf(false) }
    var seekDirection by remember { mutableStateOf("") }

    Box(
        modifier = modifier
            .graphicsLayer {
                // Use hardware layer for entire Thumbnail to ensure smooth 120Hz animations
                compositingStrategy = CompositingStrategy.Offscreen
            }
    ) {
        // Error view
        AnimatedVisibility(
            visible = error != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .padding(32.dp)
                .align(Alignment.Center),
        ) {
            error?.let { playbackError ->
                PlaybackError(
                    error = playbackError,
                    retry = playerConnection.player::prepare,
                )
            }
        }

        // Main thumbnail view
        AnimatedVisibility(
            visible = error == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isLandscape && !fullBleed) Modifier.statusBarsPadding() else Modifier),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (isLandscape) Arrangement.Center else Arrangement.Top
            ) {
                // Now Playing header - hide in landscape mode
                if (!isLandscape && !fullBleed) {
                    ThumbnailHeader(
                        queueTitle = queueTitle,
                        albumTitle = mediaMetadata?.album?.title,
                        textColor = textBackgroundColor
                    )
                }
                
                // Thumbnail content
                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = if (isLandscape) {
                        Modifier.weight(1f, false)
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    // Calculate dimensions once per size change, considering landscape mode
                    val dimensions = remember(maxWidth, maxHeight, isLandscape, fullBleed) {
                        calculateThumbnailDimensions(
                            containerWidth = maxWidth,
                            containerHeight = maxHeight,
                            isLandscape = isLandscape,
                            fullBleed = fullBleed,
                        )
                    }

                    // Remember the onSeek callback to prevent recomposition
                    val onSeekCallback = remember {
                        { direction: String, showEffect: Boolean ->
                            seekDirection = direction
                            showSeekEffect = showEffect
                        }
                    }
                    
                    // The gap between two sliding covers shows Home's water, stirred by the slide.
                    if (slide != null) {
                        val waterStyle by io.github.imaxray.arc.utils.rememberEnumPreference(
                            io.github.imaxray.arc.arc.ArcHomeWaterStyleKey,
                            io.github.imaxray.arc.arc.HomeWaterStyle.SWELLS,
                        )
                        // only the cover's band, so a player taller than its cover keeps its ground above and below
                        // and melting with a picture that does, or the water would end in a line behind it
                        val melt = if (mediaMetadata?.thumbnailUrl.isNullOrBlank()) Modifier.meltDown() else Modifier
                        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(dimensions.thumbnailSize).then(melt)) {
                            Box(Modifier.matchParentSize().background(Color.Black))
                            io.github.imaxray.arc.arc.HomeWaterBackdrop(ripples = gapWater, styleOverride = waterStyle, modifier = Modifier.matchParentSize())
                        }
                    }

                    // Derive scroll enabled state to prevent unnecessary recomposition
                    val isScrollEnabled by remember(swipeThumbnail, pagerSwipe) {
                        derivedStateOf { swipeThumbnail && pagerSwipe && isPlayerExpanded() }
                    }
                    
                    LazyHorizontalGrid(
                        state = thumbnailLazyGridState,
                        rows = GridCells.Fixed(1),
                        flingBehavior = rememberSnapFlingBehavior(thumbnailSnapLayoutInfoProvider),
                        userScrollEnabled = isScrollEnabled,
                        horizontalArrangement = Arrangement.spacedBy(with(LocalDensity.current) { gapPx.toDp() }),
                        modifier = if (isLandscape) {
                            Modifier.size(dimensions.thumbnailSize + (PlayerHorizontalPadding * 2))
                        } else {
                            Modifier.fillMaxSize()
                        }
                    ) {
                        // a song queued twice gets its own key for each copy, which the grid requires
                        val seen = HashMap<String, Int>()
                        val itemKeys = mediaItems.map { item ->
                            val id = item.mediaId.ifEmpty { "unknown_${item.hashCode()}" }
                            val copy = seen.merge(id, 1, Int::plus)!!
                            if (copy == 1) id else "$id#$copy"
                        }
                        items(
                            count = mediaItems.size,
                            key = { index -> itemKeys[index] }
                        ) { index ->
                            val item = mediaItems[index]
                            ThumbnailItem(
                                item = item,
                                dimensions = dimensions,
                                textBackgroundColor = textBackgroundColor,
                                layoutDirection = layoutDirection,
                                onSeek = onSeekCallback,
                                playerConnection = playerConnection,
                                context = context,
                                isLandscape = isLandscape,
                                isListenTogetherGuest = isListenTogetherGuest,
                                currentMediaId = mediaMetadata?.id,
                                currentMediaThumbnail = mediaMetadata?.thumbnailUrl,
                                currentMetadata = mediaMetadata,
                                motionActive = isPlaying && isPlayerExpanded(),
                                videoActive = isPlayerExpanded(),
                                onTap = onCoverTap,
                            )
                        }
                    }
                }
            }
        }

        // Seek effect
        LaunchedEffect(showSeekEffect) {
            if (showSeekEffect) {
                delay(1000)
                showSeekEffect = false
            }
        }

        AnimatedVisibility(
            visible = showSeekEffect,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            SeekEffectOverlay(seekDirection = seekDirection)
        }
    }
}

/**
 * Header component showing "Now Playing" and queue/album title.
 */
@Composable
private fun ThumbnailHeader(
    queueTitle: String?,
    albumTitle: String?,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsStateWithLifecycle(initialValue = RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == RoomRole.GUEST
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 48.dp)
        ) {
            // Listen Together indicator
            if (listenTogetherRoleState?.value != RoomRole.NONE) {
                Text(
                    text = if (listenTogetherRoleState?.value == RoomRole.HOST) "Hosting Listen Together" else "Listening Together",
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor
                )
            } else {
                Text(
                    text = stringResource(R.string.now_playing),
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor
                )
            }
            val playingFrom = queueTitle ?: albumTitle
            if (!playingFrom.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = playingFrom,
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    modifier = Modifier.arcMarquee(iterations = MARQUEE_LOOPS)
                )
            }
        }
    }
}

/**
 * Individual thumbnail item in the carousel.
 */
@Composable
private fun ThumbnailItem(
    item: MediaItem,
    dimensions: ThumbnailDimensions,
    textBackgroundColor: Color,
    layoutDirection: LayoutDirection,
    onSeek: (String, Boolean) -> Unit,
    playerConnection: io.github.imaxray.arc.playback.PlayerConnection,
    context: android.content.Context,
    isLandscape: Boolean = false,
    isListenTogetherGuest: Boolean = false,
    currentMediaId: String? = null,
    currentMediaThumbnail: String? = null,
    currentMetadata: MediaMetadata? = null,
    motionActive: Boolean = false,
    videoActive: Boolean = false,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val currentOnTap by rememberUpdatedState(onTap)

    Box(
        modifier = modifier
            .then(
                if (isLandscape) {
                    Modifier.size(dimensions.thumbnailSize + (PlayerHorizontalPadding * 2))
                } else {
                    Modifier
                        .width(dimensions.itemWidth)
                        .fillMaxSize()
                }
            )
            .padding(horizontal = dimensions.padding)
            .graphicsLayer {
                // Render entire thumbnail item on separate hardware layer for smooth animations
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .pointerInput(onTap != null) {
                detectTapGestures(
                    onTap = if (onTap != null) {
                        { _ ->
                            // on a playing video a tap goes to the watch view; the album opens from the cover
                            if (VideoState.view.value == VideoView.VIDEO && VideoState.current.value?.songId == item.mediaId) {
                                VideoState.watching.value = true
                            } else {
                                currentOnTap?.invoke()
                            }
                        }
                    } else null,
                    onDoubleTap = { offset ->
                        if (isListenTogetherGuest) return@detectTapGestures

                        val currentPosition = playerConnection.player.currentPosition
                        val duration = playerConnection.player.duration

                        val skipAmount = 5000

                        val isLeftSide = (layoutDirection == LayoutDirection.Ltr && offset.x < size.width / 2) ||
                                (layoutDirection == LayoutDirection.Rtl && offset.x > size.width / 2)

                        if (isLeftSide) {
                            playerConnection.player.seekTo((currentPosition - skipAmount).coerceAtLeast(0))
                            onSeek(context.getString(R.string.seek_backward_dynamic, skipAmount / 1000), true)
                        } else {
                            playerConnection.player.seekTo((currentPosition + skipAmount).coerceAtMost(duration))
                            onSeek(context.getString(R.string.seek_forward_dynamic, skipAmount / 1000), true)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(dimensions.thumbnailSize)
                .clip(RoundedCornerShape(dimensions.cornerRadius))
        ) {
            val artworkUriToUse = if (item.mediaId == currentMediaId && !currentMediaThumbnail.isNullOrBlank()) {
                currentMediaThumbnail
            } else {
                item.metadata?.thumbnailUrl ?: item.mediaMetadata.artworkUri?.toString()
            }

            ThumbnailImage(
                artworkUri = artworkUriToUse,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                // Edge to edge there's no room for letterboxing, so 16:9 video thumbnails are cropped square.
                cropArtwork = dimensions.padding == 0.dp,
                fadeEmpty = dimensions.padding == 0.dp,
            )
            if (currentMetadata != null && item.mediaId == currentMetadata.id) {
                val video = rememberSongVideo(currentMetadata)
                val view by VideoState.view
                val videoView = if (video == null) VideoView.SONG else view
                if (videoView == VideoView.SONG) {
                    MotionCover(
                        title = currentMetadata.title,
                        artist = currentMetadata.artists.firstOrNull()?.name.orEmpty(),
                        album = currentMetadata.album?.title,
                        active = motionActive,
                    )
                }
                val watching by VideoState.watching
                val bareTop = dimensions.padding == 0.dp
                if (video != null && videoView == VideoView.VIDEO) {
                    // under the player's top row of buttons, so neither covers the other
                    val top = if (bareTop) WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 64.dp else 0.dp
                    MusicVideoLayer(video.videoId, video::time, crop = false, active = videoActive && !watching, top = top, report = bareTop) {
                        WatchButton(Modifier.align(Alignment.BottomEnd).padding(8.dp))
                    }
                }
            }
            
            // Cast button at top-right corner of thumbnail
            CastButton(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                tintColor = textBackgroundColor
            )
        }
    }
}

/** How a cover-less song's ground melts into the player below it: solid at the top, gone at the bottom edge. */
private val EmptyFade = listOf(0f to 1f, 0.4f to 1f, 0.62f to 0.72f, 0.82f to 0.3f, 1f to 0f)

private fun Modifier.meltDown() =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(*EmptyFade.map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray()), blendMode = BlendMode.DstIn)
        }

/**
 * Actual thumbnail image with caching and hardware layer rendering.
 */
@Composable
private fun ThumbnailImage(
    artworkUri: String?,
    title: String = "",
    artist: String = "",
    cropArtwork: Boolean,
    fadeEmpty: Boolean = false,
    modifier: Modifier = Modifier
) {
    var loaded by remember(artworkUri) { mutableStateOf(false) }
    var failed by remember(artworkUri) { mutableStateOf(false) }
    // the last cover shown here stays up while a new address for this song loads
    var lastCover by remember { mutableStateOf<coil3.memory.MemoryCache.Key?>(null) }
    val placeholder = io.github.imaxray.arc.arc.ArcPalette.Ink
    val panelOnLeft by rememberPreference(io.github.imaxray.arc.arc.ArcPanelLeftKey, false)
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                // Edge to edge, a song without a cover would end in a hard line against the player's ground; it melts into it instead.
                if (fadeEmpty && !loaded) {
                    Modifier.background(Brush.verticalGradient(*EmptyFade.map { (at, alpha) -> at to placeholder.copy(alpha = alpha) }.toTypedArray()))
                } else {
                    Modifier.background(placeholder)
                }
            )
    ) {
        if (artworkUri.isNullOrBlank() || failed) {
            io.github.imaxray.arc.arc.SymbolGrid(
                title = title,
                artist = artist,
                // the letters lean away from the controls, so they never sit under the title
                mirror = panelOnLeft,
                modifier = if (fadeEmpty) Modifier.meltDown() else Modifier,
            )
        }
        val context = LocalContext.current
        val data = artworkUri?.resize(1080, 1080)
        val request =
            remember(context, data, lastCover) {
                ImageRequest.Builder(context)
                    .data(data)
                    .size(1080, 1080)
                    .placeholderMemoryCacheKey(lastCover)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .networkCachePolicy(CachePolicy.ENABLED)
                    .build()
            }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = if (cropArtwork) ContentScale.Crop else ContentScale.Fit,
            onError = { failed = true },
            onSuccess = {
                loaded = true
                lastCover = it.result.memoryCacheKey
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Seek effect overlay showing seek direction.
 */
@Composable
private fun SeekEffectOverlay(
    seekDirection: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = seekDirection,
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .padding(8.dp)
    )
}

private const val SLIDE_MS = 520

/** Dark space between two covers sliding past each other: two arc lines wide, so their edges never touch. */
private val CoverGap = 28.dp

/** Where the playing song's cover sits in the sliding grid (0 at rest) and how far apart covers are, for the glow. */
class CoverSlide {
    var offset by mutableFloatStateOf(0f)
    var stride = 0f
    /** The part of a held swipe the grid couldn't follow, which moves the whole cover instead. */
    var leftover by mutableFloatStateOf(0f)
    /** The neighbours' artwork, so the glow can show theirs beside the cover while a swipe is held. */
    var previousArt by androidx.compose.runtime.mutableStateOf<String?>(null)
    var nextArt by androidx.compose.runtime.mutableStateOf<String?>(null)
}
