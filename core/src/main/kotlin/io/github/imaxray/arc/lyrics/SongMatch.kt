package io.github.imaxray.arc.lyrics

import com.github.promeg.pinyinhelper.Pinyin
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Whether a song a lyrics search came back with is the one that was asked for, and not just one as long. */
object SongMatch {
    private val MARKS = Regex("\\p{M}+")
    private val ASIDES = Regex("\\(.*?\\)|\\[.*?]|（.*?）|【.*?】|\\bfeat\\..*|\\bft\\..*")
    private val NOT_WORDS = Regex("[^\\p{L}\\p{N}]+")
    private val BETWEEN_ARTISTS = Regex(",|&|/|、|;| x | and | feat\\.? | ft\\.? ", RegexOption.IGNORE_CASE)

    /** Lengths are in seconds, null or below 1 when unknown. */
    fun isSame(
        wantTitle: String,
        wantArtist: String,
        wantSeconds: Int?,
        title: String?,
        artist: String?,
        seconds: Int?,
    ): Boolean {
        val wantedTitle = words(wantTitle)
        val foundTitle = words(title.orEmpty())
        if (wantedTitle.isEmpty() || foundTitle.isEmpty()) return false
        val wantedArtists = artists(wantArtist)
        val foundArtists = artists(artist.orEmpty())
        if (startsAlike(wantedTitle, foundTitle)) {
            if (wantedArtists.isEmpty()) return true
            if (wantedArtists.any { a -> foundArtists.any { b -> holds(a, b) || holds(b, a) } }) return true
            // Jay Chou or 周杰伦: a name in another alphabet can't be compared, so the length has to agree closely.
            val sameLength = wantSeconds != null && seconds != null && wantSeconds > 0 && seconds > 0 && abs(wantSeconds - seconds) <= 2
            return sameLength && wantedTitle == foundTitle && foundArtists.isNotEmpty() && latin(wantArtist) != latin(artist.orEmpty())
        }
        // An upload names the artist in its title: "Aikko - Династия"
        return holds(wantedTitle, foundTitle) && foundArtists.any { holds(wantedTitle, it) }
    }

    private fun startsAlike(a: String, b: String) = a == b || a.startsWith("$b ") || b.startsWith("$a ")

    private fun holds(text: String, words: String) = " $text ".contains(" $words ")

    private fun latin(name: String) = name.any { it in 'a'..'z' || it in 'A'..'Z' }

    private fun artists(text: String) = text.split(BETWEEN_ARTISTS).map(::words).filter { it.isNotEmpty() }

    private fun words(text: String): String {
        val plain = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(MARKS, "")
        // 周杰倫 and 周杰伦 are one name in two ways of writing Chinese, and sound the same.
        fun sound(s: String) = buildString { s.forEach { if (Pinyin.isChinese(it)) append(Pinyin.toPinyin(it).lowercase(Locale.ROOT)) else append(it) } }

        fun clean(s: String) = sound(s.replace(NOT_WORDS, " ").trim())
        return clean(plain.replace(ASIDES, " ")).ifEmpty { clean(plain) }
    }
}
