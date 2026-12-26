package io.github.imaxray.arc.arc.home

import io.github.imaxray.arc.arc.Usage
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.SpeedDialItem
import io.github.imaxray.arc.ui.utils.resize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.innertube.models.WatchEndpoint
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.CapsLabel
import io.github.imaxray.arc.arc.LocalArcCorners
import io.github.imaxray.arc.arc.LocalLiquidField
import io.github.imaxray.arc.arc.vitaBubbleChrome
import io.github.imaxray.arc.constants.DialCornerRadius
import io.github.imaxray.arc.playback.queues.YouTubeQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/** Set while the dial is being edited: its tiles bob, take no taps, and can be moved, replaced or removed. */
class DialEdit(val clock: MutableLongState) {
    /** Every change since dial edit opened, newest last, so each can be taken back. */
    val steps = mutableStateListOf<DialStep>()
    /** The step a change is writing into while it runs. */
    var open: DialStep? = null
}

/** The dial before one change, plus the pins that change added or took away. */
class DialStep(val panels: Map<DialCell, DialPanel>?, val sizes: Map<DialCell, Int>, val hidden: Set<String>) {
    val repin = mutableListOf<SpeedDialItem>()
    val unpin = mutableListOf<String>()
}

/** Puts the dial back as it was before [steps], newest first. */
fun undoDial(steps: List<DialStep>, store: DialStore, database: MusicDatabase, scope: CoroutineScope) {
    val first = steps.firstOrNull() ?: return
    store.restore(first.panels, first.sizes, first.hidden)
    scope.launch(Dispatchers.IO) {
        steps.asReversed().forEach { step ->
            step.unpin.forEach { database.speedDialDao.delete(it) }
            step.repin.forEach { database.speedDialDao.insert(it) }
        }
    }
}

/**
 * A tile that turns over to show [back] on its other side and turns back once it's null; [delayMs] staggers the
 * tiles so a mood ripples out across the dial one tile after another.
 */
@Composable
fun FlipTile(back: YTItem?, delayMs: Int, modifier: Modifier, backContent: @Composable (YTItem) -> Unit, front: @Composable () -> Unit) {
    // the side that was showing stays drawn while the tile turns back
    var displayedBack by remember { mutableStateOf(back) }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(back?.id) {
        if (back == null) {
            if (turn.value == 0f) return@LaunchedEffect
            delay(delayMs.toLong())
            turn.animateTo(0f, tween(FLIP_MS, easing = FastOutSlowInEasing))
            displayedBack = null
        } else if (displayedBack != null && displayedBack?.id != back.id && turn.value > 90f) {
            delay(delayMs.toLong())
            turn.animateTo(90f, tween(FLIP_MS / 2, easing = FastOutSlowInEasing))
            displayedBack = back
            turn.animateTo(180f, tween(FLIP_MS / 2, easing = FastOutSlowInEasing))
        } else {
            displayedBack = back
            delay(delayMs.toLong())
            turn.animateTo(180f, tween(FLIP_MS, easing = FastOutSlowInEasing))
        }
    }
    val showBack by remember { derivedStateOf { turn.value > 90f } }
    Box(
        modifier.graphicsLayer {
            rotationY = turn.value
            cameraDistance = 14 * density
        },
    ) {
        val face = displayedBack
        if (showBack && face != null) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) { backContent(face) }
        } else {
            front()
        }
    }
}

private const val FLIP_MS = 280
const val FLIP_STAGGER_MS = 70

val LocalDialEdit = staticCompositionLocalOf<DialEdit?> { null }

private const val ROLL_MS = 750L
private const val ROLL_QUARTERS = 6

/** Pip spots on a 3x3 grid (0..2, 0..2) for faces 1 to 6. */
private val PIPS =
    listOf(
        listOf(1 to 1),
        listOf(0 to 0, 2 to 2),
        listOf(0 to 0, 1 to 1, 2 to 2),
        listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2),
        listOf(0 to 0, 2 to 0, 1 to 1, 0 to 2, 2 to 2),
        listOf(0 to 0, 2 to 0, 0 to 1, 2 to 1, 0 to 2, 2 to 2),
    )

/**
 * The die: always a die, never explained. A tap rolls it (it tumbles through faces and lands), the face stays across
 * restarts, and its mood's mix plays at once; the mix is fetched while the die still tumbles.
 */
@Composable
fun DiceTile(env: HomeEnv, modifier: Modifier) {
    val store = remember { DialStore.get(env.viewModel.context) }
    val saved by store.dice.collectAsStateWithLifecycle()
    // the faces the die shows during a roll, one per quarter turn, ending on the one it lands on
    var path by remember { mutableStateOf(listOf<Int>()) }
    val spin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var rolling by remember { mutableStateOf(false) }
    val face = saved.takeIf { it in 1..6 } ?: 5
    val (tileGround, tileInk) = io.github.imaxray.arc.arc.dialTileColors()
    val tileCorner = io.github.imaxray.arc.arc.LocalArcCorners.current.tileDp
    val liquid = io.github.imaxray.arc.arc.LocalLiquidField.current
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .homeTile(
                    onClick = {
                        if (rolling || env.isListenTogetherGuest) return@homeTile
                        rolling = true
                        val landed = Random.nextInt(1, 7)
                        path = buildList {
                            add(face)
                            // every face differs from the one before it, and the last tumbling face isn't the landing one
                            repeat(ROLL_QUARTERS - 1) { i ->
                                add((1..6).filter { it != last() && (i < ROLL_QUARTERS - 2 || it != landed) }.random())
                            }
                            add(landed)
                        }
                        // the mix is fetched and played on the screen's scope, so scrolling the die away doesn't drop it
                        Usage.homeTap("dial:dice", null)
                        env.scope.launch {
                            val start = System.currentTimeMillis()
                            store.setDice(landed)
                            val mix = env.viewModel.diceMix(landed)
                            delay(ROLL_MS - (System.currentTimeMillis() - start))
                            when {
                                mix != null -> env.playerConnection.playQueue(YouTubeQueue(mix.playEndpoint ?: WatchEndpoint(playlistId = mix.id), titleOverride = env.viewModel.context.getString(R.string.arc_dice_mix)))
                                // offline or no moods on this account: something of the user's own, as the old random button did
                                else -> env.viewModel.getRandomItem()?.let(env::openYtItem)
                            }
                        }
                        scope.launch {
                            spin.snapTo(0f)
                            spin.animateTo(1f, tween(ROLL_MS.toInt(), easing = FastOutSlowInEasing))
                            rolling = false
                        }
                    },
                    glowCorner = DialCornerRadius,
                ).fillMaxSize()
                .vitaBubbleChrome(cornerDp = tileCorner, field = liquid, elevationDp = 8.dp)
                .clip(RoundedCornerShape(tileCorner))
                .background(tileGround),
    ) {
        val pip = tileGround
        val body = tileInk
        Box(
            Modifier
                .fillMaxSize(0.52f)
                .graphicsLayer {
                    val t = spin.value
                    rotationZ = t * ROLL_QUARTERS * 90f
                    // a hop: up and back while it turns
                    val hop = sin(t * Math.PI).toFloat()
                    scaleX = 1f + hop * 0.18f
                    scaleY = 1f + hop * 0.18f
                }.drawBehind {
                    val corner = size.minDimension * 0.22f
                    drawRoundRect(body, cornerRadius = CornerRadius(corner))
                    val cell = size.minDimension / 4f
                    val r = size.minDimension * 0.085f
                    // the face turns over each time the die passes a diagonal, so the landing face is already up for the last, slowest quarter
                    val shown = if (rolling && path.size == ROLL_QUARTERS + 1) path[((spin.value * ROLL_QUARTERS + 0.5f).toInt()).coerceIn(0, ROLL_QUARTERS)] else face
                    PIPS[shown - 1].forEach { (x, y) -> drawCircle(pip, r, Offset(cell * (x + 1), cell * (y + 1))) }
                },
        )
    }
}

/**
 * A pinned mood, dressed in its first mix's cover: tapped, the tiles nearest it turn over into its mixes; tapped
 * again, they turn back. While it's on, it wears a ring and a tick.
 */
@Composable
fun MoodTile(env: HomeEnv, mood: DialPanel.Mood, active: Boolean, loading: Boolean = false, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val homePage by env.viewModel.homePage.collectAsStateWithLifecycle()
    val hasChips = !homePage?.chips.isNullOrEmpty()
    val title = env.viewModel.resolveMood(mood.title, mood.params)?.title ?: mood.title
    val covers by env.viewModel.moodCovers.collectAsStateWithLifecycle()
    val cover = covers[mood.params ?: mood.title]
    LaunchedEffect(mood, hasChips) { env.viewModel.loadMoodCover(mood) }
    val tileCorner = LocalArcCorners.current.tileDp
    val liquid = LocalLiquidField.current
    val shape = RoundedCornerShape(tileCorner)
    val (tileGround, tileInk) = io.github.imaxray.arc.arc.dialTileColors()
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .homeTile(onClick = { env.viewModel.toggleDialMood(mood) }, cover = cover, glowCorner = DialCornerRadius)
                .fillMaxSize()
                .vitaBubbleChrome(cornerDp = tileCorner, field = liquid, elevationDp = 8.dp)
                .clip(shape)
                .background(tileGround),
    ) {
        if (cover != null) {
            val context = LocalContext.current
            val request =
                remember(context, cover) {
                    ImageRequest.Builder(context)
                        .data(cover.resize(360, 360))
                        .size(360, 360)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                }
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.6f)))))
        }
        Text(
            title.uppercase(),
            color = if (cover != null) Color.White else tileInk,
            fontSize = 17.sp,
            lineHeight = 19.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(8.dp),
        )
        if (active) {
            Box(Modifier.fillMaxSize().border(3.dp, colors.primary, shape))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).clip(CircleShape).background(colors.primary),
            ) {
                if (loading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = colors.onPrimary, modifier = Modifier.size(12.dp))
                } else {
                    Icon(painterResource(R.drawable.done), contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** Discover radio: new songs near one the user plays a lot, a different seed each tap. */
fun playDiscoverRadio(env: HomeEnv, seeds: List<String>) {
    if (env.isListenTogetherGuest) return
    val seed = seeds.randomOrNull() ?: return
    Usage.homeTap(Usage.listKey("RDATiXv$seed"), null)
    env.playerConnection.playQueue(YouTubeQueue(WatchEndpoint(videoId = seed, playlistId = "RDATiXv$seed")))
}

/**
 * A dial tile while the dial is edited: bobbing, asleep under a cover that takes a tap (opens [onTap]) or a hold and
 * drag (moves it; [onDrag] follows the finger's travel, null once let go, [onDrop] gets the final travel), with a minus
 * to take it off the dial. [shift] moves it while another tile is dragged.
 */
@Composable
fun DialEditCell(
    edit: DialEdit,
    index: Int,
    modifier: Modifier,
    onTap: () -> Unit,
    onRemove: (() -> Unit)?,
    onDrag: (Offset?) -> Unit,
    onDrop: (Offset) -> Unit,
    shift: () -> Offset,
    content: @Composable BoxScope.() -> Unit,
) {
    var drag by remember { mutableStateOf<Offset?>(null) }
    // the gestures below live as long as the cell, while the dial around them changes
    val tap by rememberUpdatedState(onTap)
    val drop by rememberUpdatedState(onDrop)
    val follow by rememberUpdatedState(onDrag)
    Box(
        modifier
            .graphicsLayer {
                val d = drag
                val t = edit.clock.longValue
                val moved = if (d == null) shift() else Offset.Zero
                // while dragged, the dial draws a floating copy above its pages instead
                alpha = if (d != null) 0f else 1f
                translationX = moved.x
                translationY = moved.y + if (t == 0L) 0f else sin(t / 1000f * 3.5f + index * 1.9f) * 1.5.dp.toPx()
                scaleX = 0.9f
                scaleY = 0.9f
            },
    ) {
        content()
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { drag = Offset.Zero },
                        onDragEnd = {
                            follow(null)
                            drag?.let(drop)
                            drag = null
                        },
                        onDragCancel = {
                            follow(null)
                            drag = null
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            drag = (drag ?: Offset.Zero) + amount
                            follow(drag)
                        },
                    )
                },
        )
        if (onRemove != null) {
            val colors = MaterialTheme.colorScheme
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .offset((-6).dp, (-6).dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.error)
                        .clickable(onClick = onRemove),
            ) {
                Icon(painterResource(R.drawable.remove), contentDescription = stringResource(R.string.arc_dial_remove), tint = colors.onError, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A free cell with nothing in it while editing: an outline to tap and fill. */
@Composable
fun EmptyDialCell(modifier: Modifier) {
    Box(modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(DialCornerRadius)))
}

/** What a tapped cell can become, plus pinning its item there and taking it off the dial. */
@Composable
fun DialCellSheet(
    env: HomeEnv,
    current: DialPanel?,
    itemTitle: String?,
    onPin: (() -> Unit)?,
    onPut: (DialPanel?) -> Unit,
    onRemove: (() -> Unit)?,
    size: Int = 1,
    maxSize: Int = 1,
    onSize: ((Int) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        if (itemTitle != null) CapsLabel(itemTitle, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        onPin?.let { SheetRow(stringResource(if (current is DialPanel.Item) R.string.arc_dial_unpin else R.string.arc_dial_pin_here), R.drawable.ic_push_pin, it) }
        onRemove?.let { SheetRow(stringResource(R.string.arc_dial_remove), R.drawable.remove, it) }
        if (onSize != null && maxSize > 1) {
            CapsLabel(stringResource(R.string.arc_dial_size), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                (1..maxSize).forEach { span ->
                    FilterChip(selected = span == size, onClick = { if (span != size) onSize(span) }, label = { Text("$span × $span") })
                }
            }
        }
        CapsLabel(stringResource(R.string.arc_dial_put_here), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (current != null && current !is DialPanel.Item) SheetRow(stringResource(R.string.arc_dial_changing), R.drawable.shuffle) { onPut(null) }
        if (current != DialPanel.Continue) SheetRow(stringResource(R.string.arc_home_continue), R.drawable.play) { onPut(DialPanel.Continue) }
        if (current != DialPanel.Dice) SheetRow(stringResource(R.string.arc_dial_dice), R.drawable.casino) { onPut(DialPanel.Dice) }
        if (current != DialPanel.Radio) SheetRow(stringResource(R.string.arc_dial_radio), R.drawable.radio) { onPut(DialPanel.Radio) }
        if (current != DialPanel.Plus) SheetRow(stringResource(R.string.arc_dial_plus), R.drawable.add) { onPut(DialPanel.Plus) }
        if (current != DialPanel.Moods) SheetRow(stringResource(R.string.mood_and_genres), R.drawable.discover_tune) { onPut(DialPanel.Moods) }
        env.viewModel.moodChips().forEach { chip ->
            val mood = DialPanel.Mood(chip.title, chip.endpoint?.params)
            if (current != mood) SheetRow(stringResource(R.string.arc_dial_mood) + ": " + chip.title, R.drawable.discover_tune) { onPut(mood) }
        }
    }
}

@Composable
private fun SheetRow(title: String, icon: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp),
    )
}
