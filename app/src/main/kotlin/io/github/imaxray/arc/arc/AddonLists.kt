package io.github.imaxray.arc.arc

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.playback.AddonHistory
import io.github.imaxray.arc.playback.AddonLog
import io.github.imaxray.arc.playback.PlaybackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Keeps each add-on's Played and Missed lists (on by default). */
val ArcAddonHistoryKey = booleanPreferencesKey("arcAddonHistory")

/**
 * Each add-on's Played and Missed lists, and the catalog of songs it says it has (`/catalog`, optional).
 * Plain files apart from the song cache, so clearing the cache keeps them. A miss is only written once the
 * song really plays, so read-ahead lookups for songs that never play don't fill the list.
 */
object AddonLists {
    @Serializable
    data class Catalog(val ids: Set<String> = emptySet(), val at: Long = 0L, val answered: Boolean = true)

    /** A song an add-on didn't have played from it for the first time. */
    data class Found(val mediaId: String, val addonName: String)

    private const val HISTORY_FILE = "arc-addon-history.json"
    private const val CATALOG_FILE = "arc-addon-catalogs.json"

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val logs = MutableStateFlow<Map<String, AddonLog>>(emptyMap())
    private val catalogFlow = MutableStateFlow<Map<String, Catalog>>(emptyMap())
    private val foundFlow = MutableStateFlow<Found?>(null)

    @Volatile
    private var dir: File? = null

    val byAddon: StateFlow<Map<String, AddonLog>> = logs
    val catalogs: StateFlow<Map<String, Catalog>> = catalogFlow
    val found: StateFlow<Found?> = foundFlow

    // add-ons that said "not found", by song, until the song plays
    private val pendingMisses = ConcurrentHashMap<String, MutableMap<String, Long>>()

    // "<add-on>|<song>" for songs played from that add-on's Missed list: it's asked again even when set to skip them
    private val retry: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun retry(base: String, mediaIds: List<String>) {
        retry.clear()
        mediaIds.forEach { retry.add("$base|$it") }
    }

    fun retrying(mediaId: String): Boolean = retry.any { it.endsWith("|$mediaId") }

    /** Reads the files once; call off the main thread. */
    fun load(context: Context) {
        if (dir != null) return
        synchronized(this) {
            if (dir != null) return
            val files = context.filesDir
            logs.value = read(File(files, HISTORY_FILE)) ?: emptyMap()
            catalogFlow.value = read(File(files, CATALOG_FILE)) ?: emptyMap()
            dir = files
        }
    }

    private inline fun <reified T> read(file: File): T? = runCatching { json.decodeFromString<T>(file.readText()) }.getOrNull()

    fun noteMiss(base: String, mediaId: String, now: Long) {
        if (pendingMisses.size > 256) pendingMisses.clear()
        pendingMisses.getOrPut(mediaId) { ConcurrentHashMap() }[base] = now
    }

    fun skips(context: Context, base: String, mediaId: String, skipMs: Long, now: Long): Boolean {
        if (skipMs == 0L || "$base|$mediaId" in retry) return false
        load(context)
        return AddonHistory.skips(logs.value[base], mediaId, skipMs, now)
    }

    /** The song started playing: write where it played from and which add-ons didn't have it. */
    suspend fun onPlaying(context: Context, mediaId: String) = withContext(Dispatchers.IO) {
        val misses = pendingMisses.remove(mediaId)
        val source = PlaySources.byMediaId.value[mediaId]
        val playedBase = source?.base?.takeIf { source.source == PlaybackSource.ADDONS }
        retry.removeIf { it.endsWith("|$mediaId") }
        if (playedBase == null && misses.isNullOrEmpty()) return@withContext
        if (context.dataStore.data.first()[ArcAddonHistoryKey] == false) return@withContext
        load(context)
        val from = source?.addonName ?: source?.source?.name
        val now = System.currentTimeMillis()
        mutex.withLock {
            var map = logs.value
            misses?.forEach { (base, at) ->
                if (base != playedBase) map = map + (base to AddonHistory.missed(map[base] ?: AddonLog(), mediaId, at, from))
            }
            if (playedBase != null) {
                val (log, wasMissed) = AddonHistory.played(map[playedBase] ?: AddonLog(), mediaId, now)
                map = map + (playedBase to log)
                if (wasMissed) foundFlow.value = Found(mediaId, source.addonName.orEmpty())
            }
            if (map != logs.value) {
                logs.value = map
                write(HISTORY_FILE, json.encodeToString(map))
            }
        }
    }

    suspend fun clear(context: Context, base: String, missed: Boolean) = withContext(Dispatchers.IO) {
        load(context)
        mutex.withLock {
            val log = logs.value[base] ?: return@withLock
            logs.value = logs.value + (base to if (missed) log.copy(missed = emptyMap()) else log.copy(played = emptyMap()))
            write(HISTORY_FILE, json.encodeToString(logs.value))
        }
    }

    fun catalogAt(base: String): Long = catalogFlow.value[base]?.at ?: 0L

    suspend fun setCatalog(context: Context, base: String, catalog: Catalog) = withContext(Dispatchers.IO) {
        load(context)
        mutex.withLock {
            catalogFlow.value = catalogFlow.value + (base to catalog)
            write(CATALOG_FILE, json.encodeToString(catalogFlow.value))
        }
    }

    private fun write(name: String, text: String) {
        val files = dir ?: return
        val tmp = File(files, "$name.tmp")
        tmp.writeText(text)
        tmp.renameTo(File(files, name))
    }
}
