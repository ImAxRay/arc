package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AddonCreditsTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a song costs once per day, found or not, a search every time`() {
        val limits = AddonLimits()
        var use: AddonUse? = null
        use = AddonCredits.charge(use, limits, searched = false, songId = "a", now = at("2026-11-30T10:00"), zone = zone)
        use = AddonCredits.charge(use, limits, searched = false, songId = "a", now = at("2026-11-30T11:00"), zone = zone)
        use = AddonCredits.charge(use, limits, searched = true, songId = "b", now = at("2026-11-30T23:59"), zone = zone)
        assertEquals(97.75, AddonCredits.left(limits, use, at("2026-11-30T23:59"), zone), 1e-9)
        use = AddonCredits.charge(use, limits, searched = false, songId = "a", now = at("2026-12-01T08:00"), zone = zone)
        assertEquals(99.0, AddonCredits.left(limits, use, at("2026-12-01T08:00"), zone), 1e-9)
    }

    @Test
    fun `typing in what the service shows keeps the songs already paid for`() {
        val limits = AddonLimits(credits = 200.0)
        var use: AddonUse? = AddonCredits.charge(null, limits, false, "a", at("2026-11-30T10:00"), zone)
        use = AddonCredits.setLeft(use, limits, 61.0, at("2026-11-30T10:05"), zone)
        assertEquals(61.0, AddonCredits.left(limits, use, at("2026-11-30T10:05"), zone), 1e-9)
        use = AddonCredits.charge(use, limits, false, "a", at("2026-11-30T10:06"), zone)
        assertEquals(61.0, AddonCredits.left(limits, use, at("2026-11-30T10:06"), zone), 1e-9)
    }

    @Test
    fun `credits come back at local midnight, monday and the first`() {
        val use = AddonUse(spent = 40.0, since = at("2026-11-30T23:00"))
        assertEquals(100.0, AddonCredits.left(AddonLimits(refill = Refill.DAY), use, at("2026-12-01T00:00"), zone), 1e-9)
        // 2026-11-30 is a Monday: the same week until next Monday
        assertEquals(60.0, AddonCredits.left(AddonLimits(refill = Refill.WEEK), use, at("2026-12-06T23:00"), zone), 1e-9)
        assertEquals(100.0, AddonCredits.left(AddonLimits(refill = Refill.WEEK), use, at("2026-12-07T00:00"), zone), 1e-9)
        assertEquals(100.0, AddonCredits.left(AddonLimits(refill = Refill.MONTH), use, at("2026-12-01T00:00"), zone), 1e-9)
    }

    @Test
    fun `never refills on its own`() {
        val use = AddonUse(spent = 100.0, since = at("2026-01-01T00:00"))
        assertEquals(0.0, AddonCredits.left(AddonLimits(refill = Refill.NEVER), use, at("2026-11-30T12:00"), zone), 1e-9)
    }

    @Test
    fun `the service's count wins, its cached copy doesn't undo songs counted since`() {
        val limits = AddonLimits(credits = 200.0)
        val utcMidnight = java.time.Instant.parse("2026-12-02T00:00:00Z").toEpochMilli()
        var use: AddonUse? = AddonCredits.charge(null, limits, false, "a", at("2026-12-01T10:00"), zone)
        use = AddonCredits.synced(use, limits, 150.0, at("2026-12-01T12:00"), utcMidnight, at("2026-12-01T12:00"), zone)
        assertEquals(150.0, AddonCredits.left(limits, use, at("2026-12-01T12:00"), zone), 1e-9)
        use = AddonCredits.charge(use, limits, false, "b", at("2026-12-01T12:10"), zone)
        // the add-on answers from its 30-minute cache: same checkedAt, nothing changes
        assertEquals(null, AddonCredits.synced(use, limits, 150.0, at("2026-12-01T12:00"), utcMidnight, at("2026-12-01T12:20"), zone))
        assertEquals(149.0, AddonCredits.left(limits, use, at("2026-12-01T12:20"), zone), 1e-9)
        // "a" was paid for before the sync and stays paid for
        use = AddonCredits.charge(use, limits, false, "a", at("2026-12-01T12:30"), zone)
        assertEquals(149.0, AddonCredits.left(limits, use, at("2026-12-01T12:30"), zone), 1e-9)
    }

    @Test
    fun `a service reset time replaces local midnight and repeats daily`() {
        val limits = AddonLimits(credits = 200.0)
        val utcMidnight = java.time.Instant.parse("2026-12-02T00:00:00Z").toEpochMilli() // 01:00 in Berlin
        var use = AddonCredits.synced(null, limits, 150.0, at("2026-12-01T20:00"), utcMidnight, at("2026-12-01T20:00"), zone)
        assertEquals(150.0, AddonCredits.left(limits, use, at("2026-12-02T00:30"), zone), 1e-9)
        assertEquals(200.0, AddonCredits.left(limits, use, at("2026-12-02T01:00"), zone), 1e-9)
        use = AddonCredits.charge(use, limits, false, "a", at("2026-12-02T01:30"), zone)
        assertEquals(199.0, AddonCredits.left(limits, use, at("2026-12-03T00:30"), zone), 1e-9)
        assertEquals(200.0, AddonCredits.left(limits, use, at("2026-12-03T01:00"), zone), 1e-9)
    }
}
