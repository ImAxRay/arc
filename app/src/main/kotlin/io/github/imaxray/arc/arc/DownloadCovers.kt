package io.github.imaxray.arc.arc

import android.content.Context
import android.graphics.Bitmap
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import java.security.MessageDigest

/**
 * One cover file per downloaded song, outside Coil's cache, which can evict it and keys every size apart. [Covers]
 * falls back to it when a cover fails to load, so downloads keep their covers offline at any size.
 */
object DownloadCovers {
    private val videoId = Regex("https://i\\d?\\.ytimg\\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/.*")

    /** The same picture at any size gets the same key; null for anything that isn't a web cover. */
    internal fun key(url: String): String? {
        if (!url.startsWith("https://")) return null
        videoId.matchEntire(url)?.let { return "yt:" + it.groupValues[1] }
        val host = url.removePrefix("https://").substringBefore('/')
        if (host.endsWith("googleusercontent.com") || host.endsWith("ggpht.com")) return url.substringBefore('=')
        return url
    }

    private fun dir(context: Context) = File(context.filesDir, "download_covers")

    fun file(context: Context, url: String): File? {
        val key = key(url) ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir(context), hash)
    }

    /** Saves [url]'s cover unless it is there already. With [network] false it only comes from Coil's disk cache. */
    suspend fun keep(context: Context, url: String, network: Boolean = true) {
        val file = file(context, url) ?: return
        if (file.exists()) return
        val request =
            ImageRequest.Builder(context)
                .data(url)
                .size(1080)
                .allowHardware(false)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .networkCachePolicy(if (network) CachePolicy.ENABLED else CachePolicy.DISABLED)
                .build()
        val bitmap = runCatching { context.imageLoader.execute(request).image?.toBitmap() }.getOrNull() ?: return
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        runCatching {
            part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            part.renameTo(file)
        }.onFailure { part.delete() }
    }

    /** Keeps exactly the covers of [urls]: deletes the rest, adds missing ones. */
    suspend fun sync(context: Context, urls: Collection<String>, network: Boolean) {
        val wanted = urls.mapNotNull { url -> file(context, url)?.let { it.name to url } }.toMap()
        dir(context).listFiles()?.forEach { if (it.name !in wanted) it.delete() }
        wanted.values.forEach { keep(context, it, network) }
    }
}
