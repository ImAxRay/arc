package io.github.imaxray.arc.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class SafeFileNameTest {
    @Test
    fun `characters a file can't have are replaced`() {
        assertEquals("AC_DC", safeFileName("AC/DC"))
        assertEquals("what_ _live_", safeFileName("what? <live>"))
        assertEquals("Плейлист 1", safeFileName(" Плейлист 1 "))
        assertEquals("playlist", safeFileName("  "))
    }
}
