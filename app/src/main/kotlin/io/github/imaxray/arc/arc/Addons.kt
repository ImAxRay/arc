package io.github.imaxray.arc.arc

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.imaxray.arc.utils.ArcHttp
import io.github.imaxray.arc.utils.ArcHttp.awaitResponse
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import io.github.imaxray.arc.playback.AddonCredits
import io.github.imaxray.arc.playback.AddonHistory
import io.github.imaxray.arc.playback.AddonLimits
import io.github.imaxray.arc.playback.AddonUse
import io.github.imaxray.arc.playback.SetupCode
import java.text.Normalizer
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

val ArcAddonsOnKey = booleanPreferencesKey("arcAddonsOn")
val ArcAddonsOnlyKey = booleanPreferencesKey("arcAddonsOnly")
/** The player says where each song plays from and why no add-on played it. */
val ArcAddonNotesKey = booleanPreferencesKey("arcAddonNotes")
/** How many add-ons in the list come before Downloads. */
val ArcDownloadsAtKey = intPreferencesKey("arcDownloadsAt")
private val ArcAddonsKey = stringPreferencesKey("arcAddons")
// apart from the add-on list, so a charge doesn't look like a settings change to AddonStreams
private val ArcAddonUseKey = stringPreferencesKey("arcAddonUse")

/**
 * Music source add-ons (Beta): an add-on is a web address that answers `/manifest.json`, `/search?q=` and
 * `/stream/{id}` with JSON, the protocol BitChord's add-ons speak (BitChord, GPLv3). Nothing is run on the phone;
 * Arc only asks the add-on for a track matching the song and plays the address it returns. Arc ships no add-ons.
 */
object Addons {
    @Serializable
    data class Addon(
        val base: String,
        val name: String,
        val enabled: Boolean = true,
        val limits: AddonLimits? = null,
        /** How long a song this add-on didn't have is skipped: 0 never, [AddonHistory.FOREVER] always. */
        val skipMs: Long = 0L,
    )

    data class ResolvedStream(
        val url: String,
        val addonName: String,
        val base: String,
        val headers: Map<String, String> = emptyMap(),
    )

    sealed class LookupResult {
        data class Match(val stream: ResolvedStream) : LookupResult()

        data class Miss(val reason: String) : LookupResult()
    }

    @Serializable
    private data class Manifest(
        val id: String = "",
        val name: String = "",
        val settings: List<Setting> = emptyList(),
        val bitchordAuth: JsonElement? = null,
        val directVideoId: Boolean = false,
    )

    @Serializable
    private data class Setting(val key: String = "", val default: JsonElement? = null, val options: List<Option> = emptyList())

    @Serializable
    private data class Option(val value: JsonElement? = null)

    @Serializable
    private data class SearchResponse(val tracks: List<Track> = emptyList())

    @Serializable
    private data class Track(
        val id: String = "",
        val title: String = "",
        val artist: String = "",
        val duration: Double? = null,
    )

    @Serializable
    private data class Stream(
        val url: String = "",
        val headers: Map<String, String> = emptyMap(),
        @SerialName("error") val error: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http by lazy {
        ArcHttp.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
    }
    private val manifests = HashMap<String, Manifest>()

    fun list(context: Context): Flow<List<Addon>> = context.dataStore.data.map { prefs -> decode(prefs[ArcAddonsKey]) }

    /** Credits each add-on has left, by address, for add-ons with limits. */
    fun creditsLeft(context: Context): Flow<Map<String, Double>> =
        context.dataStore.data.map { prefs ->
            val use = decodeUse(prefs[ArcAddonUseKey])
            val now = System.currentTimeMillis()
            decode(prefs[ArcAddonsKey]).mapNotNull { a -> a.limits?.let { a.base to AddonCredits.left(it, use[a.base], now, ZoneId.systemDefault()) } }.toMap()
        }

    private fun decodeUse(raw: String?): Map<String, AddonUse> = raw?.let { runCatching { json.decodeFromString<Map<String, AddonUse>>(it) }.getOrNull() }.orEmpty()

    suspend fun setLimits(context: Context, addon: Addon, limits: AddonLimits?) {
        context.dataStore.edit { prefs ->
            prefs[ArcAddonsKey] = json.encodeToString(decode(prefs[ArcAddonsKey]).map { if (it.base == addon.base) it.copy(limits = limits) else it })
        }
    }

    suspend fun setSkip(context: Context, addon: Addon, skipMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[ArcAddonsKey] = json.encodeToString(decode(prefs[ArcAddonsKey]).map { if (it.base == addon.base) it.copy(skipMs = skipMs) else it })
        }
    }

    @Serializable
    private data class CatalogResponse(val tracks: List<CatalogTrack> = emptyList())

    @Serializable
    private data class CatalogTrack(val id: String = "")

    /**
     * Asks each enabled add-on for `/catalog`, the songs it has (optional in the protocol), at most once an hour
     * each. An add-on that doesn't answer it is remembered as such for the hour too.
     */
    suspend fun syncCatalogs(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        if (prefs[ArcAddonsOnKey] != true) return@withContext
        AddonLists.load(context)
        val now = System.currentTimeMillis()
        for (addon in decode(prefs[ArcAddonsKey]).filter { it.enabled }) {
            if (!force && now - AddonLists.catalogAt(addon.base) < CATALOG_EVERY_MS) continue
            val answer = runCatching { get<CatalogResponse>(endpoint(addon.base, listOf("catalog"), emptyMap()), catalogHttp) }
            if (answer.isFailure) continue // unreachable now (away from home): try again next time
            val tracks = answer.getOrNull()
            AddonLists.setCatalog(
                context,
                addon.base,
                AddonLists.Catalog(tracks?.tracks.orEmpty().mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet(), now, answered = tracks != null),
            )
        }
    }

    private const val CATALOG_EVERY_MS = 60 * 60_000L

    @Serializable
    private data class Setup(val v: Int = 1, val addons: List<Addon> = emptyList())

    private const val SHARE_LINK = "https://imaxray.github.io/arc/addons#"

    /** A shared setup opened from a link, waiting for Add-ons settings to ask which add-ons to add. */
    val pendingImport = kotlinx.coroutines.flow.MutableStateFlow<List<Addon>?>(null)

    fun isSetupLink(uri: android.net.Uri): Boolean =
        uri.scheme == "arcmusic" && uri.host == "addons" || uri.host == "imaxray.github.io" && uri.path.orEmpty().startsWith("/arc/addons")

    /** A link holding [addons]' addresses, names, Limits and skip settings, after the `#` so no server sees it. */
    fun shareLink(addons: List<Addon>): String = SHARE_LINK + encodeSetup(addons)

    /** The same setup as a file's text. */
    fun shareFile(addons: List<Addon>): String = json.encodeToString(Setup(addons = addons.map { it.copy(enabled = true) }))

    private fun encodeSetup(addons: List<Addon>): String = SetupCode.encode(shareFile(addons))

    /** The add-ons in a share link (https or arcmusic://addons?d=), a bare code, or a setup file's text; null if none. */
    fun readSetup(text: String): List<Addon>? =
        SetupCode.read(text)
            ?.let { runCatching { json.decodeFromString<Setup>(it).addons }.getOrNull() }
            ?.filter { it.base.startsWith("http") }
            ?.takeIf { it.isNotEmpty() }

    /** Adds each shared add-on the way [add] does (it must answer), then puts its Limits and skip setting on. */
    suspend fun import(context: Context, shared: List<Addon>): List<Pair<Addon, Result<Addon>>> =
        shared.map { s ->
            s to add(context, s.base).onSuccess { added ->
                if (s.limits != null) setLimits(context, added, s.limits)
                if (s.skipMs != 0L) setSkip(context, added, s.skipMs)
            }
        }

    /** Matches Arc's count to the [left] credits the add-on's service shows. */
    suspend fun setCreditsLeft(context: Context, addon: Addon, limits: AddonLimits, left: Double) =
        editUse(context, addon) { AddonCredits.setLeft(it, limits, left, System.currentTimeMillis(), ZoneId.systemDefault()) }

    private suspend fun editUse(context: Context, addon: Addon, change: (AddonUse?) -> AddonUse?) {
        context.dataStore.edit { prefs ->
            val use = decodeUse(prefs[ArcAddonUseKey])
            val changed = change(use[addon.base]) ?: return@edit
            prefs[ArcAddonUseKey] = json.encodeToString(use + (addon.base to changed))
        }
    }

    @Serializable
    private data class Credits(val left: Double, val limit: Double = 0.0, val checkedAt: Long = 0L, val resetsAt: Long = 0L)

    /**
     * Asks each enabled add-on with Limits that answers `/credits` for its service's real count. The add-on decides
     * how often it really asks its service (the Muzo Worker: every 30 minutes); between answers Arc counts songs itself.
     */
    suspend fun syncCredits(context: Context) = withContext(Dispatchers.IO) {
        val addons = decode(context.dataStore.data.first()[ArcAddonsKey]).filter { it.enabled && it.limits != null }
        for (addon in addons) {
            val credits = runCatching { get<Credits>(endpoint(addon.base, listOf("credits"), emptyMap())) }.getOrNull() ?: continue
            var limits = addon.limits!!
            if (credits.limit > 0.0 && credits.limit != limits.credits) {
                limits = limits.copy(credits = credits.limit)
                setLimits(context, addon, limits)
            }
            editUse(context, addon) {
                AddonCredits.synced(it, limits, credits.left, credits.checkedAt, credits.resetsAt, System.currentTimeMillis(), ZoneId.systemDefault())
            }
        }
    }

    /** Whether the add-on looks songs up by name (a search) instead of taking the YouTube id directly. */
    suspend fun usesSearch(addon: Addon): Boolean = withContext(Dispatchers.IO) { runCatching { manifest(addon.base)?.directVideoId != true }.getOrDefault(true) }

    internal fun decode(raw: String?): List<Addon> = raw?.let { runCatching { json.decodeFromString<List<Addon>>(it) }.getOrNull() }.orEmpty()

    /** The list without [base], keeping Downloads under the same add-ons. */
    private fun MutablePreferences.without(base: String): List<Addon> {
        val addons = decode(this[ArcAddonsKey])
        val downloadsAt = this[ArcDownloadsAtKey] ?: 0
        if (addons.indexOfFirst { it.base == base } in 0 until downloadsAt) this[ArcDownloadsAtKey] = downloadsAt - 1
        return addons.filterNot { it.base == base }
    }

    /** Checks the address answers like an add-on and adds it under the name it gives itself. */
    suspend fun add(context: Context, raw: String): Result<Addon> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBase(raw)
            synchronized(manifests) { manifests.remove(base) }
            val manifest = manifest(base) ?: error("No add-on answers at that address")
            // these add-ons check they are talking to the official BitChord app and refuse every other one
            if (manifest.bitchordAuth?.text().let { it == "true" || it == "1" }) error("This add-on only works in the BitChord app")
            val addon = Addon(base, manifest.name.ifBlank { base.toHttpUrlOrNull()?.host ?: base })
            failedAt.remove(base)
            context.dataStore.edit { it[ArcAddonsKey] = json.encodeToString(it.without(base) + addon) }
            addon
        }
    }

    suspend fun remove(context: Context, addon: Addon) {
        failedAt.remove(addon.base)
        synchronized(manifests) { manifests.remove(addon.base) }
        context.dataStore.edit { it[ArcAddonsKey] = json.encodeToString(it.without(addon.base)) }
    }

    suspend fun setEnabled(context: Context, addon: Addon, enabled: Boolean) {
        if (enabled) failedAt.remove(addon.base)
        context.dataStore.edit { prefs ->
            prefs[ArcAddonsKey] = json.encodeToString(decode(prefs[ArcAddonsKey]).map { if (it.base == addon.base) it.copy(enabled = enabled) else it })
        }
    }

    /** Saves the add-ons in the order of [bases] (earlier ones are asked first), with Downloads after [downloadsAt] of them. */
    suspend fun reorder(context: Context, bases: List<String>, downloadsAt: Int) {
        context.dataStore.edit { prefs ->
            val addons = decode(prefs[ArcAddonsKey])
            val ordered = bases.mapNotNull { base -> addons.firstOrNull { it.base == base } } + addons.filterNot { it.base in bases }
            prefs[ArcAddonsKey] = json.encodeToString(ordered)
            prefs[ArcDownloadsAtKey] = downloadsAt.coerceIn(0, ordered.size)
        }
    }

    private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val FAILED_REST_MS = 10 * 60_000L

    /** A playable address for the song from the first enabled add-on that has a close enough match. */
    suspend fun streamFor(
        context: Context,
        title: String,
        artist: String,
        durationSeconds: Int,
        strictOnly: Boolean = false,
        videoId: String? = null,
        limit: Int? = null,
        only: String? = null,
        skipLimited: Boolean = false,
    ): LookupResult = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        if (prefs[ArcAddonsOnKey] != true) return@withContext LookupResult.Miss("Add-ons are disabled")
        val enabledAddons = decode(prefs[ArcAddonsKey]).let { if (limit != null) it.take(limit) else it }.filter { it.enabled && (only == null || it.base == only) }
        if (enabledAddons.isEmpty()) return@withContext LookupResult.Miss("No enabled add-ons")

        val now = System.currentTimeMillis()
        val use by lazy { decodeUse(prefs[ArcAddonUseKey]) }
        var lastReason = "No matching track in add-ons"
        for (addon in enabledAddons) {
            if (videoId != null && AddonLists.skips(context, addon.base, videoId, addon.skipMs, now)) {
                lastReason = "${addon.name}: skipped, missed before"
                continue
            }
            val limits = addon.limits
            if (limits != null) {
                // read-ahead would spend credits on songs that may never play
                if (skipLimited) continue
                if (AddonCredits.left(limits, use[addon.base], now, ZoneId.systemDefault()) < limits.perSong) {
                    lastReason = "${addon.name} is out of credits"
                    continue
                }
            }
            // In strict test mode, always query so fixes to an add-on take effect immediately.
            if (!strictOnly && now - (failedAt[addon.base] ?: 0L) <= FAILED_REST_MS) {
                lastReason = "${addon.name} is resting after an error"
                continue
            }
            var searched = false
            var asked = false
            val result =
                try {
                    Result.success(find(addon, title, artist, durationSeconds, videoId, { searched = true }, { asked = true }))
                } catch (e: CancellationException) {
                    // the lookup's time ran out on this add-on: rest it, as a blocking call timing out would have
                    if (e is TimeoutCancellationException && !strictOnly) failedAt[addon.base] = now
                    if (limits != null && (searched || asked)) {
                        withContext(NonCancellable) {
                            editUse(context, addon) { AddonCredits.charge(it, limits, searched, videoId.takeIf { asked }, now, ZoneId.systemDefault()) }
                        }
                    }
                    throw e
                } catch (t: Throwable) {
                    if (!strictOnly) failedAt[addon.base] = now
                    lastReason = "${addon.name}: ${t.message?.takeIf(String::isNotBlank) ?: t.javaClass.simpleName}"
                    Timber.tag("ArcAddons").w(lastReason)
                    Result.failure(t)
                }
            val found = result.getOrNull()
            if (found == null && result.isSuccess) {
                lastReason = "${addon.name}: not found"
                if (videoId != null) AddonLists.noteMiss(addon.base, videoId, now)
            }
            if (limits != null && (searched || asked)) {
                // the service was asked even if the lookup timed out meanwhile, so the charge must still be saved
                withContext(NonCancellable) {
                    editUse(context, addon) { AddonCredits.charge(it, limits, searched, videoId.takeIf { asked }, now, ZoneId.systemDefault()) }
                }
            }
            if (found != null) return@withContext LookupResult.Match(found)
        }
        LookupResult.Miss(lastReason)
    }

    private suspend fun find(
        addon: Addon,
        title: String,
        artist: String,
        durationSeconds: Int,
        videoId: String?,
        onSearch: () -> Unit,
        onStreamAsked: () -> Unit,
    ): ResolvedStream? {
        val base = addon.base
        val manifest = manifest(base)
        val params = params(manifest)
        val trackId =
            if (manifest?.directVideoId == true && !videoId.isNullOrBlank()) {
                videoId
            } else {
                // an add-on that can't answer a search is down, not missing the song: throwing rests it for a while
                onSearch()
                val search = get<SearchResponse>(endpoint(base, listOf("search"), params + ("q" to "$artist $title".trim()))) ?: throw java.io.IOException("search failed")
                val wantTitle = normalize(title)
                val wantArtist = normalize(artist)
                search.tracks.firstOrNull { track ->
                    val sameLength = durationSeconds <= 0 || track.duration == null || abs(track.duration - durationSeconds) <= 4
                    sameLength && sameSong(wantTitle, wantArtist, normalize(track.title), normalize(track.artist))
                }?.id ?: return null
            }
        onStreamAsked()
        val stream = getOrMissing<Stream>(endpoint(base, listOf("stream", trackId), params)) ?: return null
        if (stream.error != null) throw java.io.IOException(stream.error)
        val url = stream.url.takeIf { it.startsWith("http") } ?: return null
        return ResolvedStream(url = url, addonName = addon.name, base = base, headers = stream.headers)
    }

    /** The add-on's declared setting defaults, with its best listed quality asked for. */
    private fun params(manifest: Manifest?): Map<String, String> {
        if (manifest == null) return mapOf("quality" to "LOSSLESS")
        val params = LinkedHashMap<String, String>()
        manifest.settings.forEach { s -> s.default?.text()?.let { if (s.key.isNotBlank()) params[s.key] = it } }
        params["quality"] = manifest.settings.firstOrNull { it.key == "quality" }?.options?.firstOrNull()?.value?.text() ?: "LOSSLESS"
        return params
    }

    private suspend fun manifest(base: String): Manifest? =
        synchronized(manifests) { manifests[base] } ?: get<Manifest>("$base/manifest.json")?.also { synchronized(manifests) { manifests[base] = it } }

    private fun endpoint(base: String, path: List<String>, query: Map<String, String>): String {
        val builder: HttpUrl.Builder = base.toHttpUrlOrNull()?.newBuilder() ?: error("Bad add-on address")
        // ids go in as path segments so one holding a / or ? can't turn into another request
        path.forEach { builder.addPathSegment(it) }
        query.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    private suspend inline fun <reified T> get(url: String, client: OkHttpClient = http): T? =
        client.newCall(Request.Builder().url(url).build()).awaitResponse().use { response ->
            if (!response.isSuccessful) return null
            json.decodeFromString<T>(response.body.string())
        }

    /** Null only when the add-on says it doesn't have it (404); any other failure throws, so it isn't taken for a miss. */
    private suspend inline fun <reified T> getOrMissing(url: String): T? =
        http.newCall(Request.Builder().url(url).build()).awaitResponse().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            json.decodeFromString<T>(response.body.string())
        }

    // a catalog can take a while: the Muzo Worker reads every saved song before answering
    private val catalogHttp by lazy { http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build() }

    private fun normalizeBase(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.endsWith(".json", ignoreCase = true)) trimmed.substringBeforeLast('/') else trimmed
    }

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.contentOrNull

    /** On normalized names. One that normalizes to nothing ("???") says nothing, and must not match every song. */
    internal fun sameSong(wantTitle: String, wantArtist: String, title: String, artist: String): Boolean =
        (title == wantTitle || (title.isNotEmpty() && wantTitle.isNotEmpty() && (title.startsWith(wantTitle) || wantTitle.startsWith(title)))) &&
            (wantArtist.isEmpty() || (artist.isNotEmpty() && (artist.contains(wantArtist) || wantArtist.contains(artist))))

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\(.*?\\)|\\[.*?]|- remaster.*|feat\\..*"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
}
