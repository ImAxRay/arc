package io.github.imaxray.arc.arc

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.R
import io.github.imaxray.arc.hints.Hint
import io.github.imaxray.arc.hints.pickHint
import io.github.imaxray.arc.hints.placeHint
import io.github.imaxray.arc.ui.component.LocalBottomSheetPageState
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.utils.dataStore
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val HintTail = 10.dp

/** Whether the search bar shows a mic for song recognition. Holding Search does the same. */
val SearchMicKey = booleanPreferencesKey("arcSearchMic")
private val SearchHoldHintShownKey = booleanPreferencesKey("arcSearchHoldHintShown")
private val LyricsHoldHintShownKey = booleanPreferencesKey("arcLyricsHoldHintShown")
private val SideSwitchHintShownKey = booleanPreferencesKey("arcSideSwitchHintShown")
private val MiniCoverPauseHintShownKey = booleanPreferencesKey("arcMiniCoverPauseHintShown")
private val BundledLyricsSeenKey = androidx.datastore.preferences.core.stringSetPreferencesKey("arcBundledLyricsSeen")

/** Hints waiting for their moment. Lives outside Compose so a hint survives the screen it was earned on. */
object ArcHints {
    /** Recognition was opened from the search bar's mic, so closing it should teach the Search hold. */
    var recognitionFromMic = false

    var searchHold by mutableStateOf(false)

    /** The lyrics menu was opened the long way, so the lyrics button should say holding it is the short one. */
    var lyricsHold by mutableStateOf(false)

    /** Where the player's empty space was held to switch sides, while that hint is up. */
    var sideSwitch by mutableStateOf<androidx.compose.ui.geometry.Offset?>(null)

    /** The queue is over the player's buttons, where a bubble, being its own window, would still show. */
    var queueOpen by mutableStateOf(false)

    /** The one hint on screen. */
    var showing by mutableStateOf<Hint?>(null)
        private set
    // A button can be on screen twice while the player changes its layout, so each copy asks for itself.
    private val waiting = mutableMapOf<Any, Hint>()

    internal fun ask(asker: Any, hint: Hint?) {
        if (hint == null) waiting.remove(asker) else waiting[asker] = hint
        showing = pickHint(showing, waiting.values.toSet())
    }
}

/** Whether [hint] may be up now: it [wants] to, and no other one is. */
@Composable
internal fun hintsTurn(hint: Hint, wants: Boolean): Boolean {
    val asker = remember { Any() }
    DisposableEffect(hint, wants) {
        ArcHints.ask(asker, hint.takeIf { wants })
        onDispose { ArcHints.ask(asker, null) }
    }
    return wants && ArcHints.showing == hint
}

/** The speech bubble every hint uses: a rounded box with its tail on the bottom edge, [tail] px from the start. */
internal fun Modifier.hintBubble(color: Color, tail: (width: Float) -> Float): Modifier =
    drawBehind {
        val half = HintTail.toPx()
        val tip = tail(size.width)
        drawRoundRect(color, size = Size(size.width, size.height - half), cornerRadius = CornerRadius(18.dp.toPx()))
        drawPath(
            Path().apply {
                moveTo(tip - half, size.height - half - 1f)
                lineTo(tip, size.height)
                lineTo(tip + half, size.height - half - 1f)
                close()
            },
            color,
        )
    }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp + HintTail)

private const val HINT_HOLD_MS = 450L
private const val HINT_BOBS = 5

/**
 * Hints close only on a hold, so a stray tap never skips one. While the finger is down the piece
 * shrinks a little and, given [fillColor], fills from the start; letting go early undoes it.
 */
@Composable
internal fun Modifier.holdToClose(label: String, fillColor: Color? = null, onClose: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onClose)
    return semantics { onClick(label) { close(); true } }
        .graphicsLayer {
            scaleX = 1f - fill.value * 0.06f
            scaleY = scaleX
        }.pointerInput(Unit) {
            detectTapGestures(onPress = {
                val filling = scope.launch { fill.animateTo(1f, tween(HINT_HOLD_MS.toInt(), easing = LinearEasing)) }
                val released = withTimeoutOrNull(HINT_HOLD_MS) { tryAwaitRelease() }
                filling.cancel()
                if (released == null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    close()
                }
                scope.launch { fill.animateTo(0f, tween(160)) }
            })
        }.then(
            if (fillColor == null) Modifier else Modifier.drawBehind {
                drawRect(fillColor, size = Size(size.width * fill.value, size.height))
            },
        )
}

/** 0 to 1 as a hint comes, back to 0 as it goes, from nothing even when it is new on screen. */
@Composable
internal fun hintShown(visible: Boolean): () -> Float {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(visible) { shown.animateTo(if (visible) 1f else 0f, if (visible) ArcMotion.snappy() else tween(160)) }
    return { shown.value }
}

/** The gentle pop-in and bob a hint bubble moves with, scaled from its tail. It bobs a few times, then rests: a hint can stay up for long. */
@Composable
internal fun Modifier.hintMotion(shown: () -> Float, tail: (width: Float) -> Float): Modifier {
    val still = rememberVisualsStill()
    val bob = remember { Animatable(0f) }
    LaunchedEffect(still) {
        bob.snapTo(0f)
        if (!still) repeat(HINT_BOBS) { for (to in floatArrayOf(1f, 0f)) bob.animateTo(to, tween(900, easing = FastOutSlowInEasing)) }
    }
    return graphicsLayer {
        alpha = shown().coerceIn(0f, 1f)
        scaleX = shown()
        scaleY = scaleX
        translationY = -bob.value * 4.dp.toPx()
        transformOrigin = TransformOrigin(if (size.width > 0f) tail(size.width) / size.width else 0.5f, 1f)
    }
}

internal val HintTailInset = 28.dp
internal val HintMargin = 8.dp

// The bob and the pop-in reach a little past the bubble, and a popup cuts off whatever leaves its window. Never at the
// bottom: the window takes every touch in it, and the button is right below.
private val PopupRoom = 16.dp

/**
 * A hint over the button it is put in. It comes only while that button stands still in full view, and goes as soon as
 * it moves or something covers it, so the tail never points at an empty spot.
 */
@Composable
private fun BoxScope.HintPopup(hint: Hint, visible: Boolean, maxWidth: Dp, content: @Composable ColumnScope.(text: Color) -> Unit) {
    var button by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var resting by remember { mutableStateOf<Rect?>(null) }
    Box(Modifier.matchParentSize().onGloballyPositioned { button = it })
    LaunchedEffect(visible) {
        resting = null
        if (!visible) return@LaunchedEffect
        // Layers move and fade without telling anyone, so look where the button is.
        var last: Rect? = null
        while (true) {
            val at = button?.takeIf { it.isAttached }
            // some buttons reach a little past the screen's edge even at rest
            val seen = at?.boundsInWindow()?.takeIf { it.width >= at.size.width * 0.6f && it.height >= at.size.height * 0.6f }
            if (seen == null || last?.near(seen) != true) resting = null else if (resting?.near(seen) != true) resting = seen
            last = seen
            delay(HINT_LOOK_MS)
            withFrameNanos {} // none come while Arc is in the background
        }
    }
    val covered = LocalMenuState.current.isVisible || LocalBottomSheetPageState.current.isVisible || ArcHints.queueOpen
    val up = hintsTurn(hint, visible && !covered && resting != null)
    val shown = hintShown(up)
    // the place is kept while the bubble leaves
    var place by remember { mutableStateOf<Rect?>(null) }
    resting?.let { if (it != place) place = it }
    val target = place ?: return
    val gone by remember { derivedStateOf { shown() <= 0.01f } }
    if (!up && gone) return
    val density = LocalDensity.current
    val screen = LocalWindowInfo.current.containerSize.width.toFloat()
    val inset = with(density) { HintTailInset.toPx() }
    val margin = with(density) { HintMargin.toPx() }
    val room = with(density) { PopupRoom.toPx() }
    val gap = with(density) { 6.dp.toPx() }
    Popup(
        popupPositionProvider =
            remember(target, screen, density) {
                object : PopupPositionProvider {
                    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                        val left = placeHint(target.center.x, popupContentSize.width - 2 * room, screen, inset, margin).left
                        return IntOffset((left - room).roundToInt(), (target.top - gap - popupContentSize.height).roundToInt())
                    }
                }
            },
        properties = PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        val tail = { width: Float -> placeHint(target.center.x, width, screen, inset, margin).tail }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .padding(start = PopupRoom, top = PopupRoom, end = PopupRoom)
                    .widthIn(max = maxWidth)
                    .hintMotion(shown, tail)
                    .hintBubble(MaterialTheme.colorScheme.onSurface, tail),
        ) {
            content(MaterialTheme.colorScheme.surface)
        }
    }
}

private const val HINT_LOOK_MS = 100L

/** The same place, give or take what a cover drifting with the phone's tilt moves. */
private fun Rect.near(other: Rect) = (center - other.center).getDistance() < 3f

/**
 * Over the Search button after the user found recognition through the mic: tells them holding
 * Search does the same, and offers to drop the mic from the search bar.
 */
@Composable
fun BoxScope.SearchHoldHint(visible: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The bubble leaves only after the write, since leaving cancels this scope.
    fun close(removeMic: Boolean) {
        scope.launch {
            context.dataStore.edit {
                it[SearchHoldHintShownKey] = true
                if (removeMic) it[SearchMicKey] = false
            }
            ArcHints.searchHold = false
        }
    }
    HintPopup(Hint.SEARCH_HOLD, visible && ArcHints.searchHold, maxWidth = 280.dp) { text ->
        Text(stringResource(R.string.arc_hint_search_hold), style = MaterialTheme.typography.titleSmall, color = text)
        Column {
            HintAction(stringResource(R.string.arc_hint_remove_mic), text, strong = true) { close(removeMic = true) }
            HintAction(stringResource(R.string.arc_hint_keep_mic), text, strong = false) { close(removeMic = false) }
        }
    }
}

@Composable
private fun HintAction(label: String, color: Color, strong: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal,
        color = color.copy(alpha = if (strong) 1f else 0.75f),
        modifier =
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .holdToClose(label, color.copy(alpha = 0.18f), onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/**
 * Brings every first-use tip back for testing: the hold hint shows on the next opening of the
 * player, the first hold asks again, and the mic is back so its hint can be earned again.
 */
suspend fun resetHints(context: android.content.Context) {
    rearmPlayHoldHint()
    ArcHints.recognitionFromMic = false
    ArcHints.searchHold = false
    ArcHints.lyricsHold = false
    ArcHints.sideSwitch = null
    context.dataStore.edit {
        it.remove(PlayHoldTriedKey)
        it[PlayerRunsKey] = HINT_FIRST_RUN - 1
        it.remove(SearchHoldHintShownKey)
        it.remove(LyricsHoldHintShownKey)
        it.remove(MiniCoverPauseHintShownKey)
        it.remove(SideSwitchHintShownKey)
        it.remove(PlayHoldActionKey)
        it[SearchMicKey] = true
    }
}

/** Called when recognition closes: if the mic opened it and the hint hasn't been shown, it's time. */
suspend fun earnSearchHoldHint(context: android.content.Context): Boolean {
    if (!ArcHints.recognitionFromMic) return false
    ArcHints.recognitionFromMic = false
    if (context.dataStore.data.first()[SearchHoldHintShownKey] == true) return false
    ArcHints.searchHold = true
    return true
}

/** The lyrics menu was opened from the ⋮ menu or a play hold: teach the lyrics button's hold once. */
suspend fun earnLyricsHoldHint(context: android.content.Context) {
    if (context.dataStore.data.first()[LyricsHoldHintShownKey] != true) ArcHints.lyricsHold = true
}

/** A song bundled with Arc is playing and its lyrics were never opened, so the lyrics hint owns the player for now. */
suspend fun bundledLyricsPending(context: android.content.Context, songId: String?): Boolean =
    songId != null && BundledTracks.isBundled(songId) && songId !in context.dataStore.data.first()[BundledLyricsSeenKey].orEmpty()

/** The user found the lyrics button's hold on their own, so the hint has nothing left to teach. */
suspend fun lyricsHoldFound(context: android.content.Context) {
    // The bubble leaves only after the write, since leaving cancels the scope it was tapped in.
    context.dataStore.edit { it[LyricsHoldHintShownKey] = true }
    ArcHints.lyricsHold = false
}

/**
 * Over the player's lyrics button, once the lyrics menu has closed: holding the button opens it.
 * Put inside the button so the bubble anchors to it.
 */
@Composable
fun BoxScope.LyricsHoldHint() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    HintPopup(Hint.LYRICS_HOLD, ArcHints.lyricsHold, maxWidth = 260.dp) { text ->
        Text(stringResource(R.string.arc_hint_lyrics_hold), style = MaterialTheme.typography.titleSmall, color = text)
        HintAction(stringResource(R.string.arc_hint_got_it), text, strong = true) { scope.launch { lyricsHoldFound(context) } }
    }
}

/** The player's sides were switched by holding its empty space: say so once, where it was held, unless another hint is up. */
suspend fun earnSideSwitchHint(context: android.content.Context, at: androidx.compose.ui.geometry.Offset) {
    if (ArcHints.showing != null || ArcHints.sideSwitch != null) return
    if (context.dataStore.data.first()[SideSwitchHintShownKey] != true) ArcHints.sideSwitch = at
}

/** In the player's arc layer: a bubble pointing at where the empty space was held, until it is held closed. */
@Composable
internal fun SideSwitchHint(width: Float) {
    // It points at one spot of this screen: once the player has closed, that spot means nothing.
    DisposableEffect(Unit) { onDispose { ArcHints.sideSwitch = null } }
    val wanted = ArcHints.sideSwitch
    // the place is kept while the bubble leaves
    var last by remember { mutableStateOf(wanted) }
    if (wanted != null && wanted != last) last = wanted
    val covered = LocalMenuState.current.isVisible || LocalBottomSheetPageState.current.isVisible || ArcHints.queueOpen
    val up = hintsTurn(Hint.SIDE_SWITCH, wanted != null && !covered)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val shown = hintShown(up && size != IntSize.Zero)
    val gone by remember { derivedStateOf { shown() <= 0.01f } }
    if (!up && gone) return
    val at = last ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val inset = with(density) { HintTailInset.toPx() }
    val margin = with(density) { HintMargin.toPx() }
    val tail = { bubble: Float -> placeHint(at.x, bubble, width, inset, margin).tail }
    val text = MaterialTheme.colorScheme.surface
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .offset {
                    IntOffset(
                        placeHint(at.x, size.width.toFloat(), width, inset, margin).left.roundToInt(),
                        (at.y - size.height - 12.dp.toPx()).roundToInt().coerceAtLeast(0),
                    )
                }.widthIn(max = 260.dp)
                .onSizeChanged { size = it }
                .hintMotion(shown, tail)
                .hintBubble(MaterialTheme.colorScheme.onSurface, tail),
    ) {
        Text(stringResource(R.string.arc_hint_side_switch), style = MaterialTheme.typography.titleSmall, color = text)
        HintAction(stringResource(R.string.arc_hint_got_it), text, strong = true) {
            scope.launch {
                context.dataStore.edit { it[SideSwitchHintShownKey] = true }
                ArcHints.sideSwitch = null
            }
        }
    }
}

/** The user tapped the mini-player cover (or dismissed the hint), so stop showing it. */
suspend fun miniCoverPauseFound(context: android.content.Context) {
    context.dataStore.edit { it[MiniCoverPauseHintShownKey] = true }
}

/** Over the mini-player cover the first time a song plays while collapsed, so tap-to-pause is discoverable. */
@Composable
fun BoxScope.MiniCoverPauseHint(visible: Boolean) {
    val context = LocalContext.current
    val seen by remember { context.dataStore.data.map { it[MiniCoverPauseHintShownKey] == true } }.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    HintPopup(Hint.MINI_COVER, visible && seen == false, maxWidth = 260.dp) { text ->
        Text(stringResource(R.string.arc_hint_mini_cover_pause), style = MaterialTheme.typography.titleSmall, color = text)
        HintAction(stringResource(R.string.arc_hint_got_it), text, strong = true) { scope.launch { miniCoverPauseFound(context) } }
    }
}

/**
 * Over the player's lyrics button while a song bundled with Arc plays and its lyrics were never opened: stays until
 * they are, and tapping it opens them.
 */
@Composable
fun BoxScope.BundledLyricsHint(lyricsOpen: Boolean, onLyrics: () -> Unit) {
    val context = LocalContext.current
    val metadata by (io.github.imaxray.arc.LocalPlayerConnection.current ?: return).mediaMetadata
        .collectAsStateWithLifecycle()
    val id = metadata?.id?.takeIf { BundledTracks.isBundled(it) } ?: return
    val seen by remember { context.dataStore.data.map { it[BundledLyricsSeenKey].orEmpty() } }.collectAsStateWithLifecycle(null)
    val seenIds = seen ?: return
    LaunchedEffect(lyricsOpen, id) {
        if (lyricsOpen && id !in seenIds) context.dataStore.edit { it[BundledLyricsSeenKey] = it[BundledLyricsSeenKey].orEmpty() + id }
    }
    HintPopup(Hint.BUNDLED_LYRICS, !lyricsOpen && id !in seenIds, maxWidth = 260.dp) { text ->
        Text(
            stringResource(R.string.arc_hint_bundled_lyrics),
            style = MaterialTheme.typography.titleSmall,
            color = text,
            modifier = Modifier.clickable(onClick = onLyrics),
        )
    }
}
