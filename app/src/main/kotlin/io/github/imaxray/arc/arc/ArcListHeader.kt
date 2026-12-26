package io.github.imaxray.arc.arc

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.datastore.preferences.core.booleanPreferencesKey
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.imaxray.arc.LocalNavController
import io.github.imaxray.arc.R
import io.github.imaxray.arc.innertube.models.PlaylistItem
import io.github.imaxray.arc.ui.utils.resize
import io.github.imaxray.arc.utils.rememberPreference
import kotlin.math.max
import kotlin.math.roundToInt

/** Off: covers stand beside the title like cases on a shelf. On: they run edge to edge under it. A tap switches. */
val ArcListCoverBandKey = booleanPreferencesKey("arcListCoverBand")

private const val MAX_COVERS = 7
private val Margin = 16.dp
private val FrontCover = 104.dp
private val OnlyCover = 144.dp
private val SpineWidth = 12.dp
private val SpineGap = 2.dp
private val BandHeight = 96.dp

/** The list's [own] cover in front, then its songs' covers in order, each picture once. */
internal fun listCovers(own: String?, songs: List<String?>): List<String> =
    (sequenceOf(own) + songs.asSequence()).filterNotNull().filter { it.isNotBlank() }.distinct().take(MAX_COVERS).toList()

/** The artist with the most songs here, if there are several artists and one of them has more than a single song. */
internal fun mostHeard(artists: List<String>): String? {
    val counts = artists.groupingBy { it }.eachCount()
    return counts.maxByOrNull { it.value }?.takeIf { counts.size > 1 && it.value > 1 }?.key
}

/** "35 min, 13 artists, most by Graham Kartna"; [artists] has one entry per song and artist. */
@Composable
fun listLine(seconds: Int, artists: List<String>): String {
    val names = remember(artists) { artists.distinct() }
    val most = remember(artists) { mostHeard(artists) }
    return listOfNotNull(
        lengthText(seconds),
        if (names.size == 1) names.first() else names.size.takeIf { it > 1 }?.let { pluralStringResource(R.plurals.n_artist, it, it) },
        most?.let { stringResource(R.string.arc_list_most_by, it) },
    ).joinToString(", ")
}

@Composable
fun lengthText(seconds: Int): String? {
    val minutes = (seconds / 60f).roundToInt()
    return when {
        seconds <= 0 -> null
        minutes < 60 -> stringResource(R.string.arc_list_minutes, minutes.coerceAtLeast(1))
        else -> stringResource(R.string.arc_list_hours, minutes / 60, minutes % 60)
    }
}

/**
 * The top of every playlist and album: the name with its covers, one big thin number, one plain line, and the buttons
 * at thumb height. [onSave] puts Save where Shuffle otherwise is, for lists that aren't yours yet.
 */
@Composable
fun ArcListHeader(
    title: String,
    covers: List<String>,
    count: Int,
    countLabel: String,
    line: String,
    onPlay: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    onShuffle: () -> Unit = {},
    saved: Boolean = false,
    onSave: (() -> Unit)? = null,
    onlyCoverModifier: Modifier = Modifier,
    byline: (@Composable () -> Unit)? = null,
    description: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    CoverLayout(
        covers = covers,
        onlyCoverModifier = onlyCoverModifier,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        title = {
            Column {
                Text(
                    title,
                    style = ArcType.PageTitle,
                    color = colors.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                byline?.let {
                    Spacer(Modifier.height(8.dp))
                    it()
                }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = Margin)) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(count.toString(), style = ArcType.SectionNumeral, color = colors.onSurface, modifier = Modifier.alignByBaseline())
                CapsLabel(countLabel, Modifier.alignByBaseline())
            }
            if (line.isNotEmpty()) {
                Text(line, style = ArcType.Body, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            description?.let {
                Spacer(Modifier.height(8.dp))
                it()
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 440.dp)) {
                if (onSave != null) {
                    Pill(stringResource(if (saved) R.string.arc_saved else R.string.arc_save), false, onSave, Modifier.weight(1f)) {
                        SaveIcon(saved, Modifier.size(22.dp))
                    }
                } else {
                    Pill(stringResource(R.string.shuffle), false, onShuffle, Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.shuffle), contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                }
                Pill(stringResource(R.string.play), true, onPlay, Modifier.weight(1.4f)) {
                    Icon(painterResource(R.drawable.play), contentDescription = null, modifier = Modifier.size(22.dp))
                }
                Surface(onClick = onMore, shape = CircleShape, color = colors.surfaceContainerHigh, modifier = Modifier.size(52.dp).tapBounce()) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.more_vert), contentDescription = stringResource(R.string.more_options))
                    }
                }
            }
        }
    }
}

/**
 * Lays the title and [below] out around the covers, and slides each cover between its two places when the style
 * switches. The front cover stays at the right in both, so nothing crosses over. A single cover always stays whole.
 */
@Composable
private fun CoverLayout(
    covers: List<String>,
    onlyCoverModifier: Modifier,
    title: @Composable () -> Unit,
    modifier: Modifier,
    below: @Composable () -> Unit,
) {
    val (bandChosen, setBand) = rememberPreference(ArcListCoverBandKey, false)
    val band = bandChosen && covers.size > 1
    // animateItem's own spring, so the header's lower half and the list's rows travel as one
    val spread by animateFloatAsState(if (band) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "coverSpread")
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val frontCorner = LocalArcCorners.current.tileDp / 2
    val ground = MaterialTheme.colorScheme.surfaceContainerHigh
    val pixels = if (covers.size == 1) 544 else 360
    Layout(
        modifier = modifier,
        content = {
            title()
            below()
            covers.forEachIndexed { i, url ->
                AsyncImage(
                    model = remember(url, pixels) { ImageRequest.Builder(context).data(url.resize(pixels, pixels)).size(pixels).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        (if (covers.size == 1) onlyCoverModifier else Modifier)
                            .graphicsLayer {
                                shape = RoundedCornerShape((if (i == 0) frontCorner else 3.dp) * (1f - spread).coerceIn(0f, 1f))
                                clip = true
                            }.background(ground),
                )
            }
            if (covers.isEmpty()) {
                Box(Modifier.clip(RoundedCornerShape(frontCorner)).background(ground), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.queue_music), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                }
            } else if (covers.size > 1) {
                Box(
                    Modifier.clickable(interactionSource = null, indication = null, onClickLabel = stringResource(R.string.arc_list_cover_switch)) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        setBand(!bandChosen)
                    },
                )
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val margin = Margin.roundToPx()
        val count = max(covers.size, 1)
        val grow = if (width >= 720.dp.roundToPx()) 1.5f else 1f
        val front = ((if (count == 1) OnlyCover else FrontCover) * grow).roundToPx()
        val spine = (SpineWidth * grow).roundToPx()
        val step = spine + SpineGap.roundToPx()
        val shelf = front + (count - 1) * step
        val titleWidth = width - 2 * margin - if (band) 0 else shelf + 12.dp.roundToPx()
        val titleBox = measurables[0].measure(Constraints(maxWidth = titleWidth.coerceAtLeast(0)))

        val lower = measurables[1].measure(Constraints.fixedWidth(width))

        val shelfHeight = max(titleBox.height, front)
        val bandTop = titleBox.height + 16.dp.roundToPx()
        val bandHeight = bandTop + BandHeight.roundToPx()
        val height = lerp(shelfHeight, bandHeight, spread)
        val top = lerp(shelfHeight - front, bandTop, spread)

        // right edges of cover i on the shelf and in the band; sharing them keeps neighbours free of seams
        fun right(i: Int): Float {
            val onShelf = width - margin - if (i == 0) 0 else front + SpineGap.roundToPx() + (i - 1) * step
            return lerp(onShelf.toFloat(), width - i * width / count.toFloat(), spread)
        }
        val boxes =
            (0 until count).map { i ->
                val right = right(i).roundToInt()
                val onShelf = if (i == 0) front else spine
                val left = (right(i) - lerp(onShelf.toFloat(), width / count.toFloat(), spread)).roundToInt()
                left to measurables[2 + i].measure(Constraints.fixed((right - left).coerceAtLeast(0), (height - top).coerceAtLeast(0)))
            }
        val left = boxes.last().first
        val touch = measurables.getOrNull(2 + count)?.measure(Constraints.fixed((width - left).coerceAtLeast(0), (height - top).coerceAtLeast(0)))
        // takes its final height at once; the rows below glide there by themselves
        layout(width, (if (band) bandHeight else shelfHeight) + lower.height) {
            lower.place(0, height)
            titleBox.place(margin, lerp(shelfHeight - titleBox.height, 0, spread))
            boxes.forEach { (x, box) -> box.place(x, top) }
            touch?.place(left, top)
        }
    }
}

/** Who made a playlist, linking to their page. */
@Composable
fun PlaylistByline(playlist: PlaylistItem) {
    val author = playlist.author ?: return
    val navController = LocalNavController.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.clickable(enabled = author.id != null) { navController.navigate("artist/${author.id}") },
    ) {
        playlist.authorAvatarUrl?.let {
            AsyncImage(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape))
        }
        Text(author.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The header already shows the title large; the bar's copy fades in once that one has scrolled away. */
@Composable
fun rememberBarTitleAlpha(state: LazyListState): State<Float> {
    val shown by remember(state) {
        derivedStateOf {
            val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
            state.firstVisibleItemIndex > 0 ||
                (first != null && (first.key == "empty_placeholder" || state.firstVisibleItemScrollOffset > first.size * 0.6f))
        }
    }
    return animateFloatAsState(if (shown) 1f else 0f, label = "barTitle")
}

@Composable
private fun Pill(label: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier, icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(LocalArcCorners.current.pillDp),
        color = if (filled) colors.onSurface else colors.surfaceContainerHigh,
        contentColor = if (filled) colors.surface else colors.onSurface,
        modifier = modifier.height(52.dp).tapBounce(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            icon()
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** The top of a page that sorts or lists what was put aside: a big count with the page's name beside it. */
@Composable
fun CountTitle(count: Int, label: String, title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.Bottom, modifier = modifier) {
        Text(count.toString(), style = ArcType.DisplayHero)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(bottom = 12.dp)) {
            CapsLabel(label)
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun CapsLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = ArcType.CapsLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = modifier,
    )
}
