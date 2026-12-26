package io.github.imaxray.arc.lyrics

import io.github.imaxray.arc.utils.ArcHttp
import io.github.imaxray.arc.lyrics.extractLyricsFromWebContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ImportedWebLyrics(
    val lyrics: String,
    val sourceLabel: String,
)

class LyricsWebImportBlockedException(message: String) : IOException(message)

/**
 * Fetches lyrics from a pasted webpage or raw `.lrc`/`.txt` link.
 * Never attempts to bypass bot checks or CAPTCHAs; reports them cleanly so the user can copy-paste manually.
 */
object LyricsWebImporter {
    private val client by lazy {
        ArcHttp.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private const val MAX_BODY_BYTES = 1_500_000

    private val EMBEDDED_URL = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    suspend fun importFromUrl(rawUrl: String): Result<ImportedWebLyrics> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawUrl.trim()
            val candidate = EMBEDDED_URL.find(trimmed)?.value?.trimEnd(',', '.', ')', ']', '>') ?: trimmed
            val normalized = if (candidate.startsWith("http://", ignoreCase = true) || candidate.startsWith("https://", ignoreCase = true)) {
                candidate
            } else {
                "https://$candidate"
            }
            val parsed = normalized.toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid link")
            val host = parsed.host.removePrefix("www.")

            val request = Request.Builder()
                .url(parsed)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                )
                .header("Accept", "text/html,application/xhtml+xml,text/plain,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 403 || response.code == 429 || response.code == 503) {
                    throw LyricsWebImportBlockedException("Site blocked automatic access (HTTP ${response.code})")
                }
                if (!response.isSuccessful) {
                    throw IOException("Server returned HTTP ${response.code}")
                }
                val contentType = response.header("Content-Type")
                val bodyBytes = response.body.source().let { src ->
                    src.request(MAX_BODY_BYTES.toLong())
                    val buffer = src.buffer
                    val count = buffer.size.coerceAtMost(MAX_BODY_BYTES.toLong())
                    buffer.readByteArray(count)
                }
                val body = bodyBytes.toString(Charsets.UTF_8)

                if (looksLikeBotChallenge(body)) {
                    throw LyricsWebImportBlockedException("Site requires human verification")
                }

                val extracted = extractLyricsFromWebContent(parsed.toString(), body, contentType)
                    ?: throw IOException("Could not find lyrics on that page")

                ImportedWebLyrics(
                    lyrics = extracted,
                    sourceLabel = host.ifBlank { "Web" },
                )
            }
        }
    }

    private fun looksLikeBotChallenge(body: String): Boolean {
        val sample = body.take(8192).lowercase()
        return sample.contains("cf-browser-verification") ||
            sample.contains("challenge-platform") ||
            sample.contains("just a moment...") && sample.contains("cloudflare") ||
            sample.contains("verify you are human") ||
            sample.contains("g-recaptcha") && !sample.contains("data-lyrics-container")
    }
}
