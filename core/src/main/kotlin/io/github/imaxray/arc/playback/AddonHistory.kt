package io.github.imaxray.arc.playback

import kotlinx.serialization.Serializable

/** A song an add-on answered "not found" for: when, and where it played from instead (an add-on name or a source). */
@Serializable
data class AddonMiss(val at: Long, val from: String? = null)

/** One add-on's history: songs that played from it, and songs it was asked about and didn't have. */
@Serializable
data class AddonLog(
    val played: Map<String, Long> = emptyMap(),
    val missed: Map<String, AddonMiss> = emptyMap(),
)

object AddonHistory {
    const val CAP = 2000

    /** Skip-setting values in ms: 0 never skips, [FOREVER] always skips a known miss. */
    const val FOREVER = -1L
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /** The skip slider's stops, Never first and Forever last; the steps grow as the time gets longer. */
    val SKIP_STOPS = listOf(0L, HOUR, 3 * HOUR, 6 * HOUR, 12 * HOUR, DAY, 2 * DAY, 3 * DAY, 7 * DAY, 14 * DAY, 30 * DAY, 90 * DAY, FOREVER)

    /** The stop closest to [skipMs], for a value saved before the stops changed. */
    fun stopOf(skipMs: Long): Int =
        when {
            skipMs == FOREVER -> SKIP_STOPS.lastIndex
            skipMs <= 0L -> 0
            else -> SKIP_STOPS.indices.filter { SKIP_STOPS[it] > 0L }.minBy { kotlin.math.abs(SKIP_STOPS[it] - skipMs) }
        }

    /** The song played from this add-on; returns the new log and whether it was a miss before (now found). */
    fun played(log: AddonLog, id: String, now: Long): Pair<AddonLog, Boolean> {
        val wasMissed = id in log.missed
        if (!wasMissed && id in log.played) return log to false
        return AddonLog(played = capped(log.played + (id to now)) { it }, missed = log.missed - id) to wasMissed
    }

    /** The add-on said it doesn't have the song: it leaves Played (the file may be gone) and goes to Missed. */
    fun missed(log: AddonLog, id: String, now: Long, from: String?): AddonLog =
        AddonLog(played = log.played - id, missed = capped(log.missed + (id to AddonMiss(now, from))) { it.at })

    /** Whether the add-on shouldn't be asked about [id] again yet, with the add-on's skip setting [skipMs]. */
    fun skips(log: AddonLog?, id: String, skipMs: Long, now: Long): Boolean {
        val miss = log?.missed?.get(id) ?: return false
        return when {
            skipMs == FOREVER -> true
            skipMs <= 0L -> false
            else -> now - miss.at < skipMs
        }
    }

    private fun <V> capped(map: Map<String, V>, at: (V) -> Long): Map<String, V> =
        if (map.size <= CAP) map else map.entries.sortedByDescending { at(it.value) }.take(CAP).associate { it.key to it.value }
}
