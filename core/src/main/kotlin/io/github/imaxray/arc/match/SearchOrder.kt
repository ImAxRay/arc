package io.github.imaxray.arc.match

import java.text.Normalizer

/** Puts the song a search names where the user looks for it. YouTube's order alone can bury a hit under songs nobody plays. */
object SearchOrder {
    data class Facts(val title: String, val artists: List<String>, val plays: Long?)

    private val featureCredit = Regex("""\s*[(\[](?:feat\.?|ft\.?|featuring)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val notWord = Regex("""[^\p{L}\p{N}]+""")

    private fun words(text: String) =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .split(notWord)
            .filter { it.isNotEmpty() }

    /** Whether [query] is this song's title, with nothing more than words from its artists' names around it. */
    fun names(query: String, title: String, artists: List<String>): Boolean {
        val left = words(query).toMutableList()
        val own = words(title.replace(featureCredit, ""))
        if (own.isEmpty() || !own.all(left::remove)) return false
        val credits = artists.flatMap(::words)
        return left.all { it in credits }
    }

    /** [songs] with each one [query] names moved ahead of every song played less; the rest keep YouTube's order. */
    fun <T> namedFirst(query: String, songs: List<T>, facts: (T) -> Facts): List<T> {
        val known = songs.associateWith(facts)
        fun plays(song: T) = known.getValue(song).plays ?: 0L
        val result = songs.toMutableList()
        songs
            .filter { song -> known.getValue(song).let { names(query, it.title, it.artists) } && plays(song) > 0 }
            .sortedBy(::plays)
            .forEach { song ->
                val from = result.indexOf(song)
                val to = result.indexOfFirst { plays(it) < plays(song) }
                if (to in 0 until from) result.add(to, result.removeAt(from))
            }
        return result
    }
}
