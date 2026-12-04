package io.github.imaxray.arc.playback

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** How often an add-on's credits come back. */
enum class Refill { DAY, WEEK, MONTH, NEVER }

/** A credit budget the user sets on an add-on; costs are what the add-on's service takes per song and per search. */
@Serializable
data class AddonLimits(
    val credits: Double = 100.0,
    val perSong: Double = 1.0,
    val perSearch: Double = 0.25,
    val refill: Refill = Refill.DAY,
)

/**
 * Credits spent since [since] (the last charge), and the songs already paid for in this period. [checkedAt] is when
 * the add-on's service last told its real count; [resetsAt] is when the service gives credits back, if it said.
 */
@Serializable
data class AddonUse(
    val spent: Double = 0.0,
    val since: Long = 0L,
    val songs: List<String> = emptyList(),
    val checkedAt: Long = 0L,
    val resetsAt: Long = 0L,
)

object AddonCredits {
    /** Credits spent in the current period: a charge from before the last refill no longer counts. */
    fun spent(use: AddonUse?, refill: Refill, now: Long, zone: ZoneId): Double = current(use, refill, now, zone)?.spent ?: 0.0

    /** [use] if it still belongs to the current period: the service's own reset time wins over local midnight. */
    private fun current(use: AddonUse?, refill: Refill, now: Long, zone: ZoneId): AddonUse? =
        use?.takeIf { if (it.resetsAt > 0L) now < it.resetsAt else it.since >= periodStart(refill, now, zone) }

    fun left(limits: AddonLimits, use: AddonUse?, now: Long, zone: ZoneId): Double =
        limits.credits - spent(use, limits.refill, now, zone)

    /**
     * [use] after one lookup at [now]: a search costs every time, a song only the first time in the period, found or
     * not, since a service like Muzo charges per song asked and the add-on remembers the answer.
     */
    fun charge(use: AddonUse?, limits: AddonLimits, searched: Boolean, songId: String?, now: Long, zone: ZoneId): AddonUse {
        val current = current(use, limits.refill, now, zone)
        val songs = current?.songs.orEmpty()
        val newSong = songId != null && songId !in songs
        val cost = (if (searched) limits.perSearch else 0.0) + (if (newSong) limits.perSong else 0.0)
        return AddonUse(
            (current?.spent ?: 0.0) + cost,
            now,
            if (newSong) (songs + songId).takeLast(MAX_SONGS) else songs,
            use?.checkedAt ?: 0L,
            nextReset(use?.resetsAt ?: 0L, limits.refill, now),
        )
    }

    /** [use] set to the [left] credits the service shows. */
    fun setLeft(use: AddonUse?, limits: AddonLimits, left: Double, now: Long, zone: ZoneId): AddonUse {
        val songs = current(use, limits.refill, now, zone)?.songs.orEmpty()
        return AddonUse(limits.credits - left, now, songs, use?.checkedAt ?: 0L, nextReset(use?.resetsAt ?: 0L, limits.refill, now))
    }

    /**
     * [use] after the add-on's service reported [left] credits at [checkedAt], resetting at [resetsAt] (0: unknown).
     * An answer no newer than the last one applied is the add-on's cached copy and changes nothing, so songs
     * counted on the phone since then stay counted.
     */
    fun synced(use: AddonUse?, limits: AddonLimits, left: Double, checkedAt: Long, resetsAt: Long, now: Long, zone: ZoneId): AddonUse? {
        if (checkedAt <= (use?.checkedAt ?: 0L)) return null
        val songs = current(use, limits.refill, now, zone)?.songs.orEmpty()
        return AddonUse(limits.credits - left, now, songs, checkedAt, nextReset(resetsAt, limits.refill, now))
    }

    // a daily reset time repeats every day; other refills fall back to local periods once it has passed
    private fun nextReset(resetsAt: Long, refill: Refill, now: Long): Long {
        if (resetsAt <= 0L) return 0L
        if (resetsAt > now) return resetsAt
        if (refill != Refill.DAY) return 0L
        return resetsAt + ((now - resetsAt) / DAY_MS + 1) * DAY_MS
    }

    private const val MAX_SONGS = 2000
    private const val DAY_MS = 24 * 60 * 60_000L

    private fun periodStart(refill: Refill, now: Long, zone: ZoneId): Long {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start =
            when (refill) {
                Refill.NEVER -> return Long.MIN_VALUE
                Refill.DAY -> day
                Refill.WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Refill.MONTH -> day.withDayOfMonth(1)
            }
        return start.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}
