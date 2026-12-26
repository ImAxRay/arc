package io.github.imaxray.arc.arc.vinyl

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class VinylDrawingTest {
    private val center = Offset(800f, 1800f)
    private val radius = 700f

    @Test
    fun `needle starts at the outer edge and ends near the label`() {
        assertEquals(ARM_OUTER, needleReach(0f), 0.0001f)
        assertEquals(ARM_INNER, needleReach(1f), 0.0001f)
    }

    @Test
    fun `needle reach ignores progress outside the song`() {
        assertEquals(ARM_OUTER, needleReach(-1f), 0.0001f)
        assertEquals(ARM_INNER, needleReach(2f), 0.0001f)
    }

    @Test
    fun `needle tip sits at the reach for the song's progress`() {
        for (progress in listOf(0f, 0.25f, 0.5f, 1f)) {
            val tip = tonearmGeometry(center, radius, 1080f, progress).tip
            assertEquals(radius * needleReach(progress), (tip - center).getDistance(), 0.5f)
        }
    }

    @Test
    fun `touching the arm's middle counts as touching the arm`() {
        val distance = distanceToSegment(Offset(50f, 10f), Offset(0f, 0f), Offset(100f, 0f))
        assertEquals(10f, distance, 0.0001f)
    }

    @Test
    fun `tonearm tip stays inside visible screen bounds across layouts`() {
        val width = 1080f
        val height = 2400f
        val rightCenter = Offset(width * 0.76f, height - 120f - width * 0.68f * 0.4f)
        val leftCenter = Offset(width * 0.24f, height - 120f - width * 0.68f * 0.4f)
        val turntableCenter = Offset(width / 2f, height / 2f)

        for (p in listOf(0f, 0.5f, 1f)) {
            val rightArm = tonearmGeometry(rightCenter, width * 0.68f, width, p, mirrored = false)
            org.junit.Assert.assertTrue("right tip.x=${rightArm.tip.x}", rightArm.tip.x in 40f..(width - 40f))
            org.junit.Assert.assertTrue("right tip.y=${rightArm.tip.y}", rightArm.tip.y in 100f..(height - 100f))

            val leftArm = tonearmGeometry(leftCenter, width * 0.68f, width, p, mirrored = true)
            org.junit.Assert.assertTrue("left tip.x=${leftArm.tip.x}", leftArm.tip.x in 40f..(width - 40f))
            org.junit.Assert.assertTrue("left tip.y=${leftArm.tip.y}", leftArm.tip.y in 100f..(height - 100f))

            val ttArm = tonearmGeometry(turntableCenter, width * 0.44f, width, p, mirrored = false)
            org.junit.Assert.assertTrue("turntable tip.x=${ttArm.tip.x}", ttArm.tip.x in 40f..(width - 40f))
            org.junit.Assert.assertTrue("turntable tip.y=${ttArm.tip.y}", ttArm.tip.y in 100f..(height - 100f))

            // Right-handed arm enters from the right edge; left-handed mirrors from the left edge.
            org.junit.Assert.assertTrue("right pivot off right edge", rightArm.pivot.x > width)
            org.junit.Assert.assertTrue("left pivot off left edge", leftArm.pivot.x < 0f)
        }
    }
}
