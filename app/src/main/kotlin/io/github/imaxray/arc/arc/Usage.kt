package io.github.imaxray.arc.arc

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.datastore.preferences.core.booleanPreferencesKey
import io.github.imaxray.arc.usage.UsageAction
import io.github.imaxray.arc.usage.UsageBook
import io.github.imaxray.arc.usage.UsageEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.ZonedDateTime

val ArcLearnUsageKey = booleanPreferencesKey("arcLearnUsage")

/**
 * Counts, on the phone only, what the user plays from, opens and taps on Home, for the speed dial's suggestions.
 * Song plays themselves are already in the listen history; this adds where they came from.
 */
object Usage {
    private const val PREFS = "arc_usage"
    private const val DATA = "data"
    private const val SAVE_DELAY_MS = 10_000L
    private const val SKIP_BEFORE_MS = 30_000L

    private val json = Json { ignoreUnknownKeys = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    @Volatile private var prefs: SharedPreferences? = null
    private var book: UsageBook? = null
    private val seenEntries = LinkedHashSet<String>()

    /** Off when the user turned learning off or paused listen history. */
    @Volatile var enabled = true

    /** The album, artist or playlist page on screen, so a play started there is counted for it. */
    @Volatile var page: String? = null
        private set

    /** The last source a queue was started from, so a skip counts against it too. */
    private var source: String? = null

    fun init(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = UsageBook(loadFrom(sp))
        synchronized(this) {
            prefs = sp
            if (book == null) book = loaded
        }
    }

    /** One key per YouTube list: tuned radios by their tuning (the seed song changes each time), other mixes by id. */
    fun listKey(id: String): String =
        when {
            id.startsWith("RDAT") -> "radio:${id.take(7)}"
            id.startsWith("RD") -> "mix:$id"
            else -> "playlist:${id.removePrefix("VL")}"
        }

    /** Called for every screen shown; counts an open the first time each back stack entry appears. */
    fun onScreen(entryId: String?, route: String?, args: Bundle?) {
        val kind = route?.substringBefore('/')?.let(PAGE_KINDS::get)
        val arg = route?.let { ARG.find(it)?.groupValues?.get(1) }
        val id = arg?.let { args?.getString(it) }
        page =
            when {
                kind == null || id == null -> null
                kind == "playlist" -> listKey(id)
                else -> "$kind:$id"
            }
        val key = page ?: return
        if (entryId == null || !seenEntries.add(entryId)) return
        if (seenEntries.size > 50) seenEntries.remove(seenEntries.first())
        record(key, null, UsageAction.OPEN)
    }

    fun played(key: String?, title: String?) {
        source = key
        if (key != null) record(key, title, UsageAction.PLAY)
    }

    fun homeTap(key: String, title: String?) = record(key, title, UsageAction.HOME_TAP)

    /** A song left for the next one within its first 30 s. */
    fun skipped(songId: String, title: String?, playedMs: Long) {
        if (playedMs >= SKIP_BEFORE_MS) return
        record("song:$songId", title, UsageAction.SKIP)
        source?.let { record(it, null, UsageAction.SKIP) }
    }

    @Synchronized
    private fun record(key: String, title: String?, action: UsageAction) {
        if (!enabled || prefs == null) return
        val currentBook = book ?: return
        currentBook.record(key, title, action, ZonedDateTime.now())
        saveJob?.cancel()
        saveJob =
            ioScope.launch {
                delay(SAVE_DELAY_MS)
                write()
            }
    }

    @Synchronized
    fun snapshot(): Map<String, UsageEntry> = book?.entries?.toMap().orEmpty()

    @Synchronized
    fun forget() {
        saveJob?.cancel()
        saveJob = null
        book?.entries?.clear()
        source = null
        val sp = prefs
        if (sp != null) {
            ioScope.launch { sp.edit().clear().apply() }
        }
    }

    private fun loadFrom(sp: SharedPreferences): MutableMap<String, UsageEntry> =
        sp.getString(DATA, null)?.let {
            runCatching { json.decodeFromString<Map<String, UsageEntry>>(it).toMutableMap() }.getOrNull()
        } ?: mutableMapOf()

    private fun write() {
        val (sp, entries) =
            synchronized(this) {
                val sp = prefs ?: return
                val current = book ?: return
                sp to current.entries.toMap()
            }
        val encoded = json.encodeToString(entries)
        sp.edit().putString(DATA, encoded).apply()
    }

    private val ARG = Regex("\\{(\\w+)\\}")
    private val PAGE_KINDS =
        mapOf(
            "album" to "album",
            "artist" to "artist",
            "online_playlist" to "playlist",
            "local_playlist" to "local_playlist",
            "auto_playlist" to "auto_playlist",
            "top_playlist" to "top_playlist",
            "youtube_browse" to "browse",
            "online_podcast" to "podcast",
        )
}
