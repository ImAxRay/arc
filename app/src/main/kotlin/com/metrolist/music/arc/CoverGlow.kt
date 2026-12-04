package com.metrolist.music.arc

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.materialkolor.hct.Hct
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val BLEND_INTO_COVER = 0.18f
private const val GLOW_LENGTH = 0.8f
private const val CROSSFADE_MS = 220
private const val ART_SIZE = 96
private const val SPILL_COLUMNS = 5
private val EvenSpill = FloatArray(SPILL_COLUMNS) { 1f }

/**
 * A small copy of the cover, loaded once per song for the glow and for deciding where text needs
 * to turn dark. [statusBright] is the patch behind the time and battery, [titleBright] the corner
 * the curved title runs over, and [topLeft]/[topRight] the sampled patches behind the top icons.
 */
internal class CoverArt(
    val image: ImageBitmap,
    val statusBright: Boolean,
    val titleBright: Boolean,
    val edge: Int,
    val spill: FloatArray = EvenSpill,
    val topLeft: Int = android.graphics.Color.BLACK,
    val topRightInner: Int = android.graphics.Color.BLACK,
    val topRight: Int = android.graphics.Color.BLACK,
)

enum class TopIconMode {
    COMPLEMENTARY,
    NEGATIVE,
    ADAPTIVE,
    CLASSIC,
    ;

    fun next(): TopIconMode = entries[(ordinal + 1) % entries.size]
}

val ArcTopIconModeKey = androidx.datastore.preferences.core.stringPreferencesKey("arcTopIconMode")

/**
 * Draws its content onto the parent offscreen compositing buffer with [BlendMode.Difference],
 * producing a true per-pixel photographic negative of the cover pixels directly behind the glyph.
 */
internal fun Modifier.differenceBlend(enabled: Boolean): Modifier =
    if (!enabled) {
        this
    } else {
        drawWithContent {
            drawIntoCanvas { canvas ->
                canvas.saveLayer(
                    Rect(Offset.Zero, size),
                    Paint().apply { blendMode = BlendMode.Difference },
                )
                drawContent()
                canvas.restore()
            }
        }
    }

/**
 * Computes the tint for a Now Playing top icon sitting over [backdropRgb] under [mode].
 * For [TopIconMode.NEGATIVE] with [truePixelNegative], returns pure white so [differenceBlend]
 * inverts the exact underlying cover pixels.
 */
internal fun topIconTint(
    mode: TopIconMode,
    backdropRgb: Int,
    fallbackColor: Color,
    active: Boolean = true,
    truePixelNegative: Boolean = false,
): Color {
    val alpha = if (active) 1f else 0.90f
    val lum = ColorUtils.calculateLuminance(backdropRgb)
    return when (mode) {
        TopIconMode.CLASSIC -> fallbackColor.copy(alpha = if (active) 1f else 0.5f)
        TopIconMode.ADAPTIVE -> {
            val ink = if (lum > 0.45) Color(0xFF15110F) else Color.White
            ink.copy(alpha = alpha)
        }
        TopIconMode.NEGATIVE -> {
            if (truePixelNegative) {
                Color.White.copy(alpha = if (active) 1f else 0.92f)
            } else {
                val r = 255 - android.graphics.Color.red(backdropRgb)
                val g = 255 - android.graphics.Color.green(backdropRgb)
                val b = 255 - android.graphics.Color.blue(backdropRgb)
                val rawInv = android.graphics.Color.rgb(r, g, b)
                val hct = Hct.fromInt(rawInv)
                val bgTone = Hct.fromInt(backdropRgb).tone
                val targetTone = when {
                    kotlin.math.abs(hct.tone - bgTone) >= 38.0 -> hct.tone
                    bgTone >= 55.0 -> 14.0
                    else -> 92.0
                }
                Color(Hct.from(hct.hue, hct.chroma.coerceAtLeast(if (hct.chroma > 8.0) 36.0 else hct.chroma), targetTone).toInt())
                    .copy(alpha = alpha)
            }
        }
        TopIconMode.COMPLEMENTARY -> {
            val bgHct = Hct.fromInt(backdropRgb)
            val oppHue = (bgHct.hue + 180.0) % 360.0
            // Keep bright complementary tint on dark and saturated mid-tone covers (e.g. vivid orange),
            // switching to dark complementary ink only on genuinely bright/white corners.
            val useDarkInk = bgHct.tone >= 72.0 && lum > 0.45
            val targetTone = if (useDarkInk) 22.0 else 88.0
            val targetChroma = if (bgHct.chroma < GREY_CHROMA) 0.0 else bgHct.chroma.coerceIn(48.0, 76.0)
            Color(Hct.from(oppHue, targetChroma, targetTone).toInt()).copy(alpha = alpha)
        }
    }
}

/** The last few songs' art, so skipping back and forth swaps the glow in the same frame as the cover. */
private object CoverArtCache {
    private val entries = object : LinkedHashMap<String, CoverArt>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverArt>?) = size > 6
    }

    fun get(key: String): CoverArt? = synchronized(entries) { entries[key] }

    fun put(key: String, art: CoverArt) = synchronized(entries) { entries[key] = art }
}

private suspend fun cachedCoverArt(context: Context, url: String, titleOnLeft: Boolean): CoverArt? {
    val key = "$url|$titleOnLeft"
    CoverArtCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) { loadCoverArt(context, url, titleOnLeft) }?.also { CoverArtCache.put(key, it) }
}

/**
 * Loads [url] through the same cache as the cover itself and keeps it ready for [upcoming], the
 * next song, so the glow changes together with the cover. Until new art arrives the last one
 * stays, so nothing blinks out in between.
 */
@Composable
internal fun rememberCoverArt(url: String?, upcoming: String?, titleOnLeft: Boolean): CoverArt? {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf<CoverArt?>(null) }
    val ready = remember(url, titleOnLeft) { url?.let { CoverArtCache.get("$it|$titleOnLeft") } }
    LaunchedEffect(url, titleOnLeft) {
        // a song without a cover, or one that failed to load, must not keep the last song's glow
        loaded = url?.let { ready ?: cachedCoverArt(context, it, titleOnLeft) }
    }
    LaunchedEffect(upcoming, titleOnLeft) {
        if (upcoming != null) cachedCoverArt(context, upcoming, titleOnLeft)
    }
    return if (url == null) null else ready ?: loaded
}

private suspend fun loadCoverArt(context: Context, url: String, titleOnLeft: Boolean): CoverArt? {
    val request = ImageRequest.Builder(context).data(url).size(ART_SIZE, ART_SIZE).allowHardware(false).build()
    val bitmap = runCatching { context.imageLoader.execute(request).image?.toBitmap() }.getOrNull()?.let(Covers::withoutBars) ?: return null
    // The player crops wide video thumbnails to a square, so measure inside that square.
    val side = minOf(bitmap.width, bitmap.height)
    val left = (bitmap.width - side) / 2
    val top = (bitmap.height - side) / 2
    fun bright(x0: Float, x1: Float, y0: Float, y1: Float, threshold: Float) =
        luminance(bitmap, left + (x0 * side).toInt(), left + (x1 * side).toInt(), top + (y0 * side).toInt(), top + (y1 * side).toInt()) > threshold
    return CoverArt(
        image = bitmap.asImageBitmap(),
        statusBright = bright(0f, 0.45f, 0f, 0.1f, threshold = 0.5f),
        titleBright = if (titleOnLeft) bright(0f, 0.45f, 0.7f, 1f, threshold = 0.55f) else bright(0.55f, 1f, 0.7f, 1f, threshold = 0.55f),
        edge = edgeColor(bitmap, left, top + side * 4 / 5, left + side, top + side),
        spill = spill(bitmap, left, top, side),
        topLeft = averageColor(bitmap, left, left + (side * 0.20f).toInt(), top + (side * 0.08f).toInt(), top + (side * 0.24f).toInt()),
        topRightInner = averageColor(bitmap, left + (side * 0.62f).toInt(), left + (side * 0.82f).toInt(), top + (side * 0.08f).toInt(), top + (side * 0.24f).toInt()),
        topRight = averageColor(bitmap, left + (side * 0.82f).toInt(), left + side, top + (side * 0.08f).toInt(), top + (side * 0.24f).toInt()),
    )
}

private fun averageColor(bitmap: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Int {
    val sx = x0.coerceIn(0, bitmap.width - 1)
    val ex = x1.coerceIn(sx + 1, bitmap.width)
    val sy = y0.coerceIn(0, bitmap.height - 1)
    val ey = y1.coerceIn(sy + 1, bitmap.height)
    var r = 0L
    var g = 0L
    var b = 0L
    var count = 0L
    for (y in sy until ey) {
        for (x in sx until ex) {
            val c = bitmap.getPixel(x, y)
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
            count++
        }
    }
    if (count == 0L) return android.graphics.Color.BLACK
    return android.graphics.Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
}

/**
 * How far the glow reaches below each part of the cover's bottom edge, around 1: further under bright parts,
 * with a little jitter fixed per cover, so the glow ends unevenly instead of along one straight line.
 */
private fun spill(bitmap: Bitmap, left: Int, top: Int, side: Int): FloatArray {
    val band = side / SPILL_COLUMNS
    val light = FloatArray(SPILL_COLUMNS) { i -> luminance(bitmap, left + i * band, left + (i + 1) * band, top + side * 3 / 4, top + side) }
    val brightest = light.max().coerceAtLeast(0.05f)
    val random = java.util.Random(bitmap.getPixel(left + side / 2, top + side - 1).toLong())
    return FloatArray(SPILL_COLUMNS) { i -> 0.7f + 0.35f * light[i] / brightest + 0.3f * random.nextFloat() }
}

/**
 * The colour the player's ground carries on from: the main colour of the cover's lower edge or, when that edge
 * is close to grey, the cover's largest clearly coloured part, so a pale or dark band doesn't wash it out.
 */
internal fun edgeColor(bitmap: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
    val edge = Palette.from(bitmap).maximumColorCount(8).clearFilters().setRegion(x0, y0, x1, y1).generate().dominantSwatch?.rgb
        ?: bitmap.getPixel((x0 + x1) / 2, (y0 + y1) / 2)
    if (Hct.fromInt(edge).chroma >= GREY_CHROMA) return edge
    val swatches = Palette.from(bitmap).maximumColorCount(8).clearFilters().generate().swatches
    // one colour often splits into several swatches, so they count together; a faint tint over a big area loses to a strong colour
    val coloured = swatches.map { it to Hct.fromInt(it.rgb).chroma }.filter { it.second >= GREY_CHROMA }
    if (coloured.sumOf { it.first.population } * 20 < swatches.sumOf { it.population }) return edge
    return coloured.maxBy { (swatch, chroma) -> swatch.population * chroma * chroma }.first.rgb
}

private const val GREY_CHROMA = 8.0

/**
 * The ground under the player, one colour carried on from the cover's lower edge at about the
 * cover's own depth: [near] meets the cover, [deep] is a touch darker behind the buttons. [accent]
 * is a pale tint of the same hue for the play button and the line, with [onAccent] on it.
 */
internal class CoverGround(val near: Color, val deep: Color, val accent: Color, val onAccent: Color)

internal fun coverGround(edge: Int): CoverGround {
    val hct = Hct.fromInt(edge)
    val grey = hct.chroma < GREY_CHROMA
    val chroma = if (grey) hct.chroma else (hct.chroma * 1.15).coerceIn(24.0, 56.0)
    val depth = hct.tone.coerceIn(16.0, 32.0)
    fun tone(tone: Double, chroma: Double) = Color(Hct.from(hct.hue, chroma, tone).toInt())
    return CoverGround(
        near = tone(depth, chroma),
        deep = tone(depth - 6.0, chroma),
        accent = tone(88.0, if (grey) hct.chroma else chroma.coerceAtMost(36.0)),
        onAccent = tone(18.0, chroma),
    )
}

private fun luminance(bitmap: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Float {
    var sum = 0.0
    var count = 0
    for (y in y0 until y1.coerceAtLeast(y0 + 1)) {
        for (x in x0 until x1.coerceAtLeast(x0 + 1)) {
            sum += ColorUtils.calculateLuminance(bitmap.getPixel(x, y))
            count++
        }
    }
    return (sum / count.coerceAtLeast(1)).toFloat()
}

/**
 * The cover's light spilling onto the player below it, like an ambient-light TV. The bottom of
 * the cover melts into a blurred copy of itself, which carries on below as a blurred mirror and
 * fades out, so there's no seam. Inside [cutRadius] around [pivot] it stays the plain background.
 * A new song's art crossfades in over the old one. Needs Android 12 for the blur.
 */
@Composable
internal fun CoverGlow(
    art: CoverArt?,
    coverBottom: () -> Float,
    pivot: Offset,
    cutRadius: () -> Float,
    alpha: () -> Float,
    shift: () -> Float = { 0f },
    groundColor: () -> Color = { Color.Transparent },
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf(art?.image) }
    var leaving by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(art?.image) {
        val image = art?.image
        if (image == null) {
            shown = null
            leaving = null
            return@LaunchedEffect
        }
        val old = shown
        if (old == null || old === image) {
            shown = image
            leaving = null
            fade.snapTo(1f)
            return@LaunchedEffect
        }
        fade.snapTo(0f)
        leaving = old
        shown = image
        fade.animateTo(1f, tween(CROSSFADE_MS))
        leaving = null
    }
    val spill = art?.spill ?: EvenSpill
    val maskPaint = remember { Paint().apply { blendMode = BlendMode.DstIn } }
    val maskCache = remember { GlowMaskCache() }
    val coverBottomNow by rememberUpdatedState(coverBottom)
    val alphaNow by rememberUpdatedState(alpha)
    val cutRadiusNow by rememberUpdatedState(cutRadius)
    val visible by remember { derivedStateOf { coverBottomNow() > 0f && alphaNow() > 0.01f } }
    if (!visible) return
    val hasImage by remember { derivedStateOf { MotionCovers.liveFrame.value != null || shown != null } }
    // In Saver mode (or pre-Android 12), skip the expensive blur but keep a cheap vertical gradient
    // over the bottom edge of the cover so it still melts smoothly into the ground without a hard seam.
    if (rememberVisualsStill() || !hasImage || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        Canvas(modifier.fillMaxSize()) {
            val base = groundColor()
            val a = alphaNow()
            val bottom = coverBottomNow()
            if (base == Color.Transparent || a <= 0.01f || bottom <= 0f) return@Canvas
            val fadeHeight = size.width * BLEND_INTO_COVER * 1.4f
            val startY = (bottom - fadeHeight).coerceAtLeast(0f)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.55f to base.copy(alpha = 0.55f * a),
                    1f to base.copy(alpha = a),
                    startY = startY,
                    endY = bottom + 2f,
                ),
                topLeft = Offset(0f, startY),
                size = androidx.compose.ui.geometry.Size(size.width, (bottom + 2f - startY).coerceAtLeast(0f)),
            )
        }
        return
    }
    Canvas(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                this.alpha = alphaNow()
            }
            .drawWithContent {
                drawContent()
                val bottom = coverBottomNow()
                if (bottom <= 0f) return@drawWithContent
                maskCache.ensure(size.width, bottom, spill)
                // The mask is a layer of its own, so the soft lobes hanging below the even fade add up instead of cutting each other.
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(Offset.Zero, size), maskPaint)
                    maskCache.vertical?.let { drawRect(it) }
                    // below the cover only, or the lobes would lay the blurred copy over the cover itself
                    clipRect(top = bottom) {
                        val centres = maskCache.lobeCentres
                        val radii = maskCache.lobeRadii
                        val brushes = maskCache.lobeBrushes
                        for (i in centres.indices) {
                            drawCircle(brushes[i], radius = radii[i], center = centres[i])
                        }
                    }
                    canvas.restore()
                }
                val cut = cutRadiusNow()
                if (cut > 0f) drawCircle(Color.Black, cut, pivot, blendMode = BlendMode.DstOut)
            }.blur(20.dp),
    ) {
        val bottom = coverBottomNow()
        if (bottom <= 0f) return@Canvas
        val live = MotionCovers.liveFrame.value
        val current = live ?: shown ?: return@Canvas
        val moved = shift()
        translate(left = moved) {
            if (live == null) leaving?.let { drawCoverAndMirror(it, bottom, 1f, moved != 0f) }
            drawCoverAndMirror(current, bottom, if (live == null && leaving != null) fade.value else 1f, moved != 0f)
        }
    }
}

private class GlowMaskCache {
    private var width = -1f
    private var bottom = -1f
    private var spill: FloatArray? = null
    var vertical: Brush? = null
    var lobeCentres = emptyArray<Offset>()
    var lobeRadii = FloatArray(0)
    var lobeBrushes = emptyArray<Brush>()

    fun ensure(w: Float, b: Float, s: FloatArray) {
        if (w == width && b == bottom && spill === s && vertical != null) return
        width = w
        bottom = b
        spill = s
        val from = b - w * BLEND_INTO_COVER
        val to = b + w * GLOW_LENGTH * 0.75f
        val at = { y: Float -> ((y - from) / (to - from)).coerceIn(0f, 1f) }
        vertical =
            Brush.verticalGradient(
                0f to Color.Transparent,
                at(b) to Color.Black,
                at(b + w * 0.2f) to Color.Black.copy(alpha = 0.85f),
                at(b + w * 0.38f) to Color.Black.copy(alpha = 0.45f),
                at(b + w * 0.5f) to Color.Black.copy(alpha = 0.15f),
                1f to Color.Transparent,
                startY = from,
                endY = to,
            )
        lobeCentres = Array(s.size) { i -> Offset(w * (i + 0.5f) / s.size, b + w * 0.1f) }
        lobeRadii = FloatArray(s.size) { i -> w * 0.62f * s[i] }
        lobeBrushes =
            Array(s.size) { i ->
                Brush.radialGradient(
                    0f to Color.Black.copy(alpha = 0.55f),
                    0.45f to Color.Black.copy(alpha = 0.3f),
                    0.75f to Color.Black.copy(alpha = 0.08f),
                    1f to Color.Transparent,
                    center = lobeCentres[i],
                    radius = lobeRadii[i],
                )
            }
    }
}

/** The cover square ending at [bottom], and its mirror image below it. */
private fun DrawScope.drawCoverAndMirror(image: ImageBitmap, bottom: Float, alpha: Float, sides: Boolean) {
    val side = minOf(image.width, image.height)
    val src = IntOffset((image.width - side) / 2, (image.height - side) / 2)
    val width = size.width.roundToInt()
    val square = IntSize(width, width)
    fun column() {
        drawImage(image, src, IntSize(side, side), IntOffset(0, (bottom - width).roundToInt()), square, alpha = alpha)
        scale(1f, -1f, pivot = Offset(size.width / 2, bottom + size.width / 2)) {
            drawImage(image, src, IntSize(side, side), IntOffset(0, bottom.roundToInt()), square, alpha = alpha)
        }
    }
    column()
    // Mirrored copies either side, so a glow slid sideways never blurs in empty space at its edge.
    if (sides) {
        val pivot = Offset(size.width / 2, bottom)
        translate(left = -size.width) { scale(-1f, 1f, pivot = pivot) { column() } }
        translate(left = size.width) { scale(-1f, 1f, pivot = pivot) { column() } }
    }
}
