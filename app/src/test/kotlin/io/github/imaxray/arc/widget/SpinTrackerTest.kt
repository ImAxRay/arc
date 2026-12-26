package io.github.imaxray.arc.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpinTrackerTest {
    @Test
    fun `resuming after a finished coast picks up at the resting angle`() {
        val tracker = SpinTracker()

        val start = tracker.step(nowMs = 1_000L, spinning = true, canCoast = true)
        assertEquals(0f, start.discAngle, 0.001f)
        assertTrue(start.spinning)
        assertFalse(start.coasting)

        // 450 ms of 1800 ms/turn = 90 degrees spun, then coast adds 45 degrees -> rests at 135.
        val pause = tracker.step(nowMs = 1_450L, spinning = false, canCoast = true)
        assertTrue(pause.coasting)
        assertEquals(135f, pause.discAngle, 0.001f)
        assertNull(tracker.msToNextTurn(1_450L))

        // After the 450 ms deceleration finishes, play starts right at 135 degrees.
        val resume = tracker.step(nowMs = 2_000L, spinning = true, canCoast = true)
        assertTrue(resume.spinning)
        assertFalse(resume.coasting)
        assertEquals(135f, resume.discAngle, 0.001f)
        assertEquals(start.spinSession + 1, resume.spinSession)
    }

    @Test
    fun `resuming mid-coast interpolates deceleration instead of jumping to resting stop`() {
        val tracker = SpinTracker()

        tracker.step(nowMs = 1_000L, spinning = true, canCoast = true)
        // Pause at 90 degrees -> predicts resting angle 135 degrees.
        val pause = tracker.step(nowMs = 1_450L, spinning = false, canCoast = true)
        assertEquals(135f, pause.discAngle, 0.001f)

        // Resume halfway through the 450 ms coast (t = 0.5):
        // DecelerateInterpolator(1.0): 1 - (1 - 0.5)^2 = 0.75 -> 90 + 45 * 0.75 = 123.75 deg.
        val resume = tracker.step(nowMs = 1_675L, spinning = true, canCoast = true)
        assertEquals(123.75f, resume.discAngle, 0.001f)
    }

    @Test
    fun `instant pause-play spam resumes from exact live angle with no jump`() {
        val tracker = SpinTracker()

        tracker.step(nowMs = 1_000L, spinning = true, canCoast = true)
        tracker.step(nowMs = 1_450L, spinning = false, canCoast = true)

        // Resume at the same instant (0 ms coast elapsed): must stay at 90 deg, not 135 deg.
        val resume = tracker.step(nowMs = 1_450L, spinning = true, canCoast = true)
        assertEquals(90f, resume.discAngle, 0.001f)
    }

    @Test
    fun `rapid pause-play-pause-play stays continuous across wraps`() {
        val tracker = SpinTracker()

        tracker.step(nowMs = 0L, spinning = true, canCoast = true)
        // Spin 1620 ms -> 324 deg. Pause -> coasts toward (324 + 45) % 360 = 9 deg.
        val p1 = tracker.step(nowMs = 1_620L, spinning = false, canCoast = true)
        assertEquals(9f, p1.discAngle, 0.001f)

        // Resume after 90 ms (t = 0.2 -> eased = 0.36 -> +16.2 deg -> 340.2 deg).
        val r1 = tracker.step(nowMs = 1_710L, spinning = true, canCoast = true)
        assertEquals(340.2f, r1.discAngle, 0.001f)

        // Spin 180 ms (+36 deg -> 16.2 deg). Pause -> coasts toward 61.2 deg.
        val p2 = tracker.step(nowMs = 1_890L, spinning = false, canCoast = true)
        assertEquals(61.2f, p2.discAngle, 0.001f)

        // Render while still coasting (e.g. non-play update) preserves final resting angle and keeps coast visible.
        val mid = tracker.step(nowMs = 1_980L, spinning = false, canCoast = true)
        assertFalse(mid.coasting)
        assertTrue(mid.keepCoastVisible)
        assertEquals(61.2f, mid.discAngle, 0.001f)

        // Resume at 180 ms into second coast (t = 0.4 -> eased = 0.64 -> 16.2 + 28.8 = 45.0 deg).
        val r2 = tracker.step(nowMs = 2_070L, spinning = true, canCoast = true)
        assertEquals(45.0f, r2.discAngle, 0.001f)
    }

    @Test
    fun `msToNextTurn aligns to full 1800ms revolutions`() {
        val tracker = SpinTracker()
        assertNull(tracker.msToNextTurn(5_000L))

        tracker.step(nowMs = 5_000L, spinning = true, canCoast = true)
        assertEquals(1_800L, tracker.msToNextTurn(5_000L))
        assertEquals(1_350L, tracker.msToNextTurn(5_450L))
        assertEquals(900L, tracker.msToNextTurn(5_900L))
        assertEquals(1_800L, tracker.msToNextTurn(6_800L))

        tracker.reset()
        assertNull(tracker.msToNextTurn(7_000L))
        assertEquals(0f, tracker.discAngle, 0.001f)
    }
}
