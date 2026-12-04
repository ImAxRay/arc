package io.github.imaxray.arc.usage

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.math.pow

/** What Arc has counted about one album, playlist, mix, page or song. */
@Serializable
data class UsageEntry(
    val title: String? = null,
    val plays: Int = 0,
    val opens: Int = 0,
    val homeTaps: Int = 0,
    val skips: Int = 0,
    val score: Double = 0.0,
    val first: Long = 0,
    val last: Long = 0,
    /** Uses by time of day: night (0-6), morning (6-12), afternoon (12-18), evening (18-24). */
    val hours: List<Int> = listOf(0, 0, 0, 0),
    val weekend: Int = 0,
)

enum class UsageAction(val weight: Double) { PLAY(1.0), OPEN(0.5), HOME_TAP(1.0), SKIP(0.0) }

/** The counting itself, kept free of Android so it can be tested; [Usage] keeps it on disk. */
class UsageBook(val entries: MutableMap<String, UsageEntry> = mutableMapOf()) {
    fun record(key: String, title: String?, action: UsageAction, now: ZonedDateTime) {
        val at = now.toInstant().toEpochMilli()
        val old = entries[key] ?: UsageEntry(first = at)
        entries[key] =
            old.copy(
                title = title?.takeIf { it.isNotBlank() } ?: old.title,
                plays = old.plays + if (action == UsageAction.PLAY) 1 else 0,
                opens = old.opens + if (action == UsageAction.OPEN) 1 else 0,
                homeTaps = old.homeTaps + if (action == UsageAction.HOME_TAP) 1 else 0,
                skips = old.skips + if (action == UsageAction.SKIP) 1 else 0,
                score = scoreAt(old, at) + action.weight,
                last = at,
                hours = old.hours.toMutableList().also { it[now.hour / 6]++ },
                weekend = old.weekend + if (now.dayOfWeek >= DayOfWeek.SATURDAY) 1 else 0,
            )
        if (entries.size > MAX_ENTRIES) {
            entries.keys.filter { it != key }.minByOrNull { scoreAt(entries.getValue(it), at) }?.let(entries::remove)
        }
    }

    companion object {
        const val MAX_ENTRIES = 500
        const val HALF_LIFE_MS = 14L * 24 * 60 * 60 * 1000

        /** The score as it stands at [at]: it halves every two weeks without use. */
        fun scoreAt(entry: UsageEntry, at: Long): Double =
            if (entry.last == 0L) 0.0 else entry.score * 0.5.pow((at - entry.last).coerceAtLeast(0).toDouble() / HALF_LIFE_MS)
    }
}
