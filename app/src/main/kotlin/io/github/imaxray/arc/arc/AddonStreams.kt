package io.github.imaxray.arc.arc

import android.content.Context
import androidx.core.net.toUri
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.datasource.DataSpec
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.playback.PlaybackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/**
 * Plays the song from an enabled add-on (Beta) when one has a match. Preferences are observed in memory
 * so stream chunk resolution never blocks on DataStore; each add-on's bytes are cached under its own key
 * (`addon:<add-on>:<id>`), so they never mix with YouTube's or another add-on's.
 */
internal class AddonStreams(private val context: Context, private val database: MusicDatabase) {
    sealed class Resolution {
        data object Disabled : Resolution()

        data class Matched(val dataSpec: DataSpec, val addonName: String) : Resolution()

        data class Missed(val reason: String, val strictOnly: Boolean) : Resolution()
    }

    private data class PrefSnapshot(val enabled: Boolean, val strictOnly: Boolean, val rawAddons: String?, val downloadsAt: Int)

    // songs an add-on was asked about, with the lookup result and timestamp
    private val addonStreams = ConcurrentHashMap<String, Pair<Addons.LookupResult, Long>>()

    private val lookupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Addons.LookupResult>>()

    @Volatile
    private var prefsLoaded = false

    @Volatile
    private var enabledFlag = false

    @Volatile
    private var strictOnlyFlag = false

    @Volatile
    private var enabledAddons: List<Addons.Addon> = emptyList()

    @Volatile
    private var downloadsAtValue = 0

    init {
        lookupScope.launch {
            context.dataStore.data
                .map { prefs ->
                    PrefSnapshot(
                        enabled = prefs[ArcAddonsOnKey] == true,
                        strictOnly = prefs[ArcAddonsOnlyKey] == true,
                        rawAddons = prefs[ARC_ADDONS_KEY],
                        downloadsAt = prefs[ArcDownloadsAtKey] ?: 0,
                    )
                }.distinctUntilChanged()
                .collect { snap ->
                    val changed = prefsLoaded && (enabledFlag != snap.enabled || strictOnlyFlag != snap.strictOnly)
                    enabledFlag = snap.enabled
                    strictOnlyFlag = snap.strictOnly
                    enabledAddons = Addons.decode(snap.rawAddons).filter { it.enabled }
                    downloadsAtValue = snap.downloadsAt
                    prefsLoaded = true
                    // Clear remembered answers whenever add-on config or toggles change so retries are immediate
                    addonStreams.clear()
                    if (changed) {
                        Timber.tag("ArcAddons").i("Add-ons config updated: enabled=$enabledFlag, strictOnly=$strictOnlyFlag")
                    }
                }
        }
    }

    private fun ensurePrefsLoaded() {
        if (prefsLoaded) return
        val prefs = runBlocking(Dispatchers.IO) { context.dataStore.data.first() }
        enabledFlag = prefs[ArcAddonsOnKey] == true
        strictOnlyFlag = prefs[ArcAddonsOnlyKey] == true
        enabledAddons = Addons.decode(prefs[ARC_ADDONS_KEY]).filter { it.enabled }
        downloadsAtValue = prefs[ArcDownloadsAtKey] ?: 0
        prefsLoaded = true
    }

    val isEnabled: Boolean
        get() {
            ensurePrefsLoaded()
            return enabledFlag
        }

    val isStrictOnly: Boolean
        get() {
            ensurePrefsLoaded()
            return enabledFlag && strictOnlyFlag
        }

    val downloadsAt: Int
        get() {
            ensurePrefsLoaded()
            return downloadsAtValue
        }

    /** The cache keys the song's audio may sit under, one per enabled add-on, in the order they're asked. */
    fun cacheKeysFor(mediaId: String): List<String> {
        ensurePrefsLoaded()
        return enabledAddons.map { keyFor(it.base, mediaId) }
    }

    /** The enabled add-on whose audio is cached under [key], if any. */
    fun addonOf(key: String): Addons.Addon? = enabledAddons.firstOrNull { key.startsWith(keyFor(it.base, "")) }

    fun extractMediaId(key: String): String =
        if (key.startsWith(CACHE_KEY_PREFIX)) {
            key.removePrefix(CACHE_KEY_PREFIX).substringAfter(':', missingDelimiterValue = key.removePrefix(CACHE_KEY_PREFIX))
        } else {
            key
        }

    /**
     * Asks the first [limit] add-ons in the list (null: all), or only the add-on at [only], for the song;
     * [askAgain] skips a remembered miss. A read-ahead ([warming]) skips add-ons with credit limits.
     */
    fun resolve(
        mediaId: String,
        dataSpec: DataSpec,
        limit: Int? = null,
        askAgain: Boolean = false,
        only: String? = null,
        warming: Boolean = false,
    ): Resolution {
        if (DeviceMusic.isDeviceSong(mediaId) || DriveMusic.isDriveSong(mediaId) || UntitledMusic.isUntitledSong(mediaId)) {
            return Resolution.Disabled
        }
        ensurePrefsLoaded()
        if (!enabledFlag) return Resolution.Disabled
        val strictOnly = strictOnlyFlag
        val askAgain = askAgain || AddonLists.retrying(mediaId)

        // a read-ahead that skips limited add-ons may get another answer than the song's play, so it keeps its own
        val skipLimited = warming && enabledAddons.any { it.limits != null }
        val key =
            when {
                only != null -> keyFor(only, mediaId)
                limit != null -> "$limit:$mediaId"
                else -> mediaId
            }.let { if (skipLimited && only == null) "warm:$it" else it }
        val now = System.currentTimeMillis()
        // In strict test mode, don't cache misses so the user can retry immediately while testing their add-on
        val known =
            addonStreams[key]?.takeIf { (result, ts) ->
                now - ts < ADDON_ANSWER_MS && (!(strictOnly || askAgain) || result is Addons.LookupResult.Match)
            }
        val result =
            if (known != null) {
                known.first
            } else if (Thread.currentThread().isInterrupted) {
                Addons.LookupResult.Miss("Lookup interrupted")
            } else {
                val created = CompletableDeferred<Addons.LookupResult>()
                val existing = inFlight.putIfAbsent(key, created)
                val deferred = existing ?: created
                if (existing == null) {
                    lookupScope.launch {
                        try {
                            val song = database.song(mediaId).first()
                            val title = song?.song?.title
                            if (title == null) {
                                deferred.complete(Addons.LookupResult.Miss("Song metadata not in database"))
                                return@launch
                            }
                            val artist = song.artists.firstOrNull()?.name.orEmpty()
                            val asked = android.os.SystemClock.elapsedRealtime()
                            val resolved =
                                withTimeoutOrNull(ADDON_TIMEOUT_MS) {
                                    Addons.streamFor(
                                        context,
                                        title,
                                        artist,
                                        song.song.duration,
                                        strictOnly = strictOnly,
                                        videoId = mediaId,
                                        limit = limit,
                                        only = only,
                                        skipLimited = skipLimited,
                                    )
                                } ?: Addons.LookupResult.Miss("Add-on timed out")
                            val ts = System.currentTimeMillis()
                            if (addonStreams.size >= 256) {
                                addonStreams.entries.removeIf { ts - it.value.second >= ADDON_ANSWER_MS }
                            }
                            if (resolved is Addons.LookupResult.Match) {
                                addonStreams[key] = resolved to ts
                                // so playing the song on from this add-on's cached start doesn't ask it again
                                addonStreams[keyFor(resolved.stream.base, mediaId)] = resolved to ts
                                // the first match among the top add-ons is also the first among all of them
                                if (only == null && !skipLimited) addonStreams[mediaId] = resolved to ts
                            } else if (!strictOnly && !skipLimited) {
                                addonStreams[key] = resolved to ts
                            }
                            val label =
                                when (resolved) {
                                    is Addons.LookupResult.Match -> "match (${resolved.stream.addonName})"
                                    is Addons.LookupResult.Miss -> "miss (${resolved.reason})"
                                }
                            Timber.tag("ArcStart").i("add-ons answered for $mediaId in ${android.os.SystemClock.elapsedRealtime() - asked} ms ($label)")
                            deferred.complete(resolved)
                        } catch (e: CancellationException) {
                            deferred.complete(Addons.LookupResult.Miss("Lookup cancelled"))
                            throw e
                        } catch (t: Throwable) {
                            deferred.complete(Addons.LookupResult.Miss(t.message ?: "Add-on error"))
                        } finally {
                            inFlight.remove(key, deferred)
                        }
                    }
                }
                try {
                    runBlocking { withTimeoutOrNull(ADDON_TIMEOUT_MS + 250L) { deferred.await() } }
                        ?: Addons.LookupResult.Miss("Add-on timed out")
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    Addons.LookupResult.Miss("Lookup interrupted")
                }
            }

        return when (result) {
            is Addons.LookupResult.Match -> {
                val builder =
                    dataSpec
                        .buildUpon()
                        .setUri(result.stream.url.toUri())
                        .setKey(keyFor(result.stream.base, mediaId))
                if (result.stream.headers.isNotEmpty()) {
                    builder.setHttpRequestHeaders(dataSpec.httpRequestHeaders + result.stream.headers)
                }
                Resolution.Matched(builder.build(), result.stream.addonName)
            }

            is Addons.LookupResult.Miss -> Resolution.Missed(result.reason, strictOnly)
        }
    }

    fun close() {
        lookupScope.cancel()
        inFlight.clear()
        addonStreams.clear()
    }

    companion object {
        const val CACHE_KEY_PREFIX = "addon:"

        // no ':' in the add-on part, so the media id is everything after the second one
        private fun keyFor(base: String, mediaId: String) = "$CACHE_KEY_PREFIX${base.hashCode().toUInt().toString(16)}:$mediaId"
        private val ARC_ADDONS_KEY = stringPreferencesKey("arcAddons")
        private const val ADDON_TIMEOUT_MS = 6_000L
        private const val ADDON_ANSWER_MS = 20 * 60_000L
    }
}

/** Where recent songs played from while add-ons are on, for the player's audio details and add-on notes. */
object PlaySources {
    /** [cached]: the add-on's audio was already on the phone, nothing was asked; [why]: why no add-on played it. */
    data class Source(
        val source: PlaybackSource,
        val addonName: String?,
        val cached: Boolean = false,
        val offline: Boolean = false,
        val why: String? = null,
        val base: String? = null,
    )

    private val sources = MutableStateFlow<Map<String, Source>>(emptyMap())
    val byMediaId: StateFlow<Map<String, Source>> = sources

    fun set(mediaId: String, source: Source) {
        if (sources.value[mediaId] == source) return
        sources.update { (it - mediaId).entries.toList().takeLast(31).associate { e -> e.key to e.value } + (mediaId to source) }
    }
}
