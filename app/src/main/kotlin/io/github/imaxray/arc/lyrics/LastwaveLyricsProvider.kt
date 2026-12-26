package io.github.imaxray.arc.lyrics

import android.content.Context
import io.github.imaxray.arc.BuildConfig
import io.github.imaxray.arc.constants.EnableLastwaveKey
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.get
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Lastwave Lyrics, https://clashgram.org/docs. Its terms ask for a credit with a link wherever its lyrics show. */
object LastwaveLyricsProvider : LyricsProvider {
    override val name = "Lastwave"
    override val wantsFullTitle = true

    // Its terms: wait out Retry-After, or the app gets blocked
    @Volatile
    private var retryAt: TimeMark? = null

    private val client by lazy {
        HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 8000
            }
            defaultRequest {
                url("https://clashgram.org")
                header(HttpHeaders.UserAgent, "Arc/${BuildConfig.BASE_VERSION_NAME} (https://github.com/imaxray/arc)")
            }
            expectSuccess = false
        }
    }

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLastwaveKey] ?: true

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        // Without a length it can answer with a cut or a remix, and the timing is off
        check(duration > 0) { "Song length unknown" }
        val lyrics = lastwaveSearches(title, artist).firstNotNullOfOrNull { (title, artist) -> fetch(title, artist, duration, album) }
        lyrics?.lines?.toLrc() ?: error("Lyrics unavailable")
    }

    private suspend fun fetch(title: String, artist: String, duration: Int, album: String?): LastwaveLyrics? {
        check(retryAt?.hasPassedNow() != false) { "Rate limited" }
        val response = client.get("/v1/lyrics") {
            parameter("title", title)
            parameter("artist", artist)
            parameter("duration", duration)
            if (!album.isNullOrBlank()) parameter("album", album)
        }
        if (response.status == HttpStatusCode.TooManyRequests) {
            val wait = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: 60
            retryAt = TimeSource.Monotonic.markNow() + wait.seconds
        }
        return if (response.status == HttpStatusCode.OK) response.body() else null
    }
}

/** The exact version first, then the bare title, then the first artist alone. */
internal fun lastwaveSearches(title: String, artist: String): List<Pair<String, String>> {
    val bare = LyricsUtils.cleanTitleForSearch(title).ifBlank { title }
    return listOf(title to artist, bare to artist, bare to artist.substringBefore(", ")).distinct()
}

@Serializable
internal data class LastwaveLyrics(val lines: List<LastwaveLine> = emptyList())

@Serializable
internal data class LastwaveLine(
    val start: Long,
    val end: Long? = null,
    val text: String = "",
    val isBg: Boolean = false,
    val vocalist: String? = null,
    val words: List<LastwaveWord> = emptyList(),
)

@Serializable
internal data class LastwaveWord(val text: String, val start: Long, val end: Long? = null)

/** Arc's LRC: `[mm:ss.mmm]{agent:v1}text`, then `<word:startSec:endSec|...>` for lines with word timing. */
internal fun List<LastwaveLine>.toLrc(): String? {
    val sung = filter { it.text.isNotBlank() }
    val duet = sung.mapNotNull { it.vocalist }.distinct().size > 1
    return sung.joinToString("\n") { line ->
        val tag = when {
            line.isBg -> "{bg}"
            duet && line.vocalist != null -> "{agent:${line.vocalist}}"
            else -> ""
        }
        val time = String.format(Locale.ROOT, "[%02d:%02d.%03d]", line.start / 60000, line.start / 1000 % 60, line.start % 1000)
        // Most words come without an end: they last until the next one starts
        val words = line.words.mapIndexedNotNull { i, word ->
            val text = word.text.trim()
            val end = word.end ?: line.words.getOrNull(i + 1)?.start ?: line.end ?: word.start
            if (text.isEmpty() || '|' in text) null else "$text:${word.start / 1000.0}:${end / 1000.0}"
        }
        time + tag + line.text.trim() + if (words.isEmpty()) "" else words.joinToString("|", "\n<", ">")
    }.ifBlank { null }
}
