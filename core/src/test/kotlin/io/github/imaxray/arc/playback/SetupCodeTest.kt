package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupCodeTest {
    private val setup = """{"v":1,"addons":[{"base":"https://example.workers.dev/tok_en-123","name":"Muzo Lossless","skipMs":-1}]}"""

    @Test
    fun linkRoundTrips() {
        val code = SetupCode.encode(setup)
        assertTrue(code.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertEquals(setup, SetupCode.read("https://imaxray.github.io/arc/addons#$code"))
        assertEquals(setup, SetupCode.read("arcmusic://addons?d=$code"))
        assertEquals(setup, SetupCode.read("  $code\n"))
    }

    @Test
    fun fileTextIsReadAsIs() {
        assertEquals(setup, SetupCode.read(setup))
    }

    @Test
    fun junkIsNull() {
        assertNull(SetupCode.read("https://imaxray.github.io/arc/addons#not-a-setup"))
        assertNull(SetupCode.read("hello"))
    }
}
