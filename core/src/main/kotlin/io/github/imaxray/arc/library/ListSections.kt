package io.github.imaxray.arc.library

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One named group of a sorted list. [mark] is its short form for the narrow slider, [start] its first item. */
data class ListSection(val name: String, val mark: String, val start: Int, val size: Int)

/**
 * A list put in the order of its [sections], so a section never comes back after another one has started.
 * [titled] is false when the sections are only there for the slider and get no headers in the list.
 */
class Sectioned<T>(val items: List<T>, val sections: List<ListSection>, titled: Boolean = true) {
    val hasHeaders = titled && sections.size > 1

    /** What the list shows: a header before each group (none for a single group), then its items. */
    val rows: List<ListRow<T>> = if (!hasHeaders) {
        items.mapIndexed { i, item -> ListRow.Item(item, i) }
    } else {
        sections.flatMap { s -> listOf(ListRow.Header(s)) + List(s.size) { ListRow.Item(items[s.start + it], s.start + it) } }
    }

    /** [rows] with up to [columns] items side by side. A header keeps a line to itself, and a group starts on a new one. */
    fun lines(columns: Int, headers: Boolean = true): List<List<ListRow<T>>> {
        if (!headers || !hasHeaders) return List(items.size) { ListRow.Item(items[it], it) }.chunked(columns)
        return sections.flatMap { s ->
            listOf(listOf(ListRow.Header(s))) + List(s.size) { ListRow.Item(items[s.start + it], s.start + it) }.chunked(columns)
        }
    }

    /** Long enough for its rows to make room for the slider; shorter lists are quicker to just scroll. */
    val slides = sections.isNotEmpty() && items.size >= 10

    companion object {
        fun <T> plain(items: List<T>) = Sectioned(items, emptyList())
    }
}

sealed interface ListRow<out T> {
    class Header(val section: ListSection) : ListRow<Nothing>

    class Item<T>(val value: T, val index: Int) : ListRow<T>
}

/** A place the slider can stop: the start of a section, or [part] of [parts] inside a long one. */
data class SliderStop(val section: Int, val item: Int, val part: Int, val parts: Int)

object ListSections {
    /** Groups [items] by [key], keeping the order the keys first appear in and the order inside each group. */
    fun <T, K> by(items: List<T>, key: (T) -> K, name: (K) -> String, mark: (K) -> String): Sectioned<T> {
        val groups = LinkedHashMap<K, MutableList<T>>()
        items.forEach { groups.getOrPut(key(it)) { ArrayList() }.add(it) }
        val ordered = ArrayList<T>(items.size)
        val sections = groups.map { (k, group) ->
            ListSection(name(k), mark(k), ordered.size, group.size).also { ordered.addAll(group) }
        }
        return Sectioned(ordered, sections)
    }

    fun <T> byLetter(items: List<T>, text: (T) -> String): Sectioned<T> = by(items, { letter(text(it)) }, { it }, { it })

    fun <T> byName(items: List<T>, text: (T) -> String): Sectioned<T> =
        by(items, text, { it.ifBlank { "—" } }, { letter(it) })

    /**
     * Groups by when something happened, as finely as there is something to find: a year with little in it stays one
     * group, a busy one splits into its months, and a busy month into its days. This year's names leave out the year.
     */
    fun <T> byDate(items: List<T>, today: LocalDate, locale: Locale, unknown: String, date: (T) -> LocalDateTime?): Sectioned<T> {
        val days = items.map { date(it)?.toLocalDate() }
        val many = (items.size / 20).coerceIn(4, 30)
        val perYear = days.filterNotNull().groupingBy { it.year }.eachCount()
        val perMonth = days.filterNotNull().groupingBy { YearMonth.from(it) }.eachCount()

        fun format(pattern: String, day: LocalDate) =
            DateTimeFormatter.ofPattern(pattern, locale).format(day).replaceFirstChar { it.titlecase(locale) }

        fun period(day: LocalDate): Period = when {
            perYear.getValue(day.year) <= many -> Period(day.withDayOfYear(1), Span.YEAR)
            perMonth.getValue(YearMonth.from(day)) <= many -> Period(day.withDayOfMonth(1), Span.MONTH)
            else -> Period(day, Span.DAY)
        }
        return by(
            items,
            key = { item -> date(item)?.let { period(it.toLocalDate()) } },
            name = { p ->
                val current = p?.start?.year == today.year
                when (p?.span) {
                    null -> unknown
                    Span.YEAR -> p.start.year.toString()
                    Span.MONTH -> format(if (current) "LLLL" else "LLL yyyy", p.start)
                    Span.DAY -> format(if (current) "d MMMM" else "d MMM yyyy", p.start)
                }
            },
            mark = { p ->
                when (p?.span) {
                    null -> "?"
                    Span.YEAR -> p.start.year.toString()
                    else -> format("LLL", p.start).trimEnd('.')
                }
            },
        )
    }

    /** For an order with nothing to group by, like one made by hand: the slider counts the items, 1, 10, 20 and so on. */
    fun <T> byPosition(items: List<T>): Sectioned<T> {
        val step = positionSteps.firstOrNull { items.size <= it * MAX_POSITIONS } ?: positionSteps.last()
        val sections = (0..items.size / step).map { group ->
            val from = maxOf(group * step, 1)
            val until = minOf((group + 1) * step - 1, items.size)
            ListSection(if (until > from) "$from–$until" else "$from", "$from", from - 1, until - from + 1)
        }
        return Sectioned(items, sections.filter { it.size > 0 }, titled = false)
    }

    private const val MAX_POSITIONS = 40
    private val positionSteps = listOf(10, 20, 50, 100, 200, 500, 1000)

    private enum class Span { YEAR, MONTH, DAY }

    private data class Period(val start: LocalDate, val span: Span)

    /** Groups by how long something lasted, in bands that get wider as they get longer. */
    fun <T> byTime(items: List<T>, none: String, millis: (T) -> Long): Sectioned<T> =
        by(items, { item -> timeBands.indexOfFirst { millis(item) >= it.first } }, { if (it < 0) none else timeBands[it].second }, { if (it < 0) "0" else timeBands[it].third })

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private val timeBands = listOf(
        Triple(10 * HOUR, "10 h +", "10h"),
        Triple(5 * HOUR, "5–10 h", "5h"),
        Triple(2 * HOUR, "2–5 h", "2h"),
        Triple(HOUR, "1–2 h", "1h"),
        Triple(30 * MINUTE, "30–60 min", "30m"),
        Triple(10 * MINUTE, "10–30 min", "10m"),
        Triple(MINUTE, "1–10 min", "1m"),
        Triple(1L, "< 1 min", "<1"),
    )

    fun <T> byCount(items: List<T>, count: (T) -> Int): Sectioned<T> =
        by(items, { item -> countBands.first { count(item) >= it.first } }, { it.second }, { it.second.substringBefore('–').substringBefore(' ') })

    private val countBands = listOf(100 to "100 +", 50 to "50–99", 20 to "20–49", 10 to "10–19", 5 to "5–9", 2 to "2–4", 1 to "1", Int.MIN_VALUE to "0")

    /**
     * The letter a name is filed under: accents go (É is E, Ё is Е), Japanese, Chinese and Korean get one letter each,
     * and anything that starts with a digit or a sign is "#". Invisible direction marks in front are skipped, as sorting does.
     */
    fun letter(text: String): String {
        val first = text.firstOrNull { !it.isWhitespace() && it.category != CharCategory.FORMAT } ?: return "#"
        if (!first.isLetter()) return "#"
        return when (Character.UnicodeScript.of(first.code)) {
            Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> "あ"
            Character.UnicodeScript.HAN -> "漢"
            Character.UnicodeScript.HANGUL -> "가"
            Character.UnicodeScript.CYRILLIC -> when (first) {
                'ё', 'Ё' -> "Е"
                else -> first.uppercase()
            }
            else -> if (first.code < 128) first.uppercase() else Normalizer.normalize(first.toString(), Normalizer.Form.NFD).first().uppercase()
        }
    }

    /**
     * Where the slider stops, at most [max] places. Every section gets one and a long section gets more, so its middle
     * can be reached; a list that is all one section gets one every few items. With more sections than fit, the first of each mark stays (each letter, for a list of artists)
     * and the rest are thinned out evenly.
     */
    fun stops(sections: List<ListSection>, max: Int): List<SliderStop> {
        if (sections.isEmpty() || max < 2) return emptyList()
        val total = sections.sumOf { it.size }
        val free = max - sections.size
        if (free >= 0) {
            val step = maxOf(if (sections.size == 1) 3 else LONG_SECTION, if (free == 0) Int.MAX_VALUE else total / free + 1)
            return sections.flatMapIndexed { s, section ->
                val parts = (section.size - 1) / step + 1
                List(parts) { SliderStop(s, section.start + it * (section.size / parts), it, parts) }
            }
        }
        val firsts = sections.indices.filter { it == 0 || sections[it].mark != sections[it - 1].mark }
        val kept = if (firsts.size >= max) evenly(firsts, max) else {
            val rest = sections.indices - firsts.toSet()
            (firsts + evenly(rest, max - firsts.size)).sorted()
        }
        return kept.map { SliderStop(it, sections[it].start, 0, 1) }
    }

    private fun evenly(from: List<Int>, n: Int): List<Int> =
        if (from.size <= n) from else List(n) { from[(it.toLong() * from.size / n).toInt()] }

    private const val LONG_SECTION = 30
}
