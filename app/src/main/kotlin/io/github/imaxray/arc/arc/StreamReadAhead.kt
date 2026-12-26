package io.github.imaxray.arc.arc

import android.content.Context
import android.net.ConnectivityManager
import android.os.PowerManager
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import io.github.imaxray.arc.playback.ReadAheadPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import timber.log.Timber
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves the streams of songs the user is likely to tap next and reads their first bytes
 * into the player cache, so the tap starts from disk instead of waiting on two round trips.
 * Not at all in battery saver; how much per song is [ReadAheadPlan].
 */
internal class StreamReadAhead(
    private val context: Context,
    private val scope: CoroutineScope,
    private val connectivity: () -> ConnectivityManager?,
    private val isPlaybackBuffering: () -> Boolean = { false },
    dataSource: () -> DataSource.Factory,
) {
    // Bounded LRU of bytes already asked for per song, so a bigger read later still runs
    // without growing unboundedly over a long service lifetime.
    private val warmedLock = Any()
    private val warmedStreams =
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
                size > MAX_WARMED_ENTRIES
        }
    private val warmDataSource by lazy(dataSource)
    private val warmSlots = Semaphore(3)
    private val backgroundJobs = Collections.newSetFromMap(ConcurrentHashMap<Job, Boolean>())

    private companion object {
        const val MAX_WARMED_ENTRIES = 256
    }

    /** Cancels pending speculative warms so an active song switch gets the full connection pool and bandwidth. */
    fun yieldToPlayback() {
        val snapshot = backgroundJobs.toList()
        snapshot.forEach { it.cancel() }
    }

    // A run of skips outpaces the player's own preload of one song, so the next few in play order are warmed
    // once the current song is ready (after BitChord's AudioCache.prefetchQueue).
    fun warmUpcoming(player: Player) {
        if (player.playbackState != Player.STATE_READY) return
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        val ids = ArrayList<String>(ReadAheadPlan.QUEUE_LOOKAHEAD)
        var idx = player.currentMediaItemIndex
        while (ids.size < ReadAheadPlan.QUEUE_LOOKAHEAD) {
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (idx == C.INDEX_UNSET) break
            ids += player.getMediaItemAt(idx).mediaId
        }
        warm(ids)
    }

    fun warm(mediaIds: List<String>, why: String = "queue") {
        // Screens can ask before the service has finished starting; reading ahead is only a head start, so skip it then.
        val connectivityManager = connectivity() ?: return
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return
        val speculative = why != "press"
        if (speculative && isPlaybackBuffering()) return
        @Suppress("NAME_SHADOWING") val mediaIds = mediaIds.filterNot { DeviceMusic.isDeviceSong(it) || UntitledMusic.isUntitledSong(it) || BundledTracks.isBundled(it) }
        val wanted = ReadAheadPlan.plan(mediaIds, why, connectivityManager.isActiveNetworkMetered, DriveMusic::isDriveSong)
            .filter { (id, length) ->
                synchronized(warmedLock) {
                    val asked = warmedStreams[id] ?: 0L
                    if (asked < length) warmedStreams[id] = length
                    asked < length
                }
            }
        if (wanted.isEmpty()) return
        Timber.tag("ArcStart").i("reading ahead for $why: ${wanted.joinToString { it.first }}")
        wanted.forEach { (id, length) ->
            var job: Job? = null
            job = scope.launch(Dispatchers.IO) {
                var acquired = false
                var completed = false
                try {
                    if (why != "press") {
                        warmSlots.acquire()
                        acquired = true
                        if (isPlaybackBuffering()) return@launch
                    }
                    val buffer = ByteArray(16 * 1024)
                    val source = warmDataSource.createDataSource()
                    try {
                        currentCoroutineContext().ensureActive()
                        var left = source.open(DataSpec.Builder().setUri(id.toUri()).setKey(id).setLength(length).build())
                        if (left <= 0L) left = length
                        while (left > 0L) {
                            currentCoroutineContext().ensureActive()
                            val read = source.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            if (read == C.RESULT_END_OF_INPUT) break
                            left -= read
                        }
                        completed = true
                    } finally {
                        runCatching { source.close() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Timber.tag("ArcStart").i("read-ahead skipped for $id: ${t.message}")
                } finally {
                    if (!completed) {
                        synchronized(warmedLock) {
                            if (warmedStreams[id] == length) warmedStreams.remove(id)
                        }
                    }
                    if (acquired) warmSlots.release()
                    job?.let { backgroundJobs.remove(it) }
                }
            }
            if (speculative && why != "queue") {
                backgroundJobs.add(job)
                if (job.isCompleted) backgroundJobs.remove(job)
            }
        }
    }
}
