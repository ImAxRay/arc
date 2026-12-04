package io.github.imaxray.arc.match

import java.text.Normalizer
import kotlin.math.abs

/** Telling whether a search result is the song or album the user meant, not just the first hit. */
object SongMatch {
    /** What a search result says about itself; [seconds] and [album] are null when unknown. */
    data class Facts(val title: String, val artists: List<String>, val seconds: Int? = null, val album: String? = null)

    private val featureCredit =
        Regex("""\s*[(\[](?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]|\s+(?:feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)
    private val creditSeparator =
        Regex("""\s*(?:,|&|\+|/|;|\b(?:featuring|feat|ft|with|vs|and|x)\b\.?)\s*""", RegexOption.IGNORE_CASE)

    private fun plain(text: String) =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter(Char::isLetterOrDigit)

    private fun exactTitle(text: String) = plain(text.replace(featureCredit, ""))

    // "Song - Remastered 2011" vs "Song": a second chance, after exact titles, since it also equates "Song (Remix)".
    private fun looseTitle(text: String) =
        exactTitle(text.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").substringBefore(" - "))

    private fun credits(names: List<String>) =
        names.flatMap { it.split(creditSeparator) }.map(::plain).filter { it.isNotEmpty() }.toSet()

    /**
     * The imported song (Spotify, CSV, M3U) among [candidates]: same title and artist credits first, ranked by
     * [album] and closeness to [seconds]; else the first hit by the same artist, else the first hit.
     */
    fun <T> best(title: String, artists: List<String>, seconds: Int, candidates: List<T>, album: String = "", facts: (T) -> Facts): T? {
        val wanted = credits(artists)
        val wantedAlbum = looseTitle(album)
        fun artistOk(song: T) = wanted.isEmpty() || credits(facts(song).artists).any { it in wanted }
        fun gap(song: T) = facts(song).seconds?.takeIf { seconds > 0 }?.let { abs(seconds - it) } ?: Int.MAX_VALUE
        val rank = compareByDescending<T> { wantedAlbum.isNotEmpty() && looseTitle(facts(it).album.orEmpty()) == wantedAlbum }.thenBy(::gap)
        fun sameBy(key: (String) -> String) =
            key(title).takeIf { it.isNotEmpty() }?.let { want -> candidates.filter { key(facts(it).title) == want && artistOk(it) }.minWithOrNull(rank) }
        return sameBy(::exactTitle) ?: sameBy(::looseTitle) ?: candidates.firstOrNull(::artistOk) ?: candidates.firstOrNull()
    }

    private fun fold(text: String) =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "")
            .substringBefore(" - ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    /** Whether a result is the song or album a shared link named: the same title and, if known, artist. */
    fun sameRelease(wantTitle: String, wantArtist: String?, title: String, artists: List<String>): Boolean {
        val want = fold(wantTitle)
        val got = fold(title)
        if (want.isEmpty() || (got != want && !got.startsWith("$want ") && !want.startsWith("$got "))) return false
        val artist = wantArtist?.let(::fold)?.takeIf { it.isNotEmpty() } ?: return true
        return artists.map(::fold).any { it == artist || it.contains(artist) || artist.contains(it) && it.length > 2 }
    }
}
