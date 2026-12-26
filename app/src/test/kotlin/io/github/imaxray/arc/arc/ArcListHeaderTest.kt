package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArcListHeaderTest {
    @Test
    fun `own cover leads, repeats and blanks drop out, seven at most`() {
        assertEquals(listOf("own", "a", "b"), listCovers("own", listOf("a", null, "a", "", "own", "b")))
        assertEquals(listOf("a"), listCovers(null, listOf("a", "a")))
        assertEquals(emptyList<String>(), listCovers(null, listOf(null, "")))
        assertEquals(7, listCovers(null, (1..20).map { "$it" }).size)
    }

    @Test
    fun `an artist is named only when they stand out among several`() {
        assertEquals("a", mostHeard(listOf("a", "b", "a", "c")))
        assertNull(mostHeard(listOf("a", "a")))
        assertNull(mostHeard(listOf("a", "b", "c")))
        assertNull(mostHeard(emptyList()))
    }
}
