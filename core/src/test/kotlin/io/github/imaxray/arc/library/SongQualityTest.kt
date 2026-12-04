package io.github.imaxray.arc.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SongQualityTest {
    @Test
    fun `tiers follow the file, not the source`() {
        assertEquals(QualityTier.HI_RES, SongQuality.tier("flac", 24, 96_000, null))
        assertEquals(QualityTier.LOSSLESS, SongQuality.tier("FLAC", 16, 48_000, null))
        assertEquals(QualityTier.LOSSLESS, SongQuality.tier("WAV", null, null, null))
        assertEquals(QualityTier.HIGH, SongQuality.tier("MP3", null, null, 320))
        assertEquals(QualityTier.STANDARD, SongQuality.tier("AAC", null, null, 128))
        assertEquals(QualityTier.STANDARD, SongQuality.tier(null, null, null, null))
    }

    @Test
    fun `labels read like a tape sticker`() {
        assertEquals("FLAC 24/96", SongQuality.label("flac", 24, 96_000, null))
        assertEquals("WAV 16/44.1", SongQuality.label("WAV", 16, 44_100, null))
        assertEquals("FLAC", SongQuality.label("FLAC", null, null, 900))
        assertEquals("MP3 320", SongQuality.label("MP3", null, null, 331))
        assertEquals("AAC 128", SongQuality.label("AAC", null, null, 128))
        assertEquals(320, SongQuality.kbps(9_600_000, 240))
    }
}
