package io.github.imaxray.arc.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class ListSectionsTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun dated(days: List<LocalDate>) = ListSections.byDate(days, today, Locale.ENGLISH, "?") { it.atStartOfDay() }

    private fun <T> check(list: Sectioned<T>) {
        assertEquals(list.sections.size, list.sections.map { it.name }.toSet().size)
        var at = 0
        list.sections.forEach { assertEquals(at, it.start); at += it.size }
        assertEquals(list.items.size, at)
    }

    @Test
    fun busyMonthsSplitIntoDaysAndQuietYearsStayWhole() {
        val days = List(3) { LocalDate.of(2023, 1 + it, 5) } +
            List(20) { LocalDate.of(2025, 1 + it % 10, 1) } +
            List(40) { LocalDate.of(2026, 12, 1 + it % 4) }
        val names = dated(days.sorted()).also(::check).sections.map { it.name }
        assertEquals("2023", names.first())
        assertTrue("Mar 2025" in names)
        assertEquals(listOf("1 December", "2 December", "3 December", "4 December"), names.takeLast(4))
    }

    @Test
    fun aSectionNeverComesBackInEitherDirection() {
        val mixed = listOf("Queen", "ABBA", "Queen", "Élan", "abba", "Ёлка", "Еда", "怪物", "うっせぇわ", "可愛く", "50 Cent")
        listOf(mixed, mixed.reversed()).forEach {
            check(ListSections.byLetter(it) { s -> s })
            check(ListSections.byName(it) { s -> s })
        }
        assertEquals(listOf("A", "E", "Е", "Ш", "漢", "あ", "#", "T"), listOf("abba", "Élan", "ёлка", "шум", "怪", "う", "50", "\u200eTemper").map(ListSections::letter))
    }

    @Test
    fun bandsCoverEverything() {
        val times = listOf(0L, 1, 59_999, 60_000, 3_600_000, 40_000_000)
        assertEquals(listOf("Never", "< 1 min", "1–10 min", "1–2 h", "10 h +"), ListSections.byTime(times, "Never") { it }.also(::check).sections.map { it.name })
        assertEquals(listOf("0", "1", "2–4", "100 +"), ListSections.byCount(listOf(0, 1, 3, 250)) { it }.sections.map { it.name })
    }

    @Test
    fun aListThatIsAllOneGroupStillHasStops() {
        fun stops(size: Int) = ListSections.stops(listOf(ListSection("23 December", "Dec", 0, size)), 40)
        assertEquals(listOf(0, 3, 6, 9), stops(12).map { it.item })
        assertTrue(stops(2_000).size in 30..40)
        assertTrue(stops(2_000).last().item < 2_000)
        assertTrue(Sectioned(List(10) { it }, listOf(ListSection("x", "x", 0, 10))).slides)
        assertFalse(Sectioned.plain(List(100) { it }).slides)
    }

    @Test
    fun anOrderWithNothingToGroupByIsCounted() {
        val list = ListSections.byPosition(List(25) { it })
        check(list)
        assertEquals(listOf("1–9", "10–19", "20–25"), list.sections.map { it.name })
        assertEquals(listOf("1", "10", "20"), list.sections.map { it.mark })
        assertEquals(9, list.items[list.sections[1].start])
        assertTrue(list.slides)
        assertTrue(list.rows.none { it is ListRow.Header } && list.lines(1).size == 25)
        assertEquals("20", ListSections.byPosition(List(20) { it }).sections.last().name)
        listOf(0, 1, 9, 10, 400, 401, 7_820, 90_000).forEach { size ->
            val sections = ListSections.byPosition(List(size) { it }).sections
            assertEquals(size, sections.sumOf { it.size })
            assertTrue(sections.size <= 91)
        }
    }

    @Test
    fun stopsReachIntoLongSectionsAndKeepEveryLetter() {
        val one = listOf(ListSection("x", "x", 0, 10), ListSection("import", "i", 10, 200))
        val stops = ListSections.stops(one, 30)
        assertTrue(stops.size in 3..30)
        assertTrue(stops.zipWithNext().all { (a, b) -> a.item < b.item })

        val artists = ('A'..'Z').flatMap { c -> List(12) { "$c$it" } }.mapIndexed { i, n -> ListSection(n, n.take(1), i, 1) }
        val thinned = ListSections.stops(artists, 40)
        assertEquals(40, thinned.size)
        assertEquals(26, thinned.map { artists[it.section].mark }.toSet().size)
        assertTrue(ListSections.stops(emptyList(), 40).isEmpty())
    }

    @Test
    fun columnsKeepTheOrderAndStartEveryGroupOnItsOwnLine() {
        val list = ListSections.byLetter(listOf("Ann", "Abe", "Al", "Bo", "Cy", "Cat")) { it }
        fun shape(lines: List<List<ListRow<String>>>) = lines.map { line -> line.joinToString(" ") { if (it is ListRow.Item) it.value else (it as ListRow.Header).section.name + ":" } }
        assertEquals(listOf("A:", "Ann Abe", "Al", "B:", "Bo", "C:", "Cy Cat"), shape(list.lines(2)))
        assertEquals(listOf("Ann Abe", "Al Bo", "Cy Cat"), shape(list.lines(2, headers = false)))
        assertEquals(list.rows.size, list.lines(1).size)
        assertEquals(emptyList<String>(), shape(Sectioned.plain(emptyList<String>()).lines(2)))
    }
}
