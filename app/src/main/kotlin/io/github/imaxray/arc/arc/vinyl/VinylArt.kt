package io.github.imaxray.arc.arc.vinyl

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal enum class VinylFinish { BLACK, COLOR, MARBLE, SPLATTER, CLEAR }

/** The record is always black, like the widget's. The other finishes are drawn but not offered. */
internal fun finishFor(seed: Int): VinylFinish = VinylFinish.BLACK

private fun hsv(hue: Float, saturation: Float, value: Float, alpha: Int = 255): Int =
    android.graphics.Color.HSVToColor(alpha, floatArrayOf((hue + 360f) % 360f, saturation, value))

private fun mix(from: Int, to: Int, amount: Float): Int {
    val inverse = 1f - amount
    val red = (from shr 16 and 255) * inverse + (to shr 16 and 255) * amount
    val green = (from shr 8 and 255) * inverse + (to shr 8 and 255) * amount
    val blue = (from and 255) * inverse + (to and 255) * amount
    return (255 shl 24) or (red.toInt() shl 16) or (green.toInt() shl 8) or blue.toInt()
}

private const val DEAD_WAX_END = 0.5f
private const val MAX_MARBLE_PX = 512
private const val BACKDROP_PX = 48
private const val BACKDROP_BLUR_RADIUS = 4
private val SINGLE_SONG_GAPS = listOf(0.6f, 0.69f, 0.78f, 0.87f)

private data class SurfaceKey(val seed: Int, val sizePx: Int)
private data class GroovesKey(val sizePx: Int, val bandGaps: List<Float>)

private val surfaceCache = LruCache<SurfaceKey, Bitmap>(3)
private val groovesCache = LruCache<GroovesKey, Bitmap>(2)

/** Center-cropped circular bitmap for the vinyl label so `drawRecord` needs no per-frame `Path`/`clipPath`. */
internal fun buildCircularLabel(source: Bitmap): Bitmap {
    val side = min(source.width, source.height).coerceAtLeast(1)
    val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val half = side / 2f
    val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply { setTranslate(-(source.width - side) / 2f, -(source.height - side) / 2f) })
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    Canvas(output).drawCircle(half, half, half, paint)
    return output
}

/** Tiny pre-blurred cover bitmap for `VinylBackdrop`, avoiding a full-screen GPU `.blur(40.dp)` pass. */
internal fun buildBlurredBackdrop(source: Bitmap): Bitmap {
    val scaled = Bitmap.createScaledBitmap(source, BACKDROP_PX, BACKDROP_PX, true)
    val w = scaled.width
    val h = scaled.height
    val src = IntArray(w * h)
    val tmp = IntArray(w * h)
    scaled.getPixels(src, 0, w, 0, 0, w, h)
    if (scaled !== source) scaled.recycle()

    val r = BACKDROP_BLUR_RADIUS
    val div = 2 * r + 1
    // Two separable box-blur passes approximate a smooth Gaussian blur in <0.3 ms on 48x48 pixels.
    repeat(2) {
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = src[row + (x - r).coerceIn(0, w - 1)]
                val inP = src[row + (x + r + 1).coerceIn(0, w - 1)]
                rSum += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                gSum += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val p = tmp[i.coerceIn(0, h - 1) * w + x]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                src[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                val inP = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                gSum += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(src, 0, w, 0, 0, w, h)
    }
}

/** The part of the record that turns: its colour or pattern plus small marks that make the rotation visible. */
internal fun buildRecordSurface(seed: Int, sizePx: Int): Bitmap {
    val finish = finishFor(seed)
    val effectiveSize = if (finish == VinylFinish.MARBLE) min(sizePx, MAX_MARBLE_PX) else sizePx
    val key = SurfaceKey(seed, effectiveSize)
    synchronized(surfaceCache) { surfaceCache.get(key) }?.let { return it }

    val random = Random(seed)
    val hue = random.nextFloat() * 360f
    val center = effectiveSize / 2f
    val bitmap = Bitmap.createBitmap(effectiveSize, effectiveSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val fill = { color: Int ->
        paint.color = color
        canvas.drawCircle(center, center, center, paint)
    }

    when (finish) {
        VinylFinish.BLACK -> {
            fill(0xFF0B0B0D.toInt())
            // Deep dead-wax seat matching arc_widget_record.xml
            paint.color = 0xFF08080A.toInt()
            canvas.drawCircle(center, center, center * 0.478f, paint)
        }
        VinylFinish.COLOR -> fill(hsv(hue, 0.78f, 0.55f))
        VinylFinish.CLEAR -> fill(hsv(hue, 0.55f, 0.85f, alpha = 72))
        VinylFinish.SPLATTER -> {
            fill(hsv(hue, 0.14f, 0.9f))
            val inks = intArrayOf(hsv(hue + 150f, 0.85f, 0.7f), hsv(hue + 200f, 0.8f, 0.42f), 0xFF141210.toInt())
            // A blot near the rim would otherwise poke out past the edge of the record.
            canvas.save()
            canvas.clipPath(Path().apply { addCircle(center, center, center, Path.Direction.CW) })
            repeat(640) { index ->
                val direction = random.nextFloat() * 6.283f
                val distance = sqrt(random.nextFloat()) * center
                val blot = random.nextFloat().pow(3) * center * 0.035f + 1.2f
                paint.color = inks[index % inks.size]
                canvas.drawCircle(
                    center + kotlin.math.cos(direction) * distance,
                    center + sin(direction) * distance,
                    blot,
                    paint,
                )
            }
            canvas.restore()
        }
        VinylFinish.MARBLE -> {
            val dark = hsv(hue, 0.78f, 0.45f)
            val bright = hsv(hue + 35f, 0.7f, 0.85f)
            val cream = 0xFFEEE4D4.toInt()
            val phaseA = random.nextFloat() * 6f
            val phaseB = random.nextFloat() * 6f
            val pixels = IntArray(effectiveSize * effectiveSize)
            for (y in 0 until effectiveSize) {
                for (x in 0 until effectiveSize) {
                    val dx = x - center
                    val dy = y - center
                    val ring = hypot(dx, dy) / center
                    if (ring > 1f) continue
                    val direction = atan2(dy, dx)
                    val wave =
                        0.5f + 0.5f * sin(
                            direction * 3f + ring * 9f +
                                3f * sin(direction * 2f + phaseA) +
                                2f * sin(ring * 13f + phaseB),
                        )
                    val edge = (abs(wave - 0.5f) * 4f).coerceAtMost(1f)
                    pixels[y * effectiveSize + x] =
                        if (wave < 0.5f) mix(bright, dark, edge) else mix(cream, bright, edge)
                }
            }
            bitmap.setPixels(pixels, 0, effectiveSize, 0, 0, effectiveSize, effectiveSize)
        }
    }

    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    repeat(22) {
        val radius = (DEAD_WAX_END + random.nextFloat() * (0.98f - DEAD_WAX_END)) * center
        val start = random.nextFloat() * 360f
        paint.color = android.graphics.Color.argb((14 + random.nextInt(28)), 255, 255, 255)
        paint.strokeWidth = effectiveSize / 1000f * (0.8f + random.nextFloat() * 1.6f)
        canvas.drawArc(
            center - radius, center - radius, center + radius, center + radius,
            start, 4f + random.nextFloat() * 18f, false, paint,
        )
    }
    synchronized(surfaceCache) { surfaceCache.put(key, bitmap) }
    return bitmap
}

/** The part that stays still: grooves are rotationally symmetric and the light does not turn with the record. */
internal fun buildGrooves(sizePx: Int, bandGaps: List<Float> = SINGLE_SONG_GAPS): Bitmap {
    val key = GroovesKey(sizePx, bandGaps)
    synchronized(groovesCache) { groovesCache.get(key) }?.let { return it }

    val random = Random(33)
    val center = sizePx / 2f
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    val trackGaps = bandGaps.map { it * center }
    val step = (sizePx / 700f).coerceAtLeast(1.5f)
    paint.strokeWidth = step * 0.6f

    // Real records stop short of the label, leaving smooth dead wax with only a couple of run-out lines.
    paint.color = android.graphics.Color.argb(40, 255, 255, 255)
    canvas.drawCircle(center, center, center * 0.37f, paint)
    canvas.drawCircle(center, center, center * 0.45f, paint)

    var radius = center * DEAD_WAX_END
    while (radius < center * 0.985f) {
        if (trackGaps.none { abs(it - radius) < step * 2.5f }) {
            val strength = 0.05f + random.nextFloat() * 0.12f
            paint.color =
                if (random.nextFloat() < 0.55f) {
                    android.graphics.Color.argb((strength * 360f).toInt().coerceAtMost(255), 0, 0, 0)
                } else {
                    android.graphics.Color.argb((strength * 128f).toInt(), 255, 255, 255)
                }
            canvas.drawCircle(center, center, radius, paint)
        }
        radius += step
    }

    // Outer beveled rim matching arc_widget_record.xml (#80000000 dark bevel + #24FFFFFF specular hairline)
    paint.strokeWidth = step * 1.4f
    paint.color = android.graphics.Color.argb(128, 0, 0, 0)
    canvas.drawCircle(center, center, center * 0.989f, paint)
    paint.strokeWidth = step * 0.7f
    paint.color = android.graphics.Color.argb(40, 255, 255, 255)
    canvas.drawCircle(center, center, center * 0.996f, paint)
    paint.strokeWidth = step
    paint.color = android.graphics.Color.argb(145, 0, 0, 0)
    canvas.drawCircle(center, center, center * 0.306f, paint)

    // Dual diagonal specular sweeps matching arc_widget_record.xml (#2BFFFFFF and #42FFFFFF)
    val white = { alpha: Int -> android.graphics.Color.argb(alpha, 255, 255, 255) }
    val sheen =
        SweepGradient(
            center, center,
            intArrayOf(
                white(0), white(0), white(0x2B), white(0x0A), white(0),
                white(0), white(0x42), white(0x0F), white(0), white(0),
            ),
            floatArrayOf(0f, 0.111f, 0.172f, 0.222f, 0.294f, 0.611f, 0.672f, 0.722f, 0.794f, 1f),
        )
    val ring =
        Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addCircle(center, center, center, Path.Direction.CW)
            addCircle(center, center, center * 0.306f, Path.Direction.CW)
        }
    canvas.drawPath(ring, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sheen })
    synchronized(groovesCache) { groovesCache.put(key, bitmap) }
    return bitmap
}
