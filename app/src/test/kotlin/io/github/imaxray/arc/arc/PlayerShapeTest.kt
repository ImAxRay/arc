package io.github.imaxray.arc.arc

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerShapeTest {
    @Test
    fun `phones held upright keep the tall player`() {
        assertEquals(PlayerShape.TALL, playerShape(411.dp, 914.dp))
        assertEquals(PlayerShape.TALL, playerShape(411.dp, 731.dp))
        assertEquals(PlayerShape.TALL, playerShape(362.dp, 926.dp))
    }

    @Test
    fun `tablets sideways and open foldables go side by side either way up`() {
        assertEquals(PlayerShape.SIDE_BY_SIDE, playerShape(1333.dp, 800.dp))
        assertEquals(PlayerShape.SIDE_BY_SIDE, playerShape(852.dp, 883.dp))
        assertEquals(PlayerShape.SIDE_BY_SIDE, playerShape(883.dp, 852.dp))
        assertEquals(PlayerShape.SIDE_BY_SIDE, playerShape(755.dp, 906.dp))
        assertEquals(PlayerShape.TALL, playerShape(800.dp, 1333.dp))
    }

    @Test
    fun `half a phone screen is short`() {
        assertEquals(PlayerShape.SHORT, playerShape(411.dp, 450.dp))
        assertEquals(PlayerShape.SHORT, playerShape(411.dp, 300.dp))
    }

    @Test
    fun `a flip phone is tall when open and short on its outer screen`() {
        assertEquals(PlayerShape.TALL, playerShape(411.dp, 1006.dp))
        assertEquals(PlayerShape.SHORT, playerShape(339.dp, 352.dp))
        assertEquals(PlayerShape.SHORT, playerShape(446.dp, 493.dp))
    }

    @Test
    fun `only wide windows have room for the player beside browsing`() {
        assertEquals(460.dp, playerDockWidth(1333.dp, 800.dp))
        assertEquals(360f, playerDockWidth(1000.dp, 700.dp).value, 0.1f)
        assertEquals(0.dp, playerDockWidth(800.dp, 1333.dp))
        assertEquals(0.dp, playerDockWidth(914.dp, 411.dp))
        assertEquals(0.dp, playerDockWidth(852.dp, 883.dp))
        assertEquals(0.dp, playerDockWidth(411.dp, 914.dp))
    }

    @Test
    fun `the docked line slows down as the finger leaves it`() {
        assertEquals(1f, scrubSpeed(0.dp))
        assertEquals(0.5f, scrubSpeed(120.dp))
        assertEquals(0.25f, scrubSpeed(200.dp))
        assertEquals(0.1f, scrubSpeed(400.dp))
    }

    @Test
    fun `the docked line climbs to the same spot on either side`() {
        val right = dockLine(460f, 800f, 30f, 400f, 770f, 14f, onLeft = false)
        val left = dockLine(460f, 800f, 30f, 400f, 770f, 14f, onLeft = true)
        assertEquals(770f, right.song.first().y, 0.01f)
        assertEquals(430f, right.song.first().x, 0.01f)
        assertEquals(400f, right.song.last().y, 0.1f)
        assertEquals(right.song.map { it.y }.sortedDescending(), right.song.map { it.y })
        assertTrue(right.tail.last().x > 460f)
        assertEquals(right.song.last().y, left.song.last().y, 0.01f)
        assertEquals(460f - right.song.last().x, left.song.last().x, 0.01f)
    }

    @Test
    fun `only tablets scale up`() {
        assertEquals(1f, playerScale(914.dp, 411.dp))
        assertEquals(1.25f, playerScale(800.dp, 1333.dp))
        assertEquals(1.25f, playerScale(1333.dp, 800.dp))
        assertEquals(1f, playerScale(852.dp, 883.dp))
    }

    @Test
    fun `the arc keeps a thumb's reach in a wide window`() {
        val phone = ThumbArc.default(440f, 800f, mirrored = false)
        val tablet = ThumbArc.default(1000f, 800f, mirrored = false, reach = 440f)
        assertEquals(phone.radius, tablet.radius, 0.01f)
        assertEquals(440f - phone.point(0.4f).x, 1000f - tablet.point(0.4f).x, 0.01f)
        assertEquals(phone.point(0.4f).x.let { 440f - it }, ThumbArc.default(1000f, 800f, mirrored = true, reach = 440f).point(0.4f).x, 0.01f)
    }

    @Test
    fun `the halves of a foldable mix more the flatter it lies`() {
        assertEquals(1f, foldMix(180f))
        assertEquals(0f, foldMix(90f))
        assertEquals(0f, foldMix(60f))
        assertEquals(0.5f, foldMix(135f), 0.01f)
        assertEquals((90..180).map { foldMix(it.toFloat()) }.sorted(), (90..180).map { foldMix(it.toFloat()) })
    }

    @Test
    fun `a page gets columns once each is as wide as a phone`() {
        assertEquals(1, pageColumns(411.dp))
        assertEquals(1, pageColumns(640.dp))
        assertEquals(2, pageColumns(852.dp))
        assertEquals(2, pageColumns(1280.dp - 460.dp))
    }
}
