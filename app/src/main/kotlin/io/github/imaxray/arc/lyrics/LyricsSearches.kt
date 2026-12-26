package io.github.imaxray.arc.lyrics

/** What was last typed into the lyrics search for each song, so trying another source doesn't mean typing it again. */
object LyricsSearches {
    data class Typed(val title: String, val artist: String)

    private val typed = HashMap<String, Typed>()

    fun last(songId: String): Typed? = synchronized(typed) { typed[songId] }

    fun note(songId: String, title: String, artist: String) = synchronized(typed) { typed[songId] = Typed(title, artist) }

    fun forget(songId: String) = synchronized(typed) { typed.remove(songId) }
}
