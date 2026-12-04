package com.metrolist.music.arc

import android.net.Uri
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.metrolist.music.LocalNavController
import com.metrolist.music.LocalPlayerAwareWindowInsets
import com.metrolist.music.utils.rememberPreference
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.hct.Hct
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.ui.theme.extractThemeColor
import com.metrolist.music.utils.makeTimeString
import io.github.imaxray.arc.library.QualityTier
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class TierLook(
    val accent: Color,
    val ink: Color,
    val glowAlpha: Float,
    val borderAlpha: Float,
)

@Composable
private fun QualityTier.look(): TierLook {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (this) {
        QualityTier.HI_RES ->
            TierLook(
                accent = if (dark) Color(0xFFF0B849) else Color(0xFFD49212),
                ink = if (dark) Color(0xFFF6C867) else Color(0xFF8C5B00),
                glowAlpha = if (dark) 0.26f else 0.16f,
                borderAlpha = if (dark) 0.34f else 0.28f,
            )
        QualityTier.LOSSLESS ->
            TierLook(
                accent = if (dark) Color(0xFFE36096) else Color(0xFFC93472),
                ink = if (dark) Color(0xFFF084AF) else Color(0xFF9F1D56),
                glowAlpha = if (dark) 0.20f else 0.13f,
                borderAlpha = if (dark) 0.28f else 0.22f,
            )
        QualityTier.HIGH ->
            TierLook(
                accent = if (dark) Color(0xFF4BB5E3) else Color(0xFF1A87B8),
                ink = if (dark) Color(0xFF77CAEE) else Color(0xFF0D648C),
                glowAlpha = if (dark) 0.14f else 0.09f,
                borderAlpha = if (dark) 0.22f else 0.18f,
            )
        QualityTier.STANDARD ->
            TierLook(
                accent = MaterialTheme.colorScheme.outlineVariant,
                ink = MaterialTheme.colorScheme.onSurfaceVariant,
                glowAlpha = 0f,
                borderAlpha = if (dark) 0.30f else 0.45f,
            )
    }
}

/**
 * Smooth outer halo contained entirely within [inset] around the card, windowed to zero alpha before the outer box
 * edges so scrolling, alpha transitions, and adjacent grid cells never clip or cut off the glow.
 */
@Composable
private fun Modifier.containedCardGlow(
    color: Color,
    strength: () -> Float,
    corner: Dp,
    inset: Dp,
): Modifier {
    val shader = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) CardGlowShader() else null }
    val blurPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val lastRadius = remember { floatArrayOf(-1f) }
    return drawBehind {
        val alpha = strength().coerceIn(0f, 1f)
        if (alpha <= 0.005f) return@drawBehind
        val padPx = inset.toPx()
        val cardW = (size.width - padPx * 2f).coerceAtLeast(1f)
        val cardH = (size.height - padPx * 2f).coerceAtLeast(1f)
        val cornerPx = min(corner.toPx(), min(cardW, cardH) / 2f)
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.set(
                centerX = size.width / 2f,
                centerY = size.height / 2f,
                halfW = cardW / 2f,
                halfH = cardH / 2f,
                corner = cornerPx,
                spread = padPx,
                strength = alpha,
                tint = color,
            )
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, shader.paint) }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val radius = (padPx * 0.62f).coerceAtLeast(1f)
            if (radius != lastRadius[0]) {
                blurPaint.maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
                lastRadius[0] = radius
            }
            blurPaint.color = color.copy(alpha = alpha * 0.85f).toArgb()
            drawIntoCanvas {
                it.nativeCanvas.drawRoundRect(
                    padPx,
                    padPx,
                    size.width - padPx,
                    size.height - padPx,
                    cornerPx,
                    cornerPx,
                    blurPaint,
                )
            }
        } else {
            drawRect(
                brush =
                    Brush.radialGradient(
                        0f to color.copy(alpha = alpha * 0.7f),
                        1f to Color.Transparent,
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = maxOf(size.width, size.height) * 0.52f,
                    ),
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class CardGlowShader {
    private val shader = RuntimeShader(CARD_GLOW_AGSL)
    val paint = Paint().apply { shader = this@CardGlowShader.shader }

    fun set(
        centerX: Float,
        centerY: Float,
        halfW: Float,
        halfH: Float,
        corner: Float,
        spread: Float,
        strength: Float,
        tint: Color,
    ) {
        shader.setFloatUniform("rectCenter", centerX, centerY)
        shader.setFloatUniform("rectHalf", halfW, halfH)
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("spread", spread)
        shader.setFloatUniform("strength", strength)
        shader.setColorUniform("tint", tint.toArgb())
    }
}

private const val CARD_GLOW_AGSL = """
uniform float2 rectCenter;
uniform float2 rectHalf;
uniform float corner;
uniform float spread;
uniform float strength;
layout(color) uniform half4 tint;

float sdRR(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 frag) {
    float d = sdRR(frag - rectCenter, rectHalf, corner);
    float t = clamp(d / max(spread, 1.0), 0.0, 1.0);
    // Smooth exponential falloff windowed cleanly to 0 at the outer box edge
    float falloff = exp(-t * 3.4) * (1.0 - t * t);
    float a = clamp(falloff * strength, 0.0, 1.0);
    return half4(tint.rgb * a, a);
}
"""

private fun playDropCue(context: Context) {
    runCatching {
        val afd = context.resources.openRawResourceFd(R.raw.arc_new_songs_drop) ?: return
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setVolume(0.8f, 0.8f)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { player, _, _ ->
                player.release()
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            runCatching { afd.close() }
            runCatching { mp.release() }
        }
    }
}

private fun sourceLabel(source: NewSongs.Source) = when (source) {
    NewSongs.Source.PHONE -> R.string.arc_source_phone
    NewSongs.Source.DRIVE -> R.string.arc_source_drive
    NewSongs.Source.UNTITLED -> R.string.arc_untitled
}

private fun noticeLabel(source: NewSongs.Source) = when (source) {
    NewSongs.Source.PHONE -> R.string.arc_new_from_phone
    NewSongs.Source.DRIVE -> R.string.arc_new_from_drive
    NewSongs.Source.UNTITLED -> R.string.arc_new_from_untitled
}

private object CoverTints {
    private val seen = LruCache<String, Color>(128)

    fun cached(url: String): Color? = seen.get(url)

    suspend fun load(context: Context, url: String): Color? =
        withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context).data(url).size(64, 64).allowHardware(false).build()
            val bitmap = runCatching { context.imageLoader.execute(request).image?.toBitmap() }.getOrNull() ?: return@withContext null
            bitmap.extractThemeColor().also { seen.put(url, it) }
        }
}

/** A ground washed in the cover's own colour, toned for the theme; no cover keeps the plain surface. */
@Composable
private fun coverGround(url: String?): Brush {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val seed by produceState(url?.let(CoverTints::cached), url) {
        if (url != null && value == null) value = CoverTints.load(context, url)
    }
    val hct = seed?.let { Hct.fromInt(it.toArgb()) }
    val chroma = (hct?.chroma ?: 0.0).coerceAtMost(if (dark) 34.0 else 30.0)
    val from = hct?.let { Color(Hct.from(it.hue, chroma, if (dark) 28.0 else 85.0).toInt()) } ?: colors.surfaceContainerHigh
    val to = hct?.let { Color(Hct.from(it.hue, chroma * 0.55, if (dark) 15.0 else 94.0).toInt()) } ?: colors.surfaceContainerHigh
    val a by animateColorAsState(from, label = "coverGroundFrom")
    val b by animateColorAsState(to, label = "coverGroundTo")
    return remember(a, b) { Brush.linearGradient(listOf(a, b)) }
}

/** Songs of one album share a cover, so they share a card; songs without one group by where they came from. */
private fun groupKey(drop: NewSongs.DropSong): String {
    val song = drop.song.song
    return song.albumId
        ?: song.albumName?.takeIf { it.isNotBlank() }?.let { "name:$it" }
        ?: song.thumbnailUrl?.takeIf { it.isNotBlank() }
        ?: "source:${drop.source}"
}

/**
 * The new-songs notice on Home: one card per album, each in its cover's colour, stacked so they take the room of one.
 * The chip unfolds the stack. Plays the drop cue once when new songs first appear on a resumed Home screen.
 */
@Composable
fun NewSongsNotice() {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val entries by NewSongs.entries.collectAsStateWithLifecycle()
    val noticed = remember(entries) { NewSongs.noticed(entries) }
    val unannounced = remember(entries) { NewSongs.unannounced(entries) }
    // Home drops this item when scrolled far away; the last cards show at once when it comes back
    // the list behind the cards keeps played songs, so they're loaded here too and only the unplayed get cards
    val kept = remember(entries) { NewSongs.kept(entries) }
    val loaded by produceState(noticeCache.filter { it.song.id in kept }, kept) {
        value = NewSongs.load(context, database, kept).also { noticeCache = it }
    }
    val songs = remember(loaded, noticed) { loaded.filter { it.song.id in noticed } }
    val navController = LocalNavController.current
    val swipeStack by rememberPreference(ArcNewSwipeStackKey, true)
    // swiped cards leave the layout at once, so the ones below move up while they fly off
    var gone by remember { mutableStateOf(emptySet<String>()) }
    var leaving by remember { mutableStateOf(emptySet<String>()) }
    var stackLeaving by remember { mutableStateOf(false) }
    fun drop(keys: Collection<String>, ids: Collection<String>) {
        gone = gone + keys
        leaving = leaving + keys
        scope.launch(Dispatchers.IO) { NewSongs.drop(context, ids) }
    }

    LaunchedEffect(songs, unannounced, lifecycle) {
        if (songs.isNotEmpty() && unannounced.isNotEmpty() && lifecycle == Lifecycle.State.RESUMED) {
            val toAnnounce = songs.map { it.song.id }.filter { it in unannounced }
            if (toAnnounce.isNotEmpty()) {
                withContext(Dispatchers.IO) { NewSongs.markAnnounced(context, toAnnounce) }
                playDropCue(context)
            }
        }
    }

    val all = remember(songs) { songs.groupBy(::groupKey) }
    val groups = remember(all, gone) { all.filterKeys { it !in gone }.values.toList() }
    val drawn = remember(all, gone, leaving) { all.filterKeys { it !in gone || it in leaving }.values.toList() }
    var unfolded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(groups.size) { if (groups.size < 2) unfolded = false }
    val unfold by animateFloatAsState(if (unfolded) 1f else 0f, ArcMotion.landing(), label = "noticeUnfold")
    val count by animateFloatAsState(groups.size.toFloat(), slotSpring, label = "noticeCount")
    val presence by animateFloatAsState(if (groups.isEmpty()) 0f else 1f, slotSpring, label = "noticePresence")
    // the folded stack moves as one under the finger when it is swiped away whole
    val stack = remember { Animatable(0f) }
    val wholeStack = stackLeaving || (swipeStack && !unfolded && groups.size > 1)
    if (drawn.isEmpty()) return

    val glowInset = 10.dp
    val cardHeight = 76.dp
    val slotHeight = cardHeight + glowInset * 2
    val gap = 10.dp
    val step = 9.dp
    val stackInset = 12.dp
    val shown = drawn.size

    Box(
        Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp - glowInset,
                end = 16.dp - glowInset,
                top = 2.dp * presence,
                bottom = (if (shown > 1) 18.dp else 6.dp) * presence,
            ).height(lerp(slotHeight + step * (count - 1).coerceIn(0f, 2f), slotHeight + (cardHeight + gap) * (count - 1).coerceAtLeast(0f), unfold) * presence),
    ) {
        drawn.forEach { group ->
            val groupKey = groupKey(group.first())
            key(groupKey) {
                val isLeaving = groupKey in gone
                // a leaving card keeps the slot it was swiped from
                val lastSlot = remember { intArrayOf(0) }
                if (!isLeaving) lastSlot[0] = groups.indexOf(group)
                val i = lastSlot[0]
                // cards below a swiped one slide up into its place
                val at by animateFloatAsState(i.toFloat(), slotSpring, label = "noticeSlot")
                val level = at.coerceAtMost(2f)
                NoticeCard(
                    group = group,
                    cardHeight = cardHeight,
                    glowInset = glowInset,
                    live = !isLeaving && (i == 0 || unfolded),
                    shared = if (wholeStack) stack else null,
                    dim = { lerp(1f - 0.45f * level, 1f, unfold) },
                    onOpen = {
                        if (i == 0 || unfolded) {
                            navController.navigate("arc/new_songs?start=${Uri.encode(groupKey)}")
                        } else {
                            unfolded = true
                        }
                    },
                    onDismiss = {
                        if (wholeStack) {
                            stackLeaving = true
                            drop(groups.map { groupKey(it.first()) }, groups.flatten().map { it.song.id })
                        } else {
                            drop(listOf(groupKey), group.map { it.song.id })
                        }
                    },
                    onGone = {
                        if (stackLeaving) {
                            leaving = emptySet()
                            scope.launch {
                                withFrameNanos { }
                                stack.snapTo(0f)
                                stackLeaving = false
                            }
                        } else {
                            leaving = leaving - groupKey
                        }
                    },
                    modifier =
                        Modifier
                            .zIndex(if (isLeaving && !stackLeaving) 1f else -i.toFloat())
                            .graphicsLayer {
                                translationY = lerp((step * level).toPx(), ((cardHeight + gap) * at).toPx(), unfold)
                                val narrowed = 1f - 2f * stackInset.toPx() * level / size.width.coerceAtLeast(1f)
                                scaleX = lerp(narrowed, 1f, unfold)
                                scaleY = scaleX
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                // the card coming up from behind the stack fades in as it takes the third place
                                alpha = lerp((3f - at).coerceIn(0f, 1f), 1f, unfold)
                            },
                )
            }
        }
        if (shown > 1 && (groups.size > 1 || stackLeaving)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 6.dp)
                        .zIndex(1f)
                        .graphicsLayer {
                            // leaves with the stack when it is swiped away whole
                            if (wholeStack) {
                                translationX = stack.value
                                alpha = 1f - (abs(stack.value) / 360.dp.toPx()).coerceIn(0f, 1f)
                            }
                        }.clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { unfolded = !unfolded }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                if (unfolded) {
                    Icon(painterResource(R.drawable.expand_less), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                } else {
                    Text(stringResource(R.string.arc_new_more, shown - 1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun NoticeCard(
    group: List<NewSongs.DropSong>,
    cardHeight: Dp,
    glowInset: Dp,
    live: Boolean,
    shared: Animatable<Float, AnimationVector1D>?,
    dim: () -> Float,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lead = group.first()
    val best = lead.tier.look()
    val own = remember { Animatable(0f) }
    val swipe = shared ?: own
    val dismiss by rememberUpdatedState(onDismiss)
    val gone by rememberUpdatedState(onGone)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val first = lead.song

    Box(
        modifier
            .fillMaxWidth()
            .height(cardHeight + glowInset * 2)
            .graphicsLayer {
                translationX = swipe.value
                alpha = 1f - (abs(swipe.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }.containedCardGlow(best.accent, { best.glowAlpha * dim() }, 20.dp, glowInset)
            .padding(glowInset)
            .clip(shape)
            .background(coverGround(first.song.thumbnailUrl))
            .border(1.dp, best.accent.copy(alpha = best.borderAlpha), shape)
            .pointerInputIf(live, swipe) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().x
                        val flung = abs(velocity) > 900.dp.toPx() && velocity * swipe.value > 0
                        val width = size.width
                        scope.launch {
                            if (abs(swipe.value) > width * 0.22f || flung) {
                                dismiss()
                                swipe.animateTo(if (swipe.value > 0) width * 1.2f else -width * 1.2f, ArcMotion.snappy(), velocity)
                                gone()
                            } else {
                                swipe.animateTo(0f, ArcMotion.bouncy())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { swipe.animateTo(0f, ArcMotion.bouncy()) } },
                ) { change, amount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { swipe.snapTo(swipe.value + amount) }
                }
            }.clickable(onClick = onOpen),
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(colors.surfaceContainerHighest),
                ) {
                    if (first.song.thumbnailUrl.isNullOrBlank()) {
                        Icon(
                            painterResource(R.drawable.music_note),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        AsyncImage(
                            model = first.song.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val oneSource = group.all { it.source == lead.source }
                    val heading = stringResource(if (oneSource) noticeLabel(lead.source) else R.string.arc_new_songs)
                    Text(
                        text = heading,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    val album = first.song.albumName?.takeIf { it.isNotBlank() }
                    val summary =
                        when {
                            group.size == 1 -> {
                                val artist = first.artists.joinToString { it.name }
                                if (artist.isBlank()) first.title else "${first.title} · $artist"
                            }
                            album != null -> album
                            else -> {
                                val titles = group.take(2).joinToString(", ") { it.song.title }
                                if (group.size > 2) "$titles ${stringResource(R.string.arc_new_more, group.size - 2)}" else titles
                            }
                        }
                    Text(
                        text = summary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = group.size.toString(),
                    fontSize = 40.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Thin,
                    color = colors.onSurface.copy(alpha = 0.85f),
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DropHeader(group: List<NewSongs.DropSong>) {
    val lead = group.first()
    val title = lead.song.song.albumName?.takeIf { it.isNotBlank() } ?: stringResource(noticeLabel(lead.source))
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = "  ${group.size}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private var noticeCache: List<NewSongs.DropSong> = emptyList()

private fun Modifier.pointerInputIf(enabled: Boolean, key: Any, block: suspend PointerInputScope.() -> Unit) =
    if (enabled) pointerInput(key, block) else this

private val slotSpring = spring<Float>(dampingRatio = 1f, stiffness = 700f)

/** The list behind the notice on Home, opened at the card that was tapped ([startKey] is that card's group). */
@Composable
fun NewSongsScreen(startKey: String?) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val navController = LocalNavController.current
    // what Home showed, so the list opens at once and in the same order
    val groups by produceState(noticeCache.filter { it.song.id in NewSongs.kept(NewSongs.entries.value) }.groupBy(::groupKey).values.toList()) {
        if (value.isEmpty()) {
            value = NewSongs.load(context, database, NewSongs.kept(NewSongs.entries.value)).groupBy(::groupKey).values.toList()
        }
    }
    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val start = remember(groups) { groups.indexOfFirst { groupKey(it.first()) == startKey }.coerceAtLeast(0) }
    NewSongsList(groups, start) { navController.navigateUp() }
}

/**
 * Full-screen sheet of newly arrived songs, one section per notice card (rarest quality first), opened at [startGroup].
 * Tapping any song starts playing it (or toggles pause if already playing).
 */
@Composable
private fun NewSongsList(groups: List<List<NewSongs.DropSong>>, startGroup: Int, onClose: () -> Unit) {
    val songs = remember(groups) { groups.flatten() }
    // every section adds its header row in front of its songs
    val startItem = remember(groups, startGroup) { groups.take(startGroup).sumOf { it.size + 1 } }
    val startSong = startItem - startGroup
    val playerConnection = LocalPlayerConnection.current
    val currentMedia = playerConnection?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val isPlaying = playerConnection?.isPlaying?.collectAsStateWithLifecycle()?.value == true
    val colors = MaterialTheme.colorScheme
    val queueTitle = stringResource(R.string.arc_new_songs)
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val entries by NewSongs.entries.collectAsStateWithLifecycle()
    // the triage's IN (true) and OUT (false) for the user's own songs; unmarked songs have no entry
    val marks = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(songs) {
        val decided = withContext(Dispatchers.IO) { SongTriage.decided(context) }
        songs.forEach { d -> if (d.song.id in decided) marks[d.song.id] = d.song.song.inLibrary != null }
    }
    val unmarked = songs.filter { SongTriage.isOwn(it.song.id) && it.song.id !in marks }

    fun mark(drops: List<NewSongs.DropSong>, kept: Boolean?) {
        if (drops.isEmpty()) return
        drops.forEach { if (kept == null) marks.remove(it.song.id) else marks[it.song.id] = kept }
        scope.launch {
            if (kept == null) {
                // unmarked new songs sit in the library, even one that was already OUT when the list opened
                SongTriage.restore(context, database, drops.map { d -> d.song.takeIf { it.song.inLibrary != null } ?: d.song.copy(song = d.song.song.copy(inLibrary = java.time.LocalDateTime.now())) })
            } else {
                val fresh = withContext(Dispatchers.IO) { database.getSongsByIds(drops.map { it.song.id }) }
                SongTriage.apply(context, database, fresh, kept)
            }
        }
    }

    // Allow a brief staggered entrance only for the initial visible items; scrolling is always instant.
    var allowInitialEntrance by remember { mutableStateOf(true) }
    val revealed = remember { HashSet<String>() }
    LaunchedEffect(Unit) {
        delay(260)
        allowInitialEntrance = false
    }

    fun playAt(index: Int) {
        val conn = playerConnection ?: return
        val target = songs.getOrNull(index) ?: return
        if (target.song.id == currentMedia?.id) {
            conn.togglePlayPause()
        } else {
            conn.playQueue(
                ListQueue(
                    title = queueTitle,
                    items = songs.map { it.song.toMediaItem() },
                    startIndex = index,
                ),
            )
        }
    }

    Surface(color = colors.background, contentColor = colors.onBackground, modifier = Modifier.fillMaxSize()) {
        val systemInsets = WindowInsets.systemBars.asPaddingValues()
        val cardGlowInset = 6.dp
        val topBarHeight = 56.dp

        Box(Modifier.fillMaxSize()) {
            // Full-bleed grid so cards scroll smoothly under the status bar and top-bar fade without clipping glows.
            LazyVerticalGrid(
                state = rememberLazyGridState(initialFirstVisibleItemIndex = startItem),
                columns = GridCells.Fixed(2),
                contentPadding =
                    PaddingValues(
                        start = 16.dp - cardGlowInset,
                        end = 16.dp - cardGlowInset,
                        top = systemInsets.calculateTopPadding() + topBarHeight + 8.dp,
                        bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 16.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                var offset = 0
                groups.forEach { group ->
                    val first = offset
                    offset += group.size
                    item(key = "header:${group.first().song.id}", span = { GridItemSpan(maxLineSpan) }) {
                        DropHeader(group)
                    }
                    itemsIndexed(group, key = { _, s -> s.song.id }) { local, s ->
                        val index = first + local
                        val isCurrent = s.song.id == currentMedia?.id
                        val shouldAnimate = allowInitialEntrance && index - startSong in 0..5 && s.song.id !in revealed
                        DropCard(
                            drop = s,
                            index = index - startSong,
                            glowInset = cardGlowInset,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            animateEntrance = shouldAnimate,
                            played = entries[s.song.id]?.read == true,
                            mark = if (SongTriage.isOwn(s.song.id)) marks[s.song.id] else null,
                            onMark = if (SongTriage.isOwn(s.song.id)) { kept -> mark(listOf(s), kept.takeIf { it != marks[s.song.id] }) } else null,
                            onRevealed = { revealed += s.song.id },
                            onClick = { playAt(index) },
                        )
                    }
                }
                if (unmarked.isNotEmpty()) {
                    item(key = "keepRest", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier =
                                    Modifier
                                        .tapBounce()
                                        .clip(CircleShape)
                                        .background(KeepGreen.copy(alpha = 0.18f))
                                        .clickable { mark(unmarked, true) }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                            ) {
                                Icon(painterResource(R.drawable.add), contentDescription = null, tint = KeepGreen, modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.arc_new_keep_rest, unmarked.size),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // Floating Arc top bar with soft fade backdrop
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .arcTopBarBackdrop()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .height(topBarHeight)
                    .padding(horizontal = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
                    ) {
                        Icon(painterResource(R.drawable.close), contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.arc_new_songs),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (songs.isNotEmpty() && playerConnection != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier =
                                Modifier
                                    .padding(end = 8.dp)
                                    .tapBounce()
                                    .clip(CircleShape)
                                    .background(colors.secondaryContainer)
                                    .clickable { playAt(0) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                painterResource(R.drawable.play),
                                contentDescription = null,
                                tint = colors.onSecondaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.arc_new_play_all),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DropCard(
    drop: NewSongs.DropSong,
    index: Int,
    glowInset: Dp,
    isCurrent: Boolean,
    isPlaying: Boolean,
    animateEntrance: Boolean,
    played: Boolean,
    mark: Boolean?,
    onMark: ((Boolean) -> Unit)?,
    onRevealed: () -> Unit,
    onClick: () -> Unit,
) {
    val look = drop.tier.look()
    val colors = MaterialTheme.colorScheme
    val song = drop.song
    val artists = remember(song.artists) { song.artists.joinToString { it.name } }
    val shape = RoundedCornerShape(16.dp)

    val dealt = remember(song.id) { Animatable(if (animateEntrance) 0f else 1f) }
    LaunchedEffect(song.id) {
        onRevealed()
        if (dealt.value < 1f) {
            delay(25L * index)
            dealt.animateTo(1f, ArcMotion.snappy())
        }
    }

    val borderBrush =
        remember(isCurrent, colors.primary, look.accent, look.borderAlpha, colors.outlineVariant) {
            if (isCurrent) {
                Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.75f), colors.primary.copy(alpha = 0.35f)))
            } else {
                Brush.linearGradient(
                    0f to look.accent.copy(alpha = look.borderAlpha),
                    0.7f to colors.outlineVariant.copy(alpha = 0.24f),
                    1f to colors.outlineVariant.copy(alpha = 0.12f),
                )
            }
        }

    val glowColor = if (isCurrent) colors.primary else look.accent
    val glowStrength = if (isCurrent) maxOf(look.glowAlpha, 0.22f) else look.glowAlpha

    // played songs fade a little, left-out ones more
    val faded by animateFloatAsState(
        when {
            mark == false -> 0.4f
            played && !isCurrent -> 0.72f
            else -> 1f
        },
        label = "dropFade",
    )

    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val v = dealt.value.coerceIn(0f, 1f)
                alpha = v * faded
                if (v < 0.999f || faded < 0.999f) compositingStrategy = CompositingStrategy.ModulateAlpha
                if (v < 0.999f) {
                    translationY = (1f - v) * 18.dp.toPx()
                    val s = lerp(0.96f, 1f, v)
                    scaleX = s
                    scaleY = s
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            }
            .tapBounce()
            .containedCardGlow(glowColor, { glowStrength }, 16.dp, glowInset)
            .padding(glowInset)
            .clip(shape)
            .background(coverGround(song.song.thumbnailUrl))
            .border(if (isCurrent) 1.5.dp else 1.dp, borderBrush, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.surfaceContainerHighest),
            ) {
                if (song.song.thumbnailUrl.isNullOrBlank()) {
                    Icon(
                        painterResource(R.drawable.music_note),
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(40.dp).align(Alignment.Center),
                    )
                } else {
                    AsyncImage(
                        model = song.song.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isCurrent) colors.primary else Color(0x9E121214)),
                ) {
                    Icon(
                        painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                        contentDescription = null,
                        tint = if (isCurrent) colors.onPrimary else Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }

                if (onMark != null) {
                    MarkButton(R.drawable.remove, colors.error, mark == false, Modifier.align(Alignment.TopStart)) { onMark(false) }
                    MarkButton(R.drawable.add, KeepGreen, mark == true, Modifier.align(Alignment.TopEnd)) { onMark(true) }
                }
            }

            Spacer(Modifier.height(9.dp))
            Text(
                text = song.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) colors.primary else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            if (artists.isBlank()) {
                Text(
                    text = stringResource(R.string.arc_new_no_artist),
                    fontSize = 12.sp,
                    fontStyle = FontStyle.Italic,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            } else {
                Text(
                    text = artists,
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))
            val sourceName = stringResource(sourceLabel(drop.source))
            val duration = remember(song.song.duration) { makeTimeString(song.song.duration * 1000L) }
            val meta =
                buildAnnotatedString {
                    if (drop.label.isNotEmpty()) {
                        withStyle(SpanStyle(color = look.ink, fontWeight = FontWeight.Medium)) {
                            append(drop.label)
                        }
                        append(" · ")
                    }
                    append(duration)
                    append(" · ")
                    append(sourceName)
                }
            Text(
                text = meta,
                fontSize = 11.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val KeepGreen = Color(0xFF3FB950)

/** The triage's OUT (red −) or IN (green +) on a new song's cover; filled once chosen, a second tap unmarks. */
@Composable
private fun MarkButton(icon: Int, tint: Color, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .padding(6.dp)
                .tapBounce()
                .size(30.dp)
                .clip(CircleShape)
                .background(if (chosen) tint else Color(0x9E121214))
                .clickable(onClick = onClick),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (chosen) Color.White else tint, modifier = Modifier.size(18.dp))
    }
}
