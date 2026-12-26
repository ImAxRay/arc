package io.github.imaxray.arc.arc.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.arc.CircleGlowCorner
import io.github.imaxray.arc.arc.GlowArea
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.imaxray.arc.arc.LetterCover
import io.github.imaxray.arc.arc.LocalArcCorners
import io.github.imaxray.arc.arc.LocalLiquidField
import io.github.imaxray.arc.arc.LocalTiltEye
import io.github.imaxray.arc.arc.RecessedCover
import io.github.imaxray.arc.arc.TrackHorizontalWaterFlow
import io.github.imaxray.arc.arc.rememberVisualsStill
import io.github.imaxray.arc.arc.vitaBubbleChrome
import io.github.imaxray.arc.innertube.models.YTItem
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.ListItemHeight
import io.github.imaxray.arc.constants.ThumbnailCornerRadius
import io.github.imaxray.arc.db.entities.Album
import io.github.imaxray.arc.db.entities.Artist
import io.github.imaxray.arc.db.entities.LocalItem
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.ui.component.AlbumGridItem
import io.github.imaxray.arc.ui.component.ArtistGridItem
import io.github.imaxray.arc.ui.component.SongGridItem
import io.github.imaxray.arc.ui.component.SongListItem
import io.github.imaxray.arc.ui.component.YouTubeGridItem
import io.github.imaxray.arc.ui.menu.AlbumMenu
import io.github.imaxray.arc.ui.menu.ArtistMenu
import io.github.imaxray.arc.ui.utils.SnapLayoutInfoProvider
import io.github.imaxray.arc.ui.utils.resize

val HomeRowPadding @Composable get() = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues()

@Composable
fun HomeYtGridItem(env: HomeEnv, item: YTItem) {
    YouTubeGridItem(
        item = item,
        isActive = env.isActive(item.id),
        isPlaying = env.isPlaying.value,
        coroutineScope = env.scope,
        thumbnailRatio = 1f,
        modifier = Modifier.homeTile(onClick = { env.openYtItem(item) }, onLongClick = { env.showYtItemMenu(item) }, cover = item.thumbnail, glowArea = GlowArea.Cover),
    )
}

/** One side-scrolling row of YouTube items. */
@Composable
fun HomeYtRow(env: HomeEnv, items: List<YTItem>, keyPrefix: String) {
    val rowState = rememberLazyListState()
    TrackHorizontalWaterFlow(rowState)
    LazyRow(state = rowState, contentPadding = HomeRowPadding) {
        items(items.distinctBy { it.id }, key = { "${keyPrefix}_${it.id}" }) { HomeYtGridItem(env, it) }
    }
}

@Composable
fun HomeLocalGridItem(env: HomeEnv, item: LocalItem) {
    when (item) {
        is Song ->
            SongGridItem(
                song = item,
                modifier = Modifier.homeTile(onClick = { env.playSong(item) }, onLongClick = { env.showSongMenu(item) }, cover = item.thumbnailUrl, glowArea = GlowArea.Cover).fillMaxWidth(),
                isActive = item.id == env.mediaMetadata.value?.id,
                isPlaying = env.isPlaying.value,
            )

        is Album ->
            AlbumGridItem(
                album = item,
                isActive = item.id == env.mediaMetadata.value?.album?.id,
                isPlaying = env.isPlaying.value,
                coroutineScope = env.scope,
                modifier =
                    Modifier
                        .homeTile(
                            onClick = { env.navController.navigate("album/${item.id}") },
                            onLongClick = { env.menuState.show { AlbumMenu(originalAlbum = item, onDismiss = env.menuState::dismiss) } },
                            cover = item.thumbnailUrl,
                            glowArea = GlowArea.Cover,
                        ).fillMaxWidth(),
            )

        is Artist ->
            ArtistGridItem(
                artist = item,
                modifier =
                    Modifier
                        .homeTile(
                            onClick = { env.navController.navigate("artist/${item.id}") },
                            onLongClick = { env.menuState.show { ArtistMenu(originalArtist = item, coroutineScope = env.scope, onDismiss = env.menuState::dismiss) } },
                            cover = item.thumbnailUrl,
                            glowArea = GlowArea.Cover,
                            glowCorner = CircleGlowCorner,
                        ).fillMaxWidth(),
            )

        is Playlist -> {}
    }
}

/** Library songs as rows in a side-scrolling grid that snaps to a column, as in Quick picks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeSongRows(env: HomeEnv, songs: List<Song>, rows: Int) {
    val gridState = rememberLazyGridState()
    TrackHorizontalWaterFlow(gridState)
    // keyed on ids: a like or download re-emits the list but must not throw the grid back to the start
    LaunchedEffect(songs.map { it.id }) { gridState.scrollToItem(0) }
    val factor = env.rowGridFactor
    val snap =
        remember(gridState, factor) {
            SnapLayoutInfoProvider(lazyGridState = gridState, positionInLayout = { layoutSize, itemSize -> layoutSize * factor / 2f - itemSize / 2f })
        }
    LazyHorizontalGrid(
        state = gridState,
        rows = GridCells.Fixed(rows),
        flingBehavior = rememberSnapFlingBehavior(snap),
        contentPadding = HomeRowPadding,
        modifier = Modifier.fillMaxWidth().height(ListItemHeight * rows),
    ) {
        items(songs.distinctBy { it.id }, key = { it.id }) { song ->
            HomeSongRow(env, song, Modifier.width(env.width * factor))
        }
    }
}

/** One library song as a floating 3D pill row, read from the database so likes and downloads stay current. */
@Composable
fun HomeSongRow(env: HomeEnv, song: Song, modifier: Modifier = Modifier) {
    val live by remember(env.database, song.id) { env.database.song(song.id) }.collectAsStateWithLifecycle(initialValue = song)
    val shown = live ?: song
    val pillCorner = LocalArcCorners.current.pillDp
    val liquid = LocalLiquidField.current
    SongListItem(
        song = shown,
        showInLibraryIcon = true,
        isActive = shown.id == env.mediaMetadata.value?.id,
        isPlaying = env.isPlaying.value,
        isSwipeable = false,
        trailingContent = {
            IconButton(onClick = { env.showSongMenu(shown) }) {
                Icon(painterResource(R.drawable.more_vert), contentDescription = null)
            }
        },
        modifier =
            modifier
                .padding(horizontal = 5.dp, vertical = 3.dp)
                .homeTile(
                    onClick = { env.playSong(shown) },
                    onLongClick = { env.showSongMenu(shown) },
                    cover = shown.thumbnailUrl,
                    glowCorner = pillCorner,
                )
                .vitaBubbleChrome(cornerDp = pillCorner, field = liquid, elevationDp = 3.dp, subtle = true)
                .clip(RoundedCornerShape(pillCorner))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                .pullStart(coverPull(pillCorner)),
    )
}

/**
 * How far to move a row's content left inside its pill. A list row sets its cover 14dp in, while the pill leaves 5dp
 * above and below it; the cover moves in to 5dp too, or less far where the pill's round corner would clip it.
 */
private fun coverPull(corner: Dp): Dp {
    val gap = 5f
    val r = corner.value.coerceAtMost(29f)
    val inset = if (r <= gap) gap else maxOf(gap, r - kotlin.math.sqrt(r * r - (r - gap) * (r - gap)))
    return (14f - inset).coerceAtLeast(0f).dp
}

private fun Modifier.pullStart(by: Dp) =
    layout { measurable, constraints ->
        val pull = by.roundToPx()
        if (!constraints.hasBoundedWidth) return@layout measurable.measure(constraints).run { layout(width, height) { place(0, 0) } }
        val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + pull, maxWidth = constraints.maxWidth + pull))
        layout(placeable.width - pull, placeable.height) { placeable.place(-pull, 0) }
    }

/**
 * Songs that aren't already on the speed dial above, so Home rarely shows one twice. A big dial can hold nearly all of a
 * module's songs; then the module keeps them all, the ones off the dial first, rather than go empty.
 */
@Composable
internal fun List<Song>?.notOnDial(env: HomeEnv): List<Song> {
    val dial by env.viewModel.dialShownIds.collectAsStateWithLifecycle()
    return remember(this, dial) {
        val songs = orEmpty().distinctBy { it.id }
        val off = songs.filterNot { it.id in dial }
        if (off.size >= MIN_OFF_DIAL) off else off + songs.filter { it.id in dial }
    }
}

private const val MIN_OFF_DIAL = 6
private const val STATE_MS = 260

@Composable
internal fun PickCard(
    label: String,
    title: String,
    subtitle: String?,
    thumbnail: String?,
    modifier: Modifier = Modifier,
    big: Boolean = false,
    meta: String? = null,
    artist: String = "",
    dimmed: Boolean = false,
) {
    val still = rememberVisualsStill()
    val dim by animateFloatAsState(if (dimmed) 0.35f else 0f, if (still) snap() else tween(STATE_MS), label = "dim")
    val tileCorner = LocalArcCorners.current.tileDp
    val liquid = LocalLiquidField.current
    val shape = RoundedCornerShape(tileCorner)
    Box(
        modifier
            .vitaBubbleChrome(cornerDp = tileCorner, field = liquid, elevationDp = 9.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        if (thumbnail.isNullOrBlank()) {
            LetterCover(title, artist)
        } else {
            AsyncImage(
                model = thumbnail.resize(if (big) 720 else 360, if (big) 720 else 360),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.fillMaxSize().drawBehind { if (dim > 0f) drawRect(Color.Black, alpha = dim) })
        // a dark fade under the words only, drawn once
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f)),
                    topLeft = Offset.Zero,
                    size = size,
                )
            },
        )
        Column(Modifier.align(Alignment.BottomStart).padding(if (big) 12.dp else 8.dp)) {
            AnimatedContent(
                label,
                transitionSpec = {
                    if (still) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(STATE_MS)) + slideInVertically(tween(STATE_MS)) { it / 2 } togetherWith fadeOut(tween(STATE_MS / 2))
                    }
                },
                label = "label",
            ) {
                Text(
                    it.uppercase(),
                    style = io.github.imaxray.arc.arc.ArcType.CapsLabel,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                title,
                fontSize = if (big) 18.sp else 12.sp,
                lineHeight = if (big) 22.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row {
                val quiet = Color.White.copy(alpha = 0.85f)
                if (subtitle != null) {
                    Text(subtitle, Modifier.weight(1f, fill = false).alignByBaseline(), fontSize = 12.sp, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // keeps the last words while they fade out
                var shownMeta by remember { mutableStateOf(meta) }
                if (meta != null) shownMeta = meta
                AnimatedVisibility(
                    visible = meta != null,
                    modifier = Modifier.alignByBaseline(),
                    enter = if (still) EnterTransition.None else fadeIn(tween(STATE_MS)),
                    exit = if (still) ExitTransition.None else fadeOut(tween(STATE_MS)),
                ) {
                    val line =
                        androidx.compose.ui.text.buildAnnotatedString {
                            if (subtitle != null) append(" · ")
                            pushStyle(io.github.imaxray.arc.arc.ArcType.Telemetry.toSpanStyle())
                            append(shownMeta.orEmpty())
                        }
                    Text(line, fontSize = 12.sp, color = quiet, maxLines = 1)
                }
            }
        }
    }
}
