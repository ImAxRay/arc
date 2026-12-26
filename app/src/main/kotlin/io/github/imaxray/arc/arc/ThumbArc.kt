package io.github.imaxray.arc.arc

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.systemGestures
import io.github.imaxray.arc.ui.player.LYRICS_FADE_MS
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.animateFloatAsState
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.SweepGradient
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as lerpOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.intPreferencesKey
import io.github.imaxray.arc.utils.makeTimeString
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.withTimeoutOrNull

/** Which layout the normal player uses: 0 the thumb arc, 1 the small corner arc. Holding play switches them. */
val ArcPlayerLayoutKey = intPreferencesKey("arcPlayerLayout")

/**
 * The curve a thumb sweeps without effort: a circle around the base of the thumb, which sits off the
 * side of the screen. Angles are in radians from the bottom of the sweep, growing upwards. Right-handed,
 * the pivot is right of the screen and the curve rises to the right; left-handed it's mirrored.
 */
class ThumbArc(val pivot: Offset, val radius: Float, private val mirrored: Boolean) {
    private val sideways = if (mirrored) 1f else -1f

    fun point(angle: Float, radius: Float = this.radius) =
        Offset(pivot.x + sideways * radius * cos(angle), pivot.y - radius * sin(angle))

    fun angleOf(position: Offset): Float = atan2(pivot.y - position.y, sideways * (position.x - pivot.x))

    fun distanceTo(position: Offset): Float = hypot(position.x - pivot.x, position.y - pivot.y)

    /** The angle at which a circle of [radius] reaches [x], or null if it never does. */
    fun angleAtX(x: Float, radius: Float = this.radius): Float? {
        val reach = sideways * (x - pivot.x) / radius
        return if (reach in -1f..1f) acos(reach) else null
    }

    companion object {
        // A right thumb's natural sweep, as fractions of the player's width.
        const val PIVOT_X = 1.63f
        const val RADIUS = 1.1f

        /** [reach] is the phone's width the sweep was drawn for; on anything wider the arc keeps that size in its corner. */
        fun default(width: Float, bottomRowY: Float, mirrored: Boolean, reach: Float = width): ThumbArc {
            val beside = reach * (PIVOT_X - 1f)
            return ThumbArc(Offset(if (mirrored) -beside else width + beside, bottomRowY), reach * RADIUS, mirrored)
        }
    }
}

private val ButtonStep = 66.dp
private val MaxReach = 440.dp
private val TrackOutset = 60.dp
private val TrackGrab = 32.dp
private val TrackWidth = 14.dp
private val EdgeMargin = 22.dp
private val TrackLift = 46.dp
private val CornerInset = 12.dp
private val SwipeDistance = 64.dp
private val DarkInk = Color(0xFF15110F)

private class Shade(val rest: Brush, val fill: (Color) -> Brush, val text: android.graphics.Shader, val darkUntil: Float)
private const val FILL_IN_MS = 650
private const val DOUBLE_TAP_MS = 250L
private const val SWITCH_HOLD_MS = 700L

/**
 * The normal player's controls laid along the thumb's arc: previous, play and next with share and
 * like either side, a curved progress line just outside the arc, and the quieter buttons continuing
 * from the arc's foot along the bottom. [toCorner] slides every button into the compact corner
 * layout used with lyrics, and the progress line, which runs edge to edge, bends into that shape
 * too, with the title in the corner it leaves.
 */
@Composable
fun ThumbArcControls(
    mainIcon: Int,
    onMain: () -> Unit,
    hold: PlayHoldState,
    previous: CapsuleButton,
    next: CapsuleButton,
    share: CapsuleButton,
    like: CapsuleButton,
    extras: List<CapsuleButton>,
    leftHanded: Boolean,
    toCorner: () -> Float,
    bottomInset: Dp,
    content: Color,
    mainFill: () -> Color,
    mainTint: () -> Color,
    endDot: EndDot,
    labels: ArcLabels,
    nextUp: NextUp?,
    audioDetails: String? = null,
    /** Add-on note: a pill under the cover that stays for the song; a tap hides it. */
    note: String? = null,
    onNoteTap: () -> Unit = {},
    glowArtwork: String?,
    coverShown: Boolean = glowArtwork != null,
    cornerArc: Boolean,
    ground: () -> Color,
    groundNear: () -> Color = ground,
    topLimit: () -> Float,
    labelTop: Float = 0f,
    swipeShift: Animatable<Float, AnimationVector1D>,
    positionMs: () -> Long,
    durationMs: () -> Long,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    abLoop: LoopSection? = null,
    reversePositionMs: () -> Long? = { null },
    bagOpen: Boolean = false,
    onDismissBag: () -> Unit = {},
    onDropLoopDot: (LoopDot, Long, Boolean) -> Unit = { _, _, _ -> },
    onNudgeLoopDot: (LoopDot, Long) -> Unit = { _, _ -> },
    onToggleBeatSnap: () -> Unit = {},
    onClearLoop: () -> Unit = {},
    loopGestures: Boolean = false,
    /** A hold on the empty space under the cover, away from the line and buttons; gets where it was held. */
    onSwitchSide: ((Offset) -> Unit)? = null,
    /** Gets the swipe for the cover, so a sideways swipe on it moves the whole player like one below it. */
    coverSwipe: MutableState<Modifier>? = null,
    coverSlide: io.github.imaxray.arc.ui.player.CoverSlide? = null,
    modifier: Modifier = Modifier,
) {
    val swipeFromButtons = rememberSongSwitch(coverSwipe, swipeShift, previous, next)
    var rootTop by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { rootTop = it.positionInRoot().y }) {
        val density = LocalDensity.current
        val haptics = LocalHapticFeedback.current
        val view = LocalView.current
        val visualsStill = rememberVisualsStill()
        val width = constraints.maxWidth.toFloat()
        val px = { dp: Dp -> with(density) { dp.toPx() } }
        // on a flip phone's outer screen the card would hide most of the cover
        val roomForNextUp = maxHeight >= 400.dp
        val bottomRowY = constraints.maxHeight - px(bottomInset) - px(PlaySize) / 2 - px(4.dp)
        val arc = ThumbArc.default(width, bottomRowY, leftHanded, reach = minOf(width, px(MaxReach), constraints.maxHeight * 0.58f))
        val step = px(ButtonStep) / arc.radius
        val playAngle = (24.0 * PI / 180).toFloat()

        val trackRadius = arc.radius + px(TrackOutset)
        // Starts above the bottom row, so it clears the buttons there.
        val startAngle = asin((px(TrackLift) / trackRadius).coerceIn(0f, 1f))
        val edgeX = if (leftHanded) px(EdgeMargin) else width - px(EdgeMargin)
        val edgeAngle = arc.angleAtX(edgeX, trackRadius) ?: (PI / 3).toFloat()
        val topLimitNow by rememberUpdatedState(topLimit)
        val endAngle = edgeAngle
        val currentPosition by rememberUpdatedState(positionMs)
        val currentReversePosition by rememberUpdatedState(reversePositionMs)
        val currentDuration by rememberUpdatedState(durationMs)
        val currentScrub by rememberUpdatedState(onScrub)
        val currentSeek by rememberUpdatedState(onSeek)
        val currentLoop by rememberUpdatedState(abLoop)
        val currentDropLoopDot by rememberUpdatedState(onDropLoopDot)
        var draggingDot by remember { mutableStateOf<LoopDot?>(null) }
        var draggingDotMs by remember { mutableLongStateOf(0L) }
        var selectedBagDot by remember { mutableStateOf(LoopDot.A) }
        var holdChargeFraction by remember { mutableFloatStateOf(0f) }
        var holdChargeTargetMs by remember { mutableLongStateOf(-1L) }
        val dotAPop = remember { Animatable(1f) }
        val dotBPop = remember { Animatable(1f) }
        val dotADragScale = animateFloatAsState(if (draggingDot == LoopDot.A) 1.36f else 1f, ArcMotion.bouncy(), label = "dotADrag")
        val dotBDragScale = animateFloatAsState(if (draggingDot == LoopDot.B) 1.36f else 1f, ArcMotion.bouncy(), label = "dotBDrag")
        val loopPulsePhase = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(abLoop?.pointAMs) {
            if (abLoop?.pointAMs != null) {
                if (visualsStill) dotAPop.snapTo(1f) else {
                    dotAPop.snapTo(0.25f)
                    dotAPop.animateTo(1f, ArcMotion.bouncy())
                }
            }
        }
        LaunchedEffect(abLoop?.pointBMs) {
            if (abLoop?.pointBMs != null) {
                if (visualsStill) dotBPop.snapTo(1f) else {
                    dotBPop.snapTo(0.25f)
                    dotBPop.animateTo(1f, ArcMotion.bouncy())
                }
            }
        }
        LaunchedEffect(abLoop != null, visualsStill) {
            if (abLoop == null || visualsStill) {
                loopPulsePhase.floatValue = 0f
                return@LaunchedEffect
            }
            var last = withFrameMillis { it }
            while (true) {
                val now = withFrameMillis { it }
                val dt = ((now - last).coerceIn(0L, 100L)) / 1000f
                last = now
                loopPulsePhase.floatValue = (loopPulsePhase.floatValue + dt) % 1000f
            }
        }
        val effectiveDisplayPosition: () -> Long = {
            val lp = currentLoop
            when {
                lp?.isCapturingReverse == true -> lp.pointAMs
                else -> currentReversePosition() ?: currentPosition()
            }
        }
        // Gone by the halfway point, so the straight bar only appears once the arc has faded.
        val toCornerNow by rememberUpdatedState(toCorner)
        val trackShown: () -> Float = { (1f - toCornerNow() * 2f).coerceIn(0f, 1f) }
        val cornerShown: () -> Float = { ((toCornerNow() - 0.5f) * 2f).coerceIn(0f, 1f) }
        val trackVisible by remember { derivedStateOf { trackShown() > 0.01f } }
        val trackInteractive by remember { derivedStateOf { trackShown() > 0.5f } }
        val cornerVisible by remember { derivedStateOf { cornerShown() > 0.01f } }
        val cornerInteractive by remember { derivedStateOf { cornerShown() > 0.5f } }
        val progressAt = { position: Offset ->
            val along = ((arc.angleOf(position) - startAngle) / (endAngle - startAngle)).coerceIn(0f, 1f)
            // Left-handed, the line fills from its far end, so the song starts at the top.
            if (leftHanded) 1f - along else along
        }
        val lines = rememberCurvedLines(labels, arc, trackRadius + px(TrackWidth) / 2, width, leftHanded, content, labelTop - rootTop)
        val marqueeClock = remember { mutableLongStateOf(0L) }
        if (lines.any { it.overflows } && trackVisible) {
            val marqueeSpeed = px(MarqueeSpeed)
            LaunchedEffect(lines) {
                runMarqueeClock({ lines.filter { it.overflows }.map { it.loop } }, marqueeSpeed) { marqueeClock.longValue = it }
            }
        }

        val cornerWidth = with(density) { (width - px(CornerInset) * 2).toDp() }
        val side = if (leftHanded) 1f else 0f
        val cornerTop = bottomRowY + px(PlaySize) / 2 + px(4.dp) - px(CornerBoxHeight)
        val toScreen = { offset: DpOffset -> Offset(px(CornerInset) + px(offset.x), cornerTop + px(offset.y)) }
        val (cornerPlay, cornerPieces) = cornerLayout(side = side, width = cornerWidth)
        val cornerExtras = extraCentres(extras.size, side = side, width = cornerWidth)
        val cornerPlayAt = toScreen(cornerPlay)
        val corner =
            remember(width, cornerPlayAt, leftHanded, density) { lyricsLine(width, cornerPlayAt, px(TrackWidth), leftHanded, density) }
        // The line runs off the screen, except at the bottom, where it stops above the gesture bar.
        val lineBottom = constraints.maxHeight - WindowInsets.navigationBars.getBottom(density) - px(TrackWidth) / 2 - px(4.dp)
        val thumb =
            remember(width, lineBottom, arc.pivot, trackRadius, startAngle, endAngle, leftHanded) {
                thumbLine(width, lineBottom, arc, trackRadius, startAngle, endAngle, px(TrackWidth), leftHanded)
            }
        // Over a light cover's glow the line and text turn dark, and back to light where the glow has faded.
        // Lyrics drop the cover, so the glow fades but keeps the last art for when it comes back.
        val lastArtwork = remember { mutableStateOf(glowArtwork) }
        if (glowArtwork != null) lastArtwork.value = glowArtwork
        val art = rememberCoverArt(lastArtwork.value, upcoming = nextUp?.artwork, titleOnLeft = leftHanded)
        val previousGlowArt = rememberNeighbourArt(coverSlide?.previousArt, leftHanded)
        val nextGlowArt = rememberNeighbourArt(coverSlide?.nextArt, leftHanded)
        val glowShown = animateFloatAsState(if (glowArtwork != null) 1f else 0f, tween(LYRICS_FADE_MS), label = "glow")
        // the time and battery belong to the cover view, whether or not the song has art
        val statusShown = animateFloatAsState(if (coverShown) 1f else 0f, tween(LYRICS_FADE_MS), label = "status")
        val glowVisible by remember { derivedStateOf { glowShown.value > 0.01f } }
        val statusVisible by remember { derivedStateOf { statusShown.value > 0.01f } }
        val bright = glowArtwork != null && art?.titleBright == true
        val shade =
            remember(bright, width, content) {
                derivedStateOf {
                    val lim = if (bright) topLimitNow() else 0f
                    if (!bright || lim <= 0f) {
                        null
                    } else {
                        val until = lim + width * 0.45f
                        fun brush(dark: Color, light: Color) = Brush.verticalGradient(0f to dark, 0.45f to dark, 1f to light, startY = lim, endY = until)
                        Shade(
                            rest = brush(DarkInk.copy(alpha = 0.25f), content.copy(alpha = 0.2f)),
                            fill = { brush(DarkInk, it) },
                            text =
                                android.graphics.LinearGradient(
                                    0f, lim, 0f, until,
                                    intArrayOf(DarkInk.toArgb(), DarkInk.toArgb(), content.toArgb()), floatArrayOf(0f, 0.45f, 1f),
                                    android.graphics.Shader.TileMode.CLAMP,
                                ),
                            darkUntil = lim + width * 0.25f,
                        )
                    }
                }
            }
        val paths = remember { LinePaths() }
        val loopSpanPath = remember { androidx.compose.ui.graphics.Path() }
        val loopPlayedPath = remember { androidx.compose.ui.graphics.Path() }
        val fillIn = remember { Animatable(1f) }
        LaunchedEffect(endDot.songId) {
            fillIn.snapTo(0f)
            fillIn.animateTo(1f, tween(FILL_IN_MS, easing = FastOutSlowInEasing))
        }

        val currentMain by rememberUpdatedState(onMain)
        val gestures = WindowInsets.systemGestures
        val edgeLeft = gestures.getLeft(density, LayoutDirection.Ltr).toFloat().coerceAtLeast(px(24.dp))
        val edgeRight = gestures.getRight(density, LayoutDirection.Ltr).toFloat().coerceAtLeast(px(24.dp))
        val shiftScope = rememberCoroutineScope()
        val pendingTap = remember { mutableStateOf<Job?>(null) }
        val currentLike by rememberUpdatedState(like)
        // Where each small button sits, so a tap that just misses one presses it instead of pausing the song.
        val buttonTargets = remember { ArrayList<Pair<() -> Offset, CapsuleButton>>() }
        val nearMiss = px(NearMissRadius)
        val nearTaps = remember { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
        SideEffect {
            swipeFromButtons.nearButton = { at ->
                buttonTargets
                    .filter { it.second.enabled && it.second.icon != null }
                    .minByOrNull { (it.first() - at).getDistance() }
                    ?.takeIf { (it.first() - at).getDistance() <= nearMiss }
                    ?.second
                    ?.let { button ->
                        {
                            val icon = button.icon!!
                            nearTaps[icon] = (nearTaps[icon] ?: 0) + 1
                            button.onClick()
                        }
                    }
            }
            swipeFromButtons.onHold =
                onSwitchSide?.let { switchSide ->
                    { at ->
                        if (swipeFromButtons.nearButton(at) == null) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            switchSide(at)
                        }
                    }
                }
            swipeFromButtons.tapZone = edgeLeft..(width - edgeRight)
            swipeFromButtons.onTap = {
                val first = pendingTap.value
                if (first?.isActive == true) {
                    // A second tap likes the song, like a double tap on a photo. It never unlikes.
                    first.cancel()
                    pendingTap.value = null
                    if (currentLike.active) haptics.performHapticFeedback(HapticFeedbackType.Confirm) else currentLike.onClick()
                } else {
                    pendingTap.value =
                        shiftScope.launch {
                            delay(DOUBLE_TAP_MS)
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            currentMain()
                        }
                }
            }
        }

        // Both layouts keep the cover, its glow and the status line. The glow's cut-out inside the arc shrinks as the line moves to the corner.
        // The Player sheet already renders the unified screen-space coverGround backdrop (no second rect here,
        // so lyrics and lyrics<->full transitions never show a horizontal seam).
        val groundNow by rememberUpdatedState(ground)
        val groundNearNow by rememberUpdatedState(groundNear)
        val mainFillNow by rememberUpdatedState(mainFill)
        val groundBottom = constraints.maxHeight.toFloat()
        val groundBrush = remember(groundBottom) {
            derivedStateOf {
                Brush.verticalGradient(
                    0f to groundNearNow(),
                    0.42f to groundNearNow(),
                    1f to groundNow(),
                    startY = 0f,
                    endY = groundBottom,
                )
            }
        }
        val groundDither = remember { if (android.os.Build.VERSION.SDK_INT >= 33) CoverGroundDitherShader() else null }
        val shadeFill = remember(shade) { derivedStateOf { shade.value?.fill?.invoke(mainFillNow()) } }
        CoverGlow(
            art,
            coverBottom = topLimitNow,
            arc.pivot,
            cutRadius = { trackRadius * (1f - toCornerNow().coerceIn(0f, 1f)) },
            alpha = { glowShown.value },
            shift = { swipeShift.value },
            // while the finger holds the cover the glow just follows the swipe; the slide starts once the grid takes over
            slide = { if (swipeShift.value != 0f) 0f else coverSlide?.offset ?: 0f },
            slideStride = { coverSlide?.stride ?: 0f },
            beside = { if (it > 0) nextGlowArt else previousGlowArt },
            groundColor = groundNearNow,
        )
        if (statusVisible) StatusLine(dark = glowArtwork != null && art?.statusBright == true, modifier = Modifier.graphicsLayer { alpha = statusShown.value })
        val hasLimit by remember { derivedStateOf { topLimitNow() > 0f } }
        if (hasLimit) {
            // Below the cover or lyrics, a sideways swipe anywhere off the line and buttons changes the song.
            Box(
                Modifier
                    .offset { IntOffset(0, topLimitNow().roundToInt()) }
                    .layout { measurable, boxConstraints ->
                        val top = topLimitNow().roundToInt().coerceIn(0, boxConstraints.maxHeight)
                        val h = (boxConstraints.maxHeight - top).coerceAtLeast(0)
                        val placeable = measurable.measure(boxConstraints.copy(minWidth = boxConstraints.maxWidth, maxWidth = boxConstraints.maxWidth, minHeight = h, maxHeight = h))
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture { swipeSongs(awaitFirstDown(requireUnconsumed = false), swipeFromButtons, originY = topLimitNow(), background = true) }
                    },
            )
        }
        if (note != null && hasLimit && trackVisible) {
            // Top of the cover, under the clock line: the curved title reaches over the cover's lower part, and the
            // dark backing keeps it readable on any cover.
            val statusTop = WindowInsets.statusBars.getTop(density)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NoteMargin)
                    .offset { IntOffset(0, statusTop + px(28.dp).roundToInt()) },
                contentAlignment = if (leftHanded) Alignment.TopEnd else Alignment.TopStart,
            ) {
                androidx.compose.material3.Text(
                    note,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 4,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .widthIn(max = this@BoxWithConstraints.maxWidth * 0.75f)
                            .graphicsLayer { alpha = trackShown() }
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable(onClick = onNoteTap)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        val dotLabelPaint = remember {
            TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
        }
        val calloutPaint = remember {
            TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
                fontFeatureSettings = "tnum"
            }
        }
        val primaryColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
        val onPrimaryColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary
        val tertiaryColor = androidx.compose.material3.MaterialTheme.colorScheme.tertiary
        val onTertiaryColor = androidx.compose.material3.MaterialTheme.colorScheme.onTertiary
        val secondaryColor = androidx.compose.material3.MaterialTheme.colorScheme.secondary
        val onSecondaryColor = androidx.compose.material3.MaterialTheme.colorScheme.onSecondary
        val surfaceColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh
        val onSurfaceColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface

        fun pointOnSongLine(fraction: Float, morph: Float = toCornerNow().coerceIn(0f, 1f)): Offset {
            val scaled = fraction.coerceIn(0f, 1f) * (SONG_POINTS - 1)
            val lo = scaled.toInt().coerceIn(0, SONG_POINTS - 1)
            val hi = (lo + 1).coerceAtMost(SONG_POINTS - 1)
            val f = scaled - lo
            val pLo = lerpOffset(thumb.song[lo], corner.shape.song[lo], morph)
            val pHi = lerpOffset(thumb.song[hi], corner.shape.song[hi], morph)
            return lerpOffset(pLo, pHi, f)
        }

        Canvas(Modifier.fillMaxSize()) {
            val rawCorner = toCornerNow()
            val shownTrack = (1f - rawCorner * 2f).coerceIn(0f, 1f)
            // Inside the arc is plain ground, matching the player's screen-space coverGroundDither pixel-for-pixel.
            if (shownTrack > 0.01f && groundNow().alpha > 0.01f) {
                if (groundDither != null && !visualsStill && android.os.Build.VERSION.SDK_INT >= 33) {
                    groundDither.update(size.width, size.height, groundNearNow(), groundNow(), shownTrack)
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawCircle(arc.pivot.x, arc.pivot.y, trackRadius, groundDither.paint)
                    }
                } else {
                    drawCircle(groundBrush.value, trackRadius, arc.pivot, alpha = shownTrack)
                }
            }
            val duration = currentDuration().coerceAtLeast(1L)
            val activePosition = effectiveDisplayPosition()
            val progress = (activePosition.toFloat() / duration).coerceIn(0f, 1f)
            val morph = rawCorner.coerceIn(-0.2f, 1.2f)
            val currentShade = shade.value
            val end =
                drawArcLine(
                    thumb, corner.shape, morph, progress, fillIn.value,
                    currentShade?.rest ?: SolidColor(content.copy(alpha = 0.2f)), shadeFill.value ?: SolidColor(mainFill()), TrackWidth.toPx(), paths,
                    eyeColor = ground().takeIf { it != Color.Transparent } ?: ArcPalette.Ink,
                )
            val clampedMorph = rawCorner.coerceIn(0f, 1f)
            if (holdChargeFraction > 0.01f && holdChargeTargetMs >= 0L) {
                val chargePt = pointOnSongLine(holdChargeTargetMs.toFloat() / duration, clampedMorph)
                val ringR = (8.dp + 18.dp * holdChargeFraction).toPx()
                drawCircle(
                    color = primaryColor.copy(alpha = 0.28f * holdChargeFraction),
                    radius = ringR,
                    center = chargePt,
                )
                drawArc(
                    color = primaryColor.copy(alpha = 0.92f),
                    startAngle = -90f,
                    sweepAngle = 360f * holdChargeFraction,
                    useCenter = false,
                    topLeft = Offset(chargePt.x - ringR, chargePt.y - ringR),
                    size = Size(ringR * 2f, ringR * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            val loopNow = currentLoop
            val liveAMs = if (draggingDot == LoopDot.A) draggingDotMs else loopNow?.pointAMs
            val liveBMs = if (draggingDot == LoopDot.B) draggingDotMs else loopNow?.pointBMs
            if (liveAMs != null || liveBMs != null) {
                val reversed = liveAMs != null && liveBMs != null && liveBMs <= liveAMs - MIN_AB_LOOP_MS
                val segColor = if (reversed) tertiaryColor else primaryColor
                val phase = loopPulsePhase.floatValue
                if (liveAMs != null && liveBMs != null) {
                    val lowMs = minOf(liveAMs, liveBMs)
                    val highMs = maxOf(liveAMs, liveBMs)
                    fun fillSubPath(out: androidx.compose.ui.graphics.Path, fromMs: Long, toMs: Long): Boolean {
                        val aF = (minOf(fromMs, toMs).toFloat() / duration).coerceIn(0f, 1f)
                        val bF = (maxOf(fromMs, toMs).toFloat() / duration).coerceIn(0f, 1f)
                        if (bF - aF < 0.0005f) return false
                        val pStart = pointOnSongLine(aF, clampedMorph)
                        val pEnd = pointOnSongLine(bF, clampedMorph)
                        val startIdx = (aF * (SONG_POINTS - 1)).toInt().coerceIn(0, SONG_POINTS - 1)
                        val endIdx = (bF * (SONG_POINTS - 1)).toInt().coerceIn(startIdx, SONG_POINTS - 1)
                        out.reset()
                        out.moveTo(pStart.x, pStart.y)
                        for (i in (startIdx + 1)..endIdx) {
                            val pt = lerpOffset(thumb.song[i], corner.shape.song[i], clampedMorph)
                            out.lineTo(pt.x, pt.y)
                        }
                        out.lineTo(pEnd.x, pEnd.y)
                        return true
                    }
                    // Luminous trough for the full [A, B] span so the loop bounds stand out without hiding live progress.
                    if (fillSubPath(loopSpanPath, lowMs, highMs)) {
                        drawPath(loopSpanPath, segColor.copy(alpha = 0.22f), style = Stroke(width = (TrackWidth + 6.dp).toPx(), cap = StrokeCap.Round))
                        drawPath(loopSpanPath, segColor.copy(alpha = 0.36f), style = Stroke(width = (TrackWidth + 1.5.dp).toPx(), cap = StrokeCap.Round))
                    }
                    // High-contrast played progress fill inside [A, B]: sweeps A -> pos forward, or A -> pos backward when reversed.
                    val clampedPos = activePosition.coerceIn(lowMs, highMs)
                    val fillAnchor = if (reversed) highMs else lowMs
                    if (fillSubPath(loopPlayedPath, fillAnchor, clampedPos)) {
                        drawPath(loopPlayedPath, segColor.copy(alpha = 0.96f), style = Stroke(width = (TrackWidth - 2.dp).toPx(), cap = StrokeCap.Round))
                    }
                    // Crisp live playhead bead inside the loop segment so exact playback position is always obvious.
                    if (loopNow?.isCapturingReverse != true) {
                        val headPt = pointOnSongLine(clampedPos.toFloat() / duration, clampedMorph)
                        val headGlow = 1f + 0.12f * sin(phase * 4.5f)
                        drawCircle(segColor.copy(alpha = 0.42f), 9.5.dp.toPx() * headGlow, headPt)
                        drawCircle(Color.White.copy(alpha = 0.96f), 4.8.dp.toPx(), headPt)
                        drawCircle(segColor, 2.4.dp.toPx(), headPt)
                    }
                }
                fun drawLoopMarker(dot: LoopDot, ms: Long, fillCol: Color, textCol: Color, popScale: Float, dragScale: Float) {
                    val pt = pointOnSongLine(ms.toFloat() / duration, clampedMorph)
                    val draggingThis = draggingDot == dot
                    val waitingForB = dot == LoopDot.A && liveBMs == null
                    val breathe = if (visualsStill || draggingThis) 1f else 1f + 0.055f * sin(phase * 3.1f + if (dot == LoopDot.A) 0f else 1.6f)
                    val radius = (10.dp.toPx() * popScale * dragScale * breathe).coerceAtLeast(1f)
                    // Expanding sonar ripple when A awaits B, or gentle breathing halo when looping.
                    if (!visualsStill) {
                        if (waitingForB) {
                            val wave = (phase * 0.85f) % 1f
                            drawCircle(
                                color = fillCol.copy(alpha = (1f - wave) * 0.42f),
                                radius = radius + wave * 16.dp.toPx(),
                                center = pt,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        } else if (!draggingThis) {
                            val halo = 1f + 0.14f * sin(phase * 2.6f + if (dot == LoopDot.A) 0f else 2.2f)
                            drawCircle(fillCol.copy(alpha = 0.22f), radius * 1.38f * halo, pt)
                        }
                        if (dot == LoopDot.B && reversed && !draggingThis) {
                            val spinDeg = (-phase * 110f) % 360f
                            val orbitR = radius + 4.5.dp.toPx()
                            drawArc(
                                color = tertiaryColor.copy(alpha = 0.85f),
                                startAngle = spinDeg,
                                sweepAngle = 150f,
                                useCenter = false,
                                topLeft = Offset(pt.x - orbitR, pt.y - orbitR),
                                size = Size(orbitR * 2f, orbitR * 2f),
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                    }
                    if (draggingThis) {
                        drawCircle(fillCol.copy(alpha = 0.26f), radius + 7.dp.toPx(), pt)
                    }
                    drawCircle(surfaceColor.copy(alpha = 0.95f), radius + 2.5.dp.toPx(), pt)
                    drawCircle(fillCol, radius, pt)
                    drawIntoCanvas { canvas ->
                        dotLabelPaint.textSize = (10.sp.toPx() * popScale * (0.65f + 0.35f * dragScale)).coerceAtLeast(1f)
                        dotLabelPaint.color = textCol.toArgb()
                        val dy = -(dotLabelPaint.descent() + dotLabelPaint.ascent()) / 2f
                        canvas.nativeCanvas.drawText(dot.name, pt.x, pt.y + dy, dotLabelPaint)
                    }
                    if (draggingThis) {
                        val tag = if (dot == LoopDot.B && reversed) "B ↺ · ${formatPreciseTime(ms)}" else "${dot.name} · ${formatPreciseTime(ms)}"
                        calloutPaint.textSize = 12.sp.toPx()
                        val tw = calloutPaint.measureText(tag)
                        val padX = 10.dp.toPx()
                        val pillW = tw + padX * 2
                        val pillH = 26.dp.toPx()
                        val cx = pt.x.coerceIn(pillW / 2 + 8.dp.toPx(), size.width - pillW / 2 - 8.dp.toPx())
                        val cy = (pt.y - radius - pillH / 2 - 10.dp.toPx()).coerceAtLeast(pillH / 2 + 8.dp.toPx())
                        drawRoundRect(
                            color = surfaceColor.copy(alpha = 0.96f),
                            topLeft = Offset(cx - pillW / 2, cy - pillH / 2),
                            size = Size(pillW, pillH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillH / 2, pillH / 2),
                        )
                        drawIntoCanvas { canvas ->
                            calloutPaint.color = onSurfaceColor.toArgb()
                            val dy = -(calloutPaint.descent() + calloutPaint.ascent()) / 2f
                            canvas.nativeCanvas.drawText(tag, cx, cy + dy, calloutPaint)
                        }
                    }
                }
                liveAMs?.let { drawLoopMarker(LoopDot.A, it, primaryColor, onPrimaryColor, dotAPop.value, dotADragScale.value) }
                liveBMs?.let { drawLoopMarker(LoopDot.B, it, if (reversed) tertiaryColor else secondaryColor, if (reversed) onTertiaryColor else onSecondaryColor, dotBPop.value, dotBDragScale.value) }
            }
            val ledge = if (leftHanded) end.x else end.x - 40.dp.toPx()
            val dotColor = if (currentShade != null && end.y < currentShade.darkUntil && rawCorner < 0.5f) DarkInk else mainFill()
            endDot.draw(this, end, dotColor, ledgeLeft = ledge)
            if (shownTrack > 0.01f) lines.forEach { line ->
                val text = if (line.isTime) "${makeTimeString(activePosition)} / ${makeTimeString(currentDuration())}${audioDetails?.let { "  ·  $it" }.orEmpty()}" else null
                line.draw(this, shownTrack, text, marqueeClock.longValue, currentShade?.text)
            }
        }

        if (trackInteractive) {
            // Only the band around the track takes touches, so the art and title under this layer still get theirs.
            val ends =
                listOf(arc.point(startAngle, trackRadius), arc.point(endAngle, trackRadius), arc.point((startAngle + endAngle) / 2, trackRadius)) +
                    lines.flatMap { it.corners() }
            val grab = px(TrackGrab)
            val dotHitRadius = px(28.dp)
            val fineScrubBand = px(40.dp)
            val bandLeft = ends.minOf { it.x } - grab
            val bandTop = ends.minOf { it.y } - grab
            val bandRight = ends.maxOf { it.x } + grab
            val bandBottom = ends.maxOf { it.y } + grab
            val bandOrigin = Offset(bandLeft, bandTop)
            Box(
                Modifier
                    .offset { IntOffset(bandLeft.roundToInt(), bandTop.roundToInt()) }
                    .size(with(density) { (bandRight - bandLeft).toDp() }, with(density) { (bandBottom - bandTop).toDp() })
                    .pointerInput(arc.pivot, trackRadius, startAngle, endAngle, lines) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val at = down.position + bandOrigin
                            val duration = currentDuration()
                            val loopAtDown = currentLoop
                            val grabbedDot =
                                if (duration > 0L && loopAtDown != null) {
                                    val ptA = pointOnSongLine(loopAtDown.pointAMs.toFloat() / duration, 0f)
                                    val ptB = loopAtDown.pointBMs?.let { pointOnSongLine(it.toFloat() / duration, 0f) }
                                    val dA = (at - ptA).getDistance()
                                    val dB = ptB?.let { (at - it).getDistance() } ?: Float.MAX_VALUE
                                    when {
                                        dB < dotHitRadius && dB <= dA -> LoopDot.B
                                        dA < dotHitRadius -> LoopDot.A
                                        else -> null
                                    }
                                } else {
                                    null
                                }
                            val onTrack =
                                grabbedDot != null || (
                                    abs(arc.distanceTo(at) - trackRadius) < px(TrackGrab) &&
                                        arc.angleOf(at) in startAngle - 0.05f..endAngle + 0.05f
                                    )
                            if (!onTrack) {
                                val hit = lines.firstNotNullOfOrNull { line -> line.hit(at)?.let { line to it } }
                                if (hit == null) {
                                    swipeSongs(down, swipeFromButtons, originX = bandLeft)
                                    return@awaitEachGesture
                                }
                                down.consume()
                                var timedOut = true
                                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation().also { timedOut = false } }
                                if (timedOut) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hit.first.onHold()
                                } else if (up != null) {
                                    hit.first.onTap(hit.second)
                                }
                                return@awaitEachGesture
                            }
                            if (duration <= 0L) return@awaitEachGesture
                            down.consume()

                            var activeDot: LoopDot? = grabbedDot
                            var target =
                                when (grabbedDot) {
                                    LoopDot.A -> loopAtDown?.pointAMs ?: (progressAt(at) * duration).toLong()
                                    LoopDot.B -> loopAtDown?.pointBMs ?: (progressAt(at) * duration).toLong()
                                    null -> (progressAt(at) * duration).toLong()
                                }
                            var lastRawFrac = progressAt(at)

                            if (activeDot != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                selectedBagDot = activeDot
                                draggingDot = activeDot
                                draggingDotMs = target
                            } else if (!loopGestures) {
                                currentScrub(target)
                            } else {
                                // Hold still on the line to charge and pop A (then B); moving immediately scrubs normally.
                                val holdMs = viewConfiguration.longPressTimeoutMillis.coerceAtMost(380L)
                                val startUptime = down.uptimeMillis
                                val deadline = startUptime + holdMs
                                holdChargeTargetMs = target
                                var tickStage = 0
                                var movedEarly = false
                                var liftedEarly = false
                                while (true) {
                                    val nowUp = android.os.SystemClock.uptimeMillis()
                                    val elapsed = (nowUp - startUptime).coerceAtLeast(0L)
                                    val frac = (elapsed.toFloat() / holdMs).coerceIn(0f, 1f)
                                    if (elapsed >= 70L) holdChargeFraction = frac
                                    if (tickStage == 0 && frac >= 0.38f) {
                                        tickStage = 1
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    } else if (tickStage == 1 && frac >= 0.72f) {
                                        tickStage = 2
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    if (nowUp >= deadline) {
                                        // Long-press fired! Pop A, or B if A is already set.
                                        holdChargeFraction = 0f
                                        holdChargeTargetMs = -1L
                                        val nextDot =
                                            when {
                                                loopAtDown == null -> LoopDot.A
                                                loopAtDown.pointBMs == null -> LoopDot.B
                                                else -> if (abs(target - loopAtDown.pointAMs) <= abs(target - loopAtDown.pointBMs)) LoopDot.A else LoopDot.B
                                            }
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        shiftScope.launch {
                                            delay(45L)
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        activeDot = nextDot
                                        selectedBagDot = nextDot
                                        draggingDot = nextDot
                                        draggingDotMs = target
                                        break
                                    }
                                    val stepWait = (deadline - nowUp).coerceIn(1L, 18L)
                                    val ev = withTimeoutOrNull(stepWait) { awaitPointerEvent() } ?: continue
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: run { liftedEarly = true; break }
                                    ch.consume()
                                    if (!ch.pressed) {
                                        liftedEarly = true
                                        break
                                    }
                                    if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        movedEarly = true
                                        holdChargeFraction = 0f
                                        holdChargeTargetMs = -1L
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                        target = (progressAt(ch.position + bandOrigin) * duration).toLong()
                                        currentScrub(target)
                                        break
                                    }
                                }
                                holdChargeFraction = 0f
                                holdChargeTargetMs = -1L
                                if (liftedEarly) {
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    currentSeek(target)
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    return@awaitEachGesture
                                }
                                if (!movedEarly && activeDot == null) {
                                    currentScrub(target)
                                }
                            }

                            var lastTickBucket = target / 500L
                            var lastReversed =
                                activeDot != null && loopAtDown != null && run {
                                    val a = if (activeDot == LoopDot.A) target else loopAtDown.pointAMs
                                    val b = if (activeDot == LoopDot.B) target else loopAtDown.pointBMs
                                    b != null && b <= a - MIN_AB_LOOP_MS
                                }
                            var takenAway = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    takenAway = change.takenAway
                                    change.consume()
                                    if (!change.pressed) break
                                    val curAt = change.position + bandOrigin
                                    val rawFrac = progressAt(curAt)
                                    if (activeDot != null) {
                                        val offTrack = abs(arc.distanceTo(curAt) - trackRadius)
                                        val scale = if (offTrack > fineScrubBand) 0.25f else 1f
                                        val deltaMs = ((rawFrac - lastRawFrac) * scale * duration).toLong()
                                        target = (target + deltaMs).coerceIn(0L, duration)
                                        draggingDotMs = target
                                        val bucket = target / 500L
                                        if (bucket != lastTickBucket) {
                                            lastTickBucket = bucket
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        }
                                        val lp = currentLoop
                                        if (lp != null) {
                                            val a = if (activeDot == LoopDot.A) target else lp.pointAMs
                                            val b = if (activeDot == LoopDot.B) target else lp.pointBMs
                                            val nowRev = b != null && b <= a - MIN_AB_LOOP_MS
                                            if (nowRev != lastReversed) {
                                                lastReversed = nowRev
                                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                            }
                                        }
                                    } else {
                                        target = (rawFrac * duration).toLong()
                                        currentScrub(target)
                                    }
                                    lastRawFrac = rawFrac
                                }
                            } finally {
                                holdChargeFraction = 0f
                                holdChargeTargetMs = -1L
                                val committedDot = activeDot
                                draggingDot = null
                                if (committedDot != null) {
                                    currentDropLoopDot(committedDot, target, true)
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                } else {
                                    if (!takenAway) currentSeek(target)
                                    currentScrub(null)
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                }
                            }
                        }
                    },
            )
        }

        if (cornerInteractive) {
            val grab = px(TrackGrab) * 0.75f
            val dotHitRadius = px(26.dp)
            val song = corner.shape.song
            val bandLeft = song.minOf { it.x } - grab
            val bandTop = song.minOf { it.y } - grab
            val bandRight = song.maxOf { it.x } + grab
            val bandBottom = song.maxOf { it.y } + grab
            val bandOrigin = Offset(bandLeft, bandTop)
            val fractionAt = { at: Offset -> nearestPoint(song, at).first.toFloat() / (SONG_POINTS - 1) }
            Box(
                Modifier
                    .offset { IntOffset(bandLeft.roundToInt(), bandTop.roundToInt()) }
                    .size(with(density) { (bandRight - bandLeft).toDp() }, with(density) { (bandBottom - bandTop).toDp() })
                    .pointerInput(corner) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val at = down.position + bandOrigin
                            val duration = currentDuration()
                            val loopAtDown = currentLoop
                            val grabbedDot =
                                if (duration > 0L && loopAtDown != null) {
                                    val ptA = pointOnSongLine(loopAtDown.pointAMs.toFloat() / duration, 1f)
                                    val ptB = loopAtDown.pointBMs?.let { pointOnSongLine(it.toFloat() / duration, 1f) }
                                    val dA = (at - ptA).getDistance()
                                    val dB = ptB?.let { (at - it).getDistance() } ?: Float.MAX_VALUE
                                    when {
                                        dB < dotHitRadius && dB <= dA -> LoopDot.B
                                        dA < dotHitRadius -> LoopDot.A
                                        else -> null
                                    }
                                } else {
                                    null
                                }
                            if (grabbedDot == null && nearestPoint(song, at).second > grab) {
                                swipeSongs(down, swipeFromButtons, originX = bandLeft)
                                return@awaitEachGesture
                            }
                            if (duration <= 0L) return@awaitEachGesture
                            down.consume()

                            var activeDot: LoopDot? = grabbedDot
                            var target =
                                when (grabbedDot) {
                                    LoopDot.A -> loopAtDown?.pointAMs ?: (fractionAt(at) * duration).toLong()
                                    LoopDot.B -> loopAtDown?.pointBMs ?: (fractionAt(at) * duration).toLong()
                                    null -> (fractionAt(at) * duration).toLong()
                                }
                            if (activeDot != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                selectedBagDot = activeDot
                                draggingDot = activeDot
                                draggingDotMs = target
                            } else if (!loopGestures) {
                                currentScrub(target)
                            } else {
                                val holdMs = viewConfiguration.longPressTimeoutMillis.coerceAtMost(380L)
                                val startUptime = down.uptimeMillis
                                val deadline = startUptime + holdMs
                                holdChargeTargetMs = target
                                var tickStage = 0
                                var liftedEarly = false
                                while (true) {
                                    val nowUp = android.os.SystemClock.uptimeMillis()
                                    val elapsed = (nowUp - startUptime).coerceAtLeast(0L)
                                    val frac = (elapsed.toFloat() / holdMs).coerceIn(0f, 1f)
                                    if (elapsed >= 70L) holdChargeFraction = frac
                                    if (tickStage == 0 && frac >= 0.38f) {
                                        tickStage = 1
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    } else if (tickStage == 1 && frac >= 0.72f) {
                                        tickStage = 2
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    if (nowUp >= deadline) {
                                        holdChargeFraction = 0f
                                        holdChargeTargetMs = -1L
                                        val nextDot =
                                            when {
                                                loopAtDown == null -> LoopDot.A
                                                loopAtDown.pointBMs == null -> LoopDot.B
                                                else -> if (abs(target - loopAtDown.pointAMs) <= abs(target - loopAtDown.pointBMs)) LoopDot.A else LoopDot.B
                                            }
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        shiftScope.launch {
                                            delay(45L)
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        activeDot = nextDot
                                        selectedBagDot = nextDot
                                        draggingDot = nextDot
                                        draggingDotMs = target
                                        break
                                    }
                                    val stepWait = (deadline - nowUp).coerceIn(1L, 18L)
                                    val ev = withTimeoutOrNull(stepWait) { awaitPointerEvent() } ?: continue
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: run { liftedEarly = true; break }
                                    ch.consume()
                                    if (!ch.pressed) {
                                        liftedEarly = true
                                        break
                                    }
                                    if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        holdChargeFraction = 0f
                                        holdChargeTargetMs = -1L
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                        target = (fractionAt(ch.position + bandOrigin) * duration).toLong()
                                        currentScrub(target)
                                        break
                                    }
                                }
                                holdChargeFraction = 0f
                                holdChargeTargetMs = -1L
                                if (liftedEarly) {
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    currentSeek(target)
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    return@awaitEachGesture
                                }
                            }
                            var lastTickBucket = target / 500L
                            var takenAway = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    takenAway = change.takenAway
                                    change.consume()
                                    if (!change.pressed) break
                                    target = (fractionAt(change.position + bandOrigin) * duration).toLong()
                                    if (activeDot != null) {
                                        draggingDotMs = target
                                        val bucket = target / 500L
                                        if (bucket != lastTickBucket) {
                                            lastTickBucket = bucket
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        }
                                    } else {
                                        currentScrub(target)
                                    }
                                }
                            } finally {
                                holdChargeFraction = 0f
                                holdChargeTargetMs = -1L
                                val committedDot = activeDot
                                draggingDot = null
                                if (committedDot != null) {
                                    currentDropLoopDot(committedDot, target, true)
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                } else {
                                    if (!takenAway) currentSeek(target)
                                    currentScrub(null)
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                }
                            }
                        }
                    },
            )
        }
        if (cornerVisible) {
            // Sized down to the line but without touch handling of its own, so the lyrics above still scroll.
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier =
                    Modifier
                        .offset { IntOffset(corner.titleLeft.roundToInt(), 0) }
                        .size(with(density) { (corner.titleRight - corner.titleLeft).toDp() }, with(density) { corner.titleBottom.toDp() })
                        .graphicsLayer { alpha = cornerShown() },
            ) {
                androidx.compose.foundation.layout.Column {
                    if (cornerArc && nextUp != null && glowVisible && roomForNextUp) {
                        NextUpCard(nextUp, content, Modifier.fillMaxWidth().height(NextUpHeight).graphicsLayer { alpha = glowShown.value })
                        androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
                    }
                    ArcLyricsTitle(labels, effectiveDisplayPosition, currentDuration, content)
                }
            }
        }

        if (nextUp != null && !cornerArc && trackVisible) {
            // Inside the arc, beside share and above the bottom row.
            val share = arc.point(playAngle - step * 2)
            val gap = px(IconTarget) / 2 + px(10.dp)
            val left = if (leftHanded) px(12.dp) else share.x + gap
            val right = if (leftHanded) share.x - gap else width - px(12.dp)
            if (right - left > px(96.dp)) {
                NextUpCard(
                    nextUp,
                    content,
                    Modifier
                        .offset { IntOffset(left.roundToInt(), (share.y - px(NextUpHeight) / 2).roundToInt()) }
                        .size(with(density) { (right - left).toDp() }, NextUpHeight)
                        .graphicsLayer { alpha = trackShown() },
                )
            }
        }

        fun blend(arcPoint: Offset, cornerPoint: Offset): Offset {
            val t = toCornerNow()
            return Offset(arcPoint.x + (cornerPoint.x - arcPoint.x) * t, arcPoint.y + (cornerPoint.y - arcPoint.y) * t)
        }

        // Along the arc from its foot: share, previous, play, next, like; left-handed the arc runs the other way, so the two swap
        // to keep previous on the left. The corner layout orders them previous, share, like, next.
        val arcSlots =
            if (leftHanded) {
                listOf(share to 1, next to 3, null to -1, previous to 0, like to 2)
            } else {
                listOf(share to 1, previous to 0, null to -1, next to 3, like to 2)
            }
        var playCentre: () -> Offset = { Offset.Zero }
        buttonTargets.clear()
        arcSlots.forEachIndexed { index, (button, cornerIndex) ->
            val onArc = arc.point(playAngle + step * (index - 2))
            if (button == null) {
                val centre = { blend(onArc, cornerPlayAt) }
                playCentre = centre
                PlayButton(mainIcon, onMain, hold.hold, mainFill, mainTint, Modifier.centredAt(px(PlaySize), centre).swipeFromButton(swipeFromButtons))
            } else {
                val inCorner = toScreen(cornerPieces[cornerIndex])
                val centre = { blend(onArc, inCorner) }
                buttonTargets += centre to button
                FloatingIcon(
                    button = button,
                    content = content,
                    modifier = Modifier.centredAt(px(ArcIconTouch), px(ArcIconTouch), centre).swipeFromButton(swipeFromButtons),
                    remoteTaps = button.icon?.let { nearTaps[it] } ?: 0,
                    touchWidth = ArcIconTouch,
                    touchHeight = ArcIconTouch,
                )
            }
        }

        val foot = arc.point(0f)
        val extraRoom = if (leftHanded) foot.x - px(28.dp) else width - px(28.dp) - foot.x
        val extraStepPx = minOf(px(54.dp), extraRoom / (extras.size - 1).coerceAtLeast(1))
        val extraCellWidthDp = with(density) { extraStepPx.toDp() }.coerceAtLeast(IconTarget)
        extras.forEachIndexed { index, button ->
            // Shuffle sits right at the foot of the arc, the rest run along the bottom under the arc, clear of the line.
            val fromArc = extras.size - 1 - index
            val onArc = Offset(foot.x + (if (leftHanded) -1f else 1f) * extraStepPx * fromArc, bottomRowY)
            val inCorner = Offset(px(CornerInset) + px(cornerExtras[index]), bottomRowY)
            val centre = { blend(onArc, inCorner) }
            buttonTargets += centre to button
            FloatingIcon(
                button = button,
                content = content,
                modifier = Modifier.centredAt(px(extraCellWidthDp), px(ExtraIconTouchHeight), centre),
                toggle = true,
                remoteTaps = button.icon?.let { nearTaps[it] } ?: 0,
                touchWidth = extraCellWidthDp,
                touchHeight = ExtraIconTouchHeight,
            )
        }

        PlayHoldOverlay(hold, playCentre, width = width, content = content, ground = ground)

        val projectGlobalToMs: (Offset) -> Long = { global ->
            val local = Offset(global.x, global.y - rootTop)
            val duration = currentDuration().coerceAtLeast(1L)
            val frac =
                if (cornerInteractive) {
                    nearestPoint(corner.shape.song, local).first.toFloat() / (SONG_POINTS - 1)
                } else {
                    progressAt(local)
                }
            (frac * duration).toLong().coerceIn(0L, duration)
        }
        AbLoopDotBag(
            visible = bagOpen,
            loop = abLoop,
            selectedDot = selectedBagDot,
            onSelectDot = { selectedBagDot = it },
            onTapDot = { dot ->
                val activePos = currentReversePosition() ?: currentPosition()
                onDropLoopDot(dot, activePos, true)
            },
            onDragStart = { dot, global ->
                draggingDot = dot
                draggingDotMs = projectGlobalToMs(global)
            },
            onDragMove = { _, global ->
                draggingDotMs = projectGlobalToMs(global)
            },
            onDragEnd = { dot, global ->
                val ms = projectGlobalToMs(global)
                draggingDot = null
                onDropLoopDot(dot, ms, true)
            },
            onNudge = onNudgeLoopDot,
            onToggleBeatSnap = onToggleBeatSnap,
            onClear = {
                onClearLoop()
                onDismissBag()
            },
            onDismiss = onDismissBag,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, -(px(bottomInset) + px(PlaySize) + px(18.dp)).roundToInt()) },
        )
        SideSwitchHint(width)
    }
}

/**
 * Follows a sideways drag from [down]: the cover follows it, and letting go far enough switches to
 * the next song (swiped left) or the previous one. A tap that doesn't move toggles play.
 * Vertical drags are left to the sheet.
 */
private suspend fun AwaitPointerEventScope.swipeSongs(
    down: PointerInputChange,
    switch: SongSwitch,
    originX: Float = 0f,
    originY: Float = 0f,
    background: Boolean = false,
) {
    var total = 0f
    val hold = switch.onHold.takeIf { background && originX + down.position.x in switch.tapZone }
    var drag: PointerInputChange? = null
    val ended =
        withTimeoutOrNull(if (hold != null) viewConfiguration.longPressTimeoutMillis else Long.MAX_VALUE) {
            drag =
                awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume()
                    total += over
                    switch.drag(total)
                }
        }
    if (ended == null && hold != null) {
        val now = currentEvent.changes.firstOrNull { it.id == down.id }
        if (now == null || !now.pressed || (now.position - down.position).getDistance() >= viewConfiguration.touchSlop) return
        hold(Offset(originX + down.position.x, originY + down.position.y))
        // the rest of this touch belongs to the hold, so lifting the finger can't also tap or swipe
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
        return
    }
    val swiped = drag
    if (swiped == null) {
        val up = currentEvent.changes.firstOrNull { it.id == down.id }
        val still = up != null && (up.position - down.position).getDistance() < viewConfiguration.touchSlop
        // A back or home swipe starts as a touch at the screen edge and is then cancelled, so it must never count as a tap.
        val lifted = up != null && !up.pressed && !up.takenAway
        val clearOfEdges = originX + down.position.x in switch.tapZone
        if (lifted && still && clearOfEdges && up!!.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
            val missed = if (background) switch.nearButton(Offset(originX + down.position.x, originY + down.position.y)) else null
            (missed ?: switch.onTap)()
        }
        return
    }
    val lifted = horizontalDrag(swiped.id) { change ->
        total += change.positionChange().x
        change.consume()
        switch.drag(total)
    }
    switch.release(if (lifted) total else 0f)
}

/** The system took the touch over, for going home or back. Compose passes that on as a lift that is already consumed. */
private val PointerInputChange.takenAway get() = !pressed && isConsumed

/** What a sideways swipe does, shared by every place one can start. */
internal class SongSwitch {
    var distance = 0f
    var onSwitch: (Int) -> Boolean = { false }
    var onTap: () -> Unit = {}
    var tapZone: ClosedFloatingPointRange<Float> = 0f..Float.MAX_VALUE
    var nearButton: (Offset) -> (() -> Unit)? = { null }
    var onHold: ((Offset) -> Unit)? = null
    var onShift: (Float) -> Unit = {}
    var onPassed: () -> Unit = {}
    var onSettle: (Boolean) -> Unit = {}
    private var passed = false

    fun drag(total: Float) {
        // The cover moves less than the finger and stops short, so it reads as a nudge, not a page turn.
        onShift(total.coerceIn(-distance * 3, distance * 3) * 0.4f)
        val beyond = abs(total) >= distance
        if (beyond != passed) {
            passed = beyond
            if (beyond) onPassed()
        }
    }

    fun release(total: Float) {
        passed = false
        onSettle(abs(total) >= distance && onSwitch(if (total < 0f) 1 else -1))
    }
}

/** A sideways swipe that nudges the cover by [swipeShift] and changes the song. [coverSwipe] gets it for the cover itself, on players with and without the arc. */
@Composable
internal fun rememberSongSwitch(
    coverSwipe: MutableState<Modifier>?,
    swipeShift: Animatable<Float, AnimationVector1D>,
    previous: CapsuleButton,
    next: CapsuleButton,
): SongSwitch {
    val switch = remember { SongSwitch() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val distance = with(LocalDensity.current) { SwipeDistance.toPx() }
    SideEffect {
        switch.distance = distance
        switch.onSwitch = { forward ->
            val button = if (forward > 0) next else previous
            if (button.enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                button.onClick()
            }
            button.enabled
        }
        switch.onShift = { shift -> scope.launch { swipeShift.snapTo(shift) } }
        switch.onPassed = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
        switch.onSettle = { switched ->
            scope.launch {
                // The cover stays where the finger left it until the new song arrives and its cover takes the nudge over.
                if (switched) delay(SWITCH_HOLD_MS)
                swipeShift.animateTo(0f, ArcMotion.springy())
            }
        }
    }
    if (coverSwipe != null) {
        DisposableEffect(coverSwipe) {
            coverSwipe.value = Modifier.swipeFromButton(switch)
            onDispose { coverSwipe.value = Modifier }
        }
    }
    return switch
}

/**
 * Lets a song swipe start on a button too. It sits on the button itself and watches before the
 * button's own click does, taking the touch only once the finger clearly moves sideways, which
 * also cancels the tap. On a full-screen layer it would block the lyrics and cover underneath.
 */
private fun Modifier.swipeFromButton(switch: SongSwitch) =
    pointerInput(switch) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var dragging = false
            var moved = Offset.Zero
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                moved = change.position - down.position
                if (!dragging) {
                    // Past a long press the button's own hold owns the finger.
                    if (change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) break
                    if (abs(moved.y) > slop && abs(moved.y) > abs(moved.x)) break
                    if (abs(moved.x) > slop) dragging = true
                }
                if (change.takenAway) moved = Offset.Zero
                if (dragging) change.consume()
                if (!change.pressed) break
                if (dragging) switch.drag(moved.x)
            }
            if (dragging) switch.release(moved.x)
        }
    }

private val NearMissRadius = 44.dp

private fun Modifier.centredAt(size: Float, centre: () -> Offset) = centredAt(size, size, centre)

private fun Modifier.centredAt(width: Float, height: Float, centre: () -> Offset) =
    offset {
        val c = centre()
        IntOffset((c.x - width / 2).roundToInt(), (c.y - height / 2).roundToInt())
    }

/** Elapsed and total time on one line, read in its own scope so the ticking only recomposes this text. */
@Composable
fun ArcTimeLine(
    positionMs: () -> Long,
    durationMs: () -> Long,
    color: Color,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = ArcType.Telemetry,
) {
    val positionSec by remember(positionMs) { derivedStateOf { positionMs() / 1000L } }
    val durationSec by remember(durationMs) { derivedStateOf { durationMs() / 1000L } }
    androidx.compose.material3.Text(
        text = "${makeTimeString(positionSec * 1000L)} / ${makeTimeString(durationSec * 1000L)}",
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color.copy(alpha = 0.85f),
        modifier = modifier,
    )
}

/** What the thumb arc writes along its outside. [artists] are names with their ids, joined with commas. */
class ArcLabels(
    val title: String,
    val artists: List<Pair<String, String?>>,
    val onTitle: () -> Unit,
    val onTitleHold: () -> Unit,
    val onArtist: (name: String, id: String?) -> Unit,
    val onArtistHold: () -> Unit,
) {
    val artistText = artists.joinToString(", ") { it.first }

    /** The artist (name to id) whose name covers [offset] in [artistText]. */
    fun artistAt(offset: Int): Pair<String, String?>? {
        var at = 0
        artists.forEach { (name, id) ->
            if (offset in at until at + name.length) return name to id?.takeIf { it.isNotBlank() }
            at += name.length + 2
        }
        return null
    }
}

private val LabelLift = 44.dp
private val NoteMargin = 12.dp
private val LabelEdgeGap = 12.dp

// Below this the arc is too steep to read comfortably, so long names scroll instead of running down it.
private val MinReadAngle = (12.0 * PI / 180).toFloat()

@Composable
private fun rememberCurvedLines(
    labels: ArcLabels,
    arc: ThumbArc,
    trackOuter: Float,
    screenWidth: Float,
    mirrored: Boolean,
    color: Color,
    top: Float,
): List<CurvedLine> {
    val density = LocalDensity.current
    return remember(labels.title, labels.artists, arc.pivot, arc.radius, trackOuter, screenWidth, mirrored, color, density, top) {
        val px = { dp: Dp -> with(density) { dp.toPx() } }
        val time = CurvedLine.Spec(with(density) { 14.sp.toPx() }, bold = false, alpha = 0.85f, tabular = true)
        val artist = CurvedLine.Spec(with(density) { 16.sp.toPx() }, bold = false, alpha = 0.9f)
        val title = CurvedLine.Spec(with(density) { 22.sp.toPx() }, bold = true, alpha = 1f)
        val timeBase = trackOuter + px(10.dp)
        val artistBase = timeBase + px(26.dp)
        // with no artist the title takes the artist's place instead of floating a line away from the arc
        val titleBase = if (labels.artistText.isBlank()) artistBase + px(4.dp) else artistBase + px(30.dp)
        fun line(spec: CurvedLine.Spec, base: Float, text: String?, onTap: (Int) -> Unit, onHold: () -> Unit): CurvedLine {
            val lowest = if (text == null) 0f else MinReadAngle
            val from = maxOf(asin((px(LabelLift) / base).coerceIn(0f, 1f)), lowest)
            val outer = base + spec.size * 0.8f
            // Names run on over the cover up to the screen edge, so long ones get the whole curve.
            val edge = arc.angleAtX(if (mirrored) px(LabelEdgeGap) else screenWidth - px(LabelEdgeGap), outer) ?: (PI / 3).toFloat()
            // something in the cover spot (a video) reaching down to [top]: the names stop short of it
            val to = if (top > 0f) minOf(edge, asin(((arc.pivot.y - top - px(LabelEdgeGap)) / outer).coerceIn(-1f, 1f))) else edge
            return CurvedLine(arc.pivot, base, from, maxOf(from, to), mirrored, spec, color, text, px(MarqueeGap), px(MarqueeSpeed), px(MarqueeFade), onTap, onHold)
        }
        listOfNotNull(
            line(time, timeBase, null, {}, {}),
            labels.artistText.takeIf { it.isNotBlank() }?.let {
                line(artist, artistBase, it, { offset -> labels.artistAt(offset)?.let { (name, id) -> labels.onArtist(name, id) } }, labels.onArtistHold)
            },
            line(title, titleBase, labels.title, { labels.onTitle() }, labels.onTitleHold),
        )
    }
}

/**
 * One line of text on a circle around the thumb's pivot, read left to right on either hand and
 * running on up to the screen edge. [text] null means it changes every frame and is passed to [draw].
 */
private val DEGREES = (180.0 / PI).toFloat()

private class CurvedLine(
    private val pivot: Offset,
    private val radius: Float,
    private val from: Float,
    private val to: Float,
    private val mirrored: Boolean,
    private val spec: Spec,
    color: Color,
    text: String?,
    private val gap: Float,
    private val speed: Float,
    private val fadeLength: Float,
    val onTap: (Int) -> Unit,
    val onHold: () -> Unit,
) {
    class Spec(val size: Float, val bold: Boolean, val alpha: Float, val tabular: Boolean = false)

    val isTime = text == null
    private val length = radius * (to - from)
    private val paint =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = spec.size
            typeface = if (spec.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (spec.tabular) fontFeatureSettings = "tnum"
            setShadowLayer(spec.size * 0.3f, 0f, spec.size * 0.05f, android.graphics.Color.argb(110, 0, 0, 0))
        }
    private val baseColor = color
    private val shown = text
    private val width = text?.let { paint.measureText(it) } ?: 0f
    val overflows = width > length
    private var offset = shown?.let { offsetFor(it) } ?: 0f

    // Letters hanging off the end of a path get squashed onto it, so the path runs on past both ends
    // and a wedge cuts the scrolling text off cleanly instead.
    private val runOn = spec.size * 2f

    // Clockwise on screen keeps the letters upright, so the left-handed line starts at the top instead of the foot.
    private val path =
        Path().apply {
            val oval = RectF(pivot.x - radius, pivot.y - radius, pivot.x + radius, pivot.y + radius)
            val degrees = 180f / PI.toFloat()
            val extra = runOn / radius
            val start = if (mirrored) 360f - (to + extra) * degrees else 180f + (from - extra) * degrees
            addArc(oval, start, (to - from + extra * 2) * degrees)
        }

    private val window =
        Path().apply {
            val reach = radius + spec.size * 2f
            moveTo(pivot.x, pivot.y)
            for (step in 0..24) {
                val point = pointAt(from + (to - from) * step / 24f, reach)
                lineTo(point.x, point.y)
            }
            close()
        }

    private fun offsetFor(text: String) = if (mirrored) 0f else (length - paint.measureText(text)).coerceAtLeast(0f)

    /** One loop of the name and the gap after it, for the marquee clock. */
    val loop get() = width + gap

    private fun scrolled(clockMs: Long): Float = marqueeScroll(clockMs, width + gap, speed)

    // Screen angles of the window, clockwise from 3 o'clock, with the path's start the smaller one.
    private val windowFrom = if (mirrored) 360f - to * DEGREES else 180f + from * DEGREES
    private val windowTo = if (mirrored) 360f - from * DEGREES else 180f + to * DEGREES
    private val fadeDegrees = (fadeLength / radius * DEGREES).coerceAtMost((windowTo - windowFrom) / 3f)
    private val layerBounds = RectF().also { window.computeBounds(it, true) }
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    // The edge the name scrolls out of fades only while it moves; the far edge, where the rest of it waits, always does.
    private fun mask(scroll: Float): SweepGradient {
        val leading = leadingFade(scroll, width + gap, fadeLength)
        val black = android.graphics.Color.BLACK
        val faded = android.graphics.Color.argb((255 * (1f - leading)).toInt(), 0, 0, 0)
        return SweepGradient(
            pivot.x, pivot.y,
            intArrayOf(faded, faded, black, black, 0, 0),
            floatArrayOf(0f, windowFrom / 360f, (windowFrom + fadeDegrees) / 360f, (windowTo - fadeDegrees) / 360f, windowTo / 360f, 1f),
        )
    }

    fun draw(scope: DrawScope, alpha: Float, live: String?, clockMs: Long, shader: android.graphics.Shader?) {
        val text = live ?: shown ?: return
        if (live != null) offset = offsetFor(text)
        if (overflows) offset = -scrolled(clockMs)
        paint.shader = shader
        val color = if (shader != null) Color.White else baseColor
        paint.color = color.copy(alpha = baseColor.alpha * spec.alpha * alpha).toArgb()
        scope.drawIntoCanvas {
            val canvas = it.nativeCanvas
            if (overflows) {
                canvas.save()
                canvas.clipPath(window)
                canvas.saveLayer(layerBounds, null)
            }
            canvas.drawTextOnPath(text, path, runOn + offset, 0f, paint)
            if (overflows) {
                canvas.drawTextOnPath(text, path, runOn + offset + width + gap, 0f, paint)
                maskPaint.shader = mask(-offset)
                canvas.drawPath(window, maskPaint)
                canvas.restore()
                canvas.restore()
            }
        }
    }

    private fun pointAt(angle: Float, r: Float) =
        Offset(pivot.x + (if (mirrored) 1f else -1f) * r * cos(angle), pivot.y - r * sin(angle))

    fun corners(): List<Offset> {
        val outer = radius + spec.size
        return listOf(pointAt(from, radius), pointAt(to, radius), pointAt(from, outer), pointAt(to, outer))
    }

    /** The character under [at], or null when the touch misses this line's text. */
    fun hit(at: Offset): Int? {
        val text = shown ?: return null
        val distance = hypot(at.x - pivot.x, at.y - pivot.y)
        if (distance < radius - spec.size * 0.4f || distance > radius + spec.size * 1.1f) return null
        val angle = atan2(pivot.y - at.y, (if (mirrored) 1f else -1f) * (at.x - pivot.x))
        var along = (if (mirrored) to - angle else angle - from) * radius - offset
        if (overflows) along %= width + gap
        if (along < -spec.size || along > width + spec.size) return null
        val widths = FloatArray(text.length).also { paint.getTextWidths(text, it) }
        var x = 0f
        widths.forEachIndexed { index, w ->
            x += w
            if (along < x) return index
        }
        return text.lastIndex
    }
}
