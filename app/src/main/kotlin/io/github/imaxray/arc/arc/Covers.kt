package io.github.imaxray.arc.arc

import android.graphics.Bitmap
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.decode.DataSource
import coil3.size.Dimension
import coil3.size.Size
import coil3.transform.Transformation
import java.util.concurrent.ConcurrentHashMap

/**
 * Video thumbnails as covers, for every image Arc loads: the 1280×720 frame when a cover is shown large, and the
 * black bars cut off, so a music video fills a square cover like album art. Album art itself is left alone.
 */
object Covers : Interceptor {
    private val videoThumb =
        Regex("https://i\\d?\\.ytimg\\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/(?:maxresdefault|hq720|(?:hq|sd|mq)?default)\\.(?:jpg|webp).*")
    private val noLargeFrame = ConcurrentHashMap.newKeySet<String>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = when (val data = request.data) {
            is String -> data
            is android.net.Uri, is coil3.Uri -> data.toString()
            else -> null
        }
        val result = load(chain, url)
        if (result !is ErrorResult || url == null) return result
        // offline, or the cache lost it: a downloaded song still has its own copy
        val kept = DownloadCovers.file(request.context, url)?.takeIf { it.exists() } ?: return result
        return chain.withRequest(request.newBuilder().data(kept).build()).proceed()
    }

    private suspend fun load(chain: Interceptor.Chain, url: String?): ImageResult {
        val request = chain.request
        val id = url?.let { videoThumb.matchEntire(it) }?.groupValues?.get(1) ?: return chain.proceed()
        val cropped = request.newBuilder().transformations(listOf(LetterboxCrop) + request.transformations).build()
        val large = "https://i.ytimg.com/vi/$id/maxresdefault.jpg"
        if (url == large || id in noLargeFrame || !chain.size.isLarge()) return chain.withRequest(cropped).proceed()
        val result = chain.withRequest(cropped.newBuilder().data(large).build()).proceed()
        if (result is SuccessResult) return result
        // maxresdefault is missing for some videos; remember that only when the small one came over the network, so offline isn't mistaken for it
        return chain.withRequest(cropped).proceed().also {
            if (it is SuccessResult && it.dataSource == DataSource.NETWORK) {
                if (noLargeFrame.size > 512) noLargeFrame.clear()
                noLargeFrame += id
            }
        }
    }

    // an unsized request (download prefetch, notification) keeps the stored URL, so it is the one cached for offline lists
    private fun Size.isLarge() = ((width as? Dimension.Pixels)?.px ?: 0) > 600 || ((height as? Dimension.Pixels)?.px ?: 0) > 600

    /**
     * [bitmap] without the black bars baked into its edges (a 16:9 video inside a 4:3 thumbnail, or a widescreen film
     * inside a 16:9 frame), which would show as stripes on a square cover. A row still counts as a bar with a logo
     * in it (VEVO puts one in the bottom bar). Returns [bitmap] itself when there are none.
     */
    fun withoutBars(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return bitmap
        fun dark(x: Int, y: Int): Boolean {
            val c = bitmap.getPixel(x, y)
            return ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) < 3 * 24
        }
        fun rowDark(y: Int) = (0 until 24).count { dark(w * (it * 2 + 1) / 48, y) } >= 18
        fun columnDark(x: Int) = (0 until 24).count { dark(x, h * (it * 2 + 1) / 48) } >= 18
        var top = 0
        while (top < h / 4 && rowDark(top)) top++
        var bottom = h - 1
        while (bottom > h * 3 / 4 && rowDark(bottom)) bottom--
        var left = 0
        while (left < w / 4 && columnDark(left)) left++
        var right = w - 1
        while (right > w * 3 / 4 && columnDark(right)) right--
        // bars come in even pairs, so cut the smaller side on both: a dark picture edge on one side is not a bar
        val rows = minOf(top, h - 1 - bottom).takeIf { it * 2 >= h / 25 } ?: 0
        val columns = minOf(left, w - 1 - right).takeIf { it * 2 >= w / 25 } ?: 0
        if (rows == 0 && columns == 0) return bitmap
        return Bitmap.createBitmap(bitmap, columns, rows, w - 2 * columns, h - 2 * rows)
    }
}

/** [Covers.withoutBars] as a Coil step; [Covers] adds it to every video thumbnail. */
private object LetterboxCrop : Transformation() {
    override val cacheKey = "arcLetterboxCrop"
    override suspend fun transform(input: Bitmap, size: Size): Bitmap = Covers.withoutBars(input)
}
