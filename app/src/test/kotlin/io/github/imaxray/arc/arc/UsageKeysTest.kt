package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageKeysTest {
    @Test
    fun fourthVersionPartShowsAsLetter() {
        assertEquals("0.9.4a", displayVersion("0.9.4.1"))
        assertEquals("0.9.4b", displayVersion("0.9.4.2+abc123"))
        assertEquals("0.9.4", displayVersion("0.9.4"))
    }

    @Test
    fun listKeysGroupRadiosByTuning() {
        assertEquals("radio:RDATiXv", Usage.listKey("RDATiXvabc123"))
        assertEquals("mix:RDCLAK5", Usage.listKey("RDCLAK5"))
        assertEquals("playlist:PL1", Usage.listKey("VLPL1"))
    }
}
