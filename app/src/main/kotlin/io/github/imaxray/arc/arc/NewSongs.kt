package io.github.imaxray.arc.arc

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.library.QualityTier
import io.github.imaxray.arc.library.SongQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/** Swiping the folded new-songs stack on Home clears every card in it, not only the top one. */
val ArcNewSwipeStackKey = booleanPreferencesKey("arcNewSwipeStack")

data class OwnSongStamp(val id: String, val totalPlayTime: Long, val inLibrary: LocalDateTime?)

/**
 * New music files from the phone, Drive and Untitled. A new song waits in a notice on Home until the notice is swiped
 * away or the song is played, and stays marked in the library until it is played or the Library button is held. The
 * dots leading to Recent go once Recent is opened.
 * Kept in filesDir/arc-new-songs.txt, one "id, first seen, flags, format, bytes" line per own song.
 */
object NewSongs {
    data class Entry(
        val seen: Long,
        val dropped: Boolean,
        val read: Boolean,
        val format: String? = null,
        val bytes: Long = 0,
        val announced: Boolean = false,
        val checked: Boolean = false,
    )

    private val state = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val entries: StateFlow<Map<String, Entry>> = state

    @Volatile
    private var presentIds: Set<String> = emptySet()

    // A new Drive file's name and size, which the song made from it doesn't keep
    private val driveFiles = ConcurrentHashMap<String, Pair<String, Long>>()

    private fun file(context: Context) = File(context.filesDir, "arc-new-songs.txt")

    private fun lastDropFile(context: Context) = File(context.filesDir, "arc-new-songs-last.txt")

    fun noteDriveFile(id: String, name: String, size: Long?) {
        driveFiles[id] = name.substringAfterLast('.', "").uppercase() to (size ?: 0L)
    }

    /** Follows the own songs for as long as the app runs. The first run takes every song already there as seen. */
    suspend fun watch(context: Context, database: MusicDatabase) {
        val f = file(context)
        var firstRun = !f.exists()
        state.value = if (firstRun) emptyMap() else load(f)
        if (firstRun) runCatching { f.writeText("") }
        database.ownSongStamps().distinctUntilChanged().collect { stamps ->
            val present = stamps.mapTo(HashSet()) { it.id }
            presentIds = present
            update(context) { map ->
                val now = System.currentTimeMillis()
                stamps.forEach { s ->
                    val e = map[s.id]
                    when {
                        // songs from the last week still count as new the first time, so the drop isn't empty from day one
                        e == null && firstRun -> {
                            val added = s.inLibrary?.millis() ?: 0L
                            val fresh = now - added < 7 * 24 * 3600_000L
                            map[s.id] = Entry(added, dropped = !fresh, read = !fresh || s.totalPlayTime > 0, announced = !fresh, checked = !fresh)
                        }
                        e == null -> {
                            val (format, bytes) = driveFiles.remove(s.id) ?: (null to 0L)
                            map[s.id] = Entry(now, dropped = false, read = s.totalPlayTime > 0, format = format, bytes = bytes, announced = false)
                        }
                        !e.read && s.totalPlayTime > 0 -> map[s.id] = e.copy(read = true)
                    }
                }
                // A song that left (file deleted, Untitled turned off) stays known, so coming back isn't news
                map.entries.forEach { (id, e) ->
                    if (id !in present && (!e.dropped || !e.read || !e.announced || !e.checked)) {
                        map[id] = e.copy(dropped = true, read = true, announced = true, checked = true)
                    }
                }
            }
            firstRun = false
        }
    }

    /** The notice for these songs was swiped away. */
    fun drop(context: Context, ids: Collection<String>) {
        if (ids.isEmpty()) return
        runCatching { lastDropFile(context).writeText(ids.distinct().joinToString("\n")) }
        update(context) { map ->
            ids.forEach { id -> map[id]?.let { map[id] = it.copy(dropped = true, announced = true) } }
        }
    }

    /** Marks waiting songs as having played their first-appearance cue on Home. */
    fun markAnnounced(context: Context, ids: Collection<String>) = update(context) { map ->
        ids.forEach { id -> map[id]?.let { if (!it.announced) map[id] = it.copy(announced = true) } }
    }

    /** Brings the last notification batch back to Home and arms its entrance sound again. */
    fun replayLast(context: Context): Boolean {
        var replayed = false
        update(context) { map ->
            val present = presentIds
            val saved = runCatching { lastDropFile(context).readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
            val validSaved = saved.filter { id -> id in map && (present.isEmpty() || id in present) }
            val target =
                if (validSaved.isNotEmpty()) {
                    validSaved
                } else {
                    val available = map.entries.filter { (id, _) -> present.isEmpty() || id in present }
                    val waitingNow = available.filter { !it.value.dropped }.map { it.key }
                    waitingNow.ifEmpty { available.sortedByDescending { it.value.seen }.take(10).map { it.key } }
                }
            if (target.isEmpty()) return@update
            replayed = true
            target.forEach { id ->
                map[id]?.let { map[id] = it.copy(dropped = false, announced = false, read = false) }
            }
        }
        return replayed
    }

    fun readAll(context: Context) = update(context) { map ->
        map.entries.forEach { (id, e) -> if (!e.read || !e.checked) map[id] = e.copy(read = true, checked = true) }
    }

    /** Recent was opened: the dots go, the songs stay marked until played. */
    fun checkAll(context: Context) = update(context) { map ->
        map.entries.forEach { (id, e) -> if (!e.checked) map[id] = e.copy(checked = true) }
    }

    fun markPlayed(context: Context, id: String) {
        if (state.value[id]?.read != false) return
        update(context) { map -> map[id]?.let { map[id] = it.copy(read = true) } }
    }

    fun unread(entries: Map<String, Entry>): Set<String> = entries.filterValues { !it.read }.keys

    fun dotted(entries: Map<String, Entry>): Boolean = entries.values.any { !it.read && !it.checked }

    /** Songs with a notice on Home: not swiped away and not played yet. */
    fun noticed(entries: Map<String, Entry>): Set<String> = entries.filterValues { !it.dropped && !it.read }.keys

    /** Songs in the new songs list: everything not swiped away, played ones too. */
    fun kept(entries: Map<String, Entry>): Set<String> = entries.filterValues { !it.dropped }.keys

    fun unannounced(entries: Map<String, Entry>): Set<String> = entries.filterValues { !it.dropped && !it.read && !it.announced }.keys

    private fun update(context: Context, change: (MutableMap<String, Entry>) -> Unit) = synchronized(this) {
        val map = HashMap(state.value)
        change(map)
        if (map == state.value) return@synchronized
        state.value = map
        runCatching {
            file(context).writeText(
                map.entries.joinToString("") { (id, e) ->
                    val flags = "${if (e.dropped) "d" else ""}${if (e.read) "r" else ""}${if (e.announced) "a" else ""}${if (e.checked) "c" else ""}"
                    "$id\t${e.seen}\t$flags\t${e.format.orEmpty()}\t${e.bytes}\n"
                },
            )
        }
    }

    private fun load(f: File): Map<String, Entry> = runCatching {
        f.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 3) return@mapNotNull null
            val dropped = 'd' in p[2]
            val read = 'r' in p[2]
            p[0] to Entry(
                seen = p[1].toLongOrNull() ?: 0L,
                dropped = dropped,
                read = read,
                format = p.getOrNull(3)?.ifEmpty { null },
                bytes = p.getOrNull(4)?.toLongOrNull() ?: 0L,
                announced = 'a' in p[2] || dropped,
                checked = 'c' in p[2] || read,
            )
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    enum class Source { PHONE, DRIVE, UNTITLED }

    class DropSong(val song: Song, val source: Source, val tier: QualityTier, val label: String)

    fun sourceOf(id: String) = when {
        id.startsWith("DRIVE_") -> Source.DRIVE
        UntitledMusic.isUntitledSong(id) -> Source.UNTITLED
        else -> Source.PHONE
    }

    /** The songs behind [ids] with their quality, rarest first. */
    suspend fun load(context: Context, database: MusicDatabase, ids: Collection<String>): List<DropSong> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val songs = ids.chunked(500).flatMap { database.getSongsByIds(it) }
        val phone = DeviceMusic.quality(context, ids.filter { sourceOf(it) == Source.PHONE })
        val unnoted = ids.filter { sourceOf(it) == Source.DRIVE && state.value[it]?.format == null }
        if (unnoted.isNotEmpty()) {
            val found = unnoted.mapNotNull { id -> DriveMusic.fileInfo(context, id)?.let { id to it } }
            update(context) { map ->
                found.forEach { (id, file) ->
                    map[id]?.let { map[id] = it.copy(format = file.first.substringAfterLast('.', "").uppercase(), bytes = file.second) }
                }
            }
        }
        val known = state.value
        songs.map { s ->
            val source = sourceOf(s.id)
            val seconds = s.song.duration
            val (format, bits, rate, kbps) = when (source) {
                Source.PHONE -> phone[s.id].let { q -> Quad(q?.format, q?.bits, q?.sampleRate, q?.kbps ?: q?.let { SongQuality.kbps(it.bytes, seconds) }) }
                Source.DRIVE -> known[s.id].let { e -> Quad(e?.format, null, null, e?.let { SongQuality.kbps(it.bytes, seconds) }) }
                // Untitled streams a transcoded MP3 whatever the artist uploaded
                Source.UNTITLED -> Quad("MP3", null, null, null)
            }
            DropSong(s, source, SongQuality.tier(format, bits, rate, kbps), SongQuality.label(format, bits, rate, kbps))
        }.sortedWith(compareBy<DropSong> { it.tier }.thenBy { known[it.song.id]?.seen ?: 0L })
    }

    private data class Quad(val format: String?, val bits: Int?, val rate: Int?, val kbps: Int?)
}
