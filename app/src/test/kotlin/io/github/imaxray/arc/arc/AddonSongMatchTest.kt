package io.github.imaxray.arc.arc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonSongMatchTest {
    @Test
    fun `a longer or shorter title of the same artist matches`() {
        assertTrue(Addons.sameSong("angel", "massive attack", "angel remix", "massive attack"))
        assertTrue(Addons.sameSong("angel", "", "angel", "anyone"))
        assertFalse(Addons.sameSong("angel", "massive attack", "teardrop", "massive attack"))
    }

    @Test
    fun `a name of only symbols doesn't match every song`() {
        assertFalse(Addons.sameSong("angel", "massive attack", "", "massive attack"))
        assertFalse(Addons.sameSong("", "massive attack", "teardrop", "massive attack"))
        assertFalse(Addons.sameSong("angel", "massive attack", "angel", ""))
    }
}
