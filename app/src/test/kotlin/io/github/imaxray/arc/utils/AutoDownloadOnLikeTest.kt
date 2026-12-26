/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.utils

import io.github.imaxray.arc.constants.AudioQuality
import io.github.imaxray.arc.db.entities.FormatEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.ui.screens.settings.DownloadSizeEstimate
import io.github.imaxray.arc.ui.screens.settings.estimateDownloadSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDownloadOnLikeTest {
    @Test
    fun `downloads regular liked YouTube songs`() {
        val song = SongEntity(id = "dQw4w9WgXcQ", title = "Song", liked = true)
        assertTrue(shouldAutoDownloadLikedSong(song))
    }

    @Test
    fun `skips unliked songs and podcast episodes`() {
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "dQw4w9WgXcQ", title = "Song", liked = false)))
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "dQw4w9WgXcQ", title = "Episode", liked = true, isEpisode = true)))
    }

    @Test
    fun `skips local, device, drive, bundled, and untitled songs`() {
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "local1", title = "Local", liked = true, isLocal = true)))
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "LOCAL_123", title = "Phone", liked = true)))
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "DRIVE_abc", title = "Drive", liked = true)))
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "BUNDLED_intro", title = "Bundled", liked = true)))
        assertFalse(shouldAutoDownloadLikedSong(SongEntity(id = "UNTITLED_xyz", title = "Untitled", liked = true)))
    }

    @Test
    fun `estimates download bytes using stored format when quality matches and duration otherwise`() {
        val withHighFormat = Song(
            song = SongEntity(id = "a", title = "A", duration = 200, liked = true),
            artists = emptyList(),
            format = FormatEntity(
                id = "a",
                itag = 251,
                mimeType = "audio/webm",
                codecs = "opus",
                bitrate = 140_000,
                sampleRate = 48_000,
                contentLength = 3_500_000L,
                loudnessDb = null,
                playbackUrl = null,
            ),
        )
        val withoutFormat = Song(
            song = SongEntity(id = "b", title = "B", duration = 180, liked = true),
            artists = emptyList(),
        )
        val unknownDuration = Song(
            song = SongEntity(id = "c", title = "C", duration = -1, liked = true),
            artists = emptyList(),
        )

        assertEquals(
            DownloadSizeEstimate(
                averageBytes = 3_500_000L + (180L * 13_500L) + (210L * 13_500L),
                worstCaseBytes = 3_500_000L + (180L * 20_000L) + (210L * 20_000L),
            ),
            estimateDownloadSize(listOf(withHighFormat, withoutFormat, unknownDuration), AudioQuality.HIGH),
        )
        assertEquals(
            DownloadSizeEstimate(
                averageBytes = (200L * 6_500L) + (180L * 6_500L) + (210L * 6_500L),
                worstCaseBytes = (200L * 9_000L) + (180L * 9_000L) + (210L * 9_000L),
            ),
            estimateDownloadSize(listOf(withHighFormat, withoutFormat, unknownDuration), AudioQuality.LOW),
        )
        assertEquals(
            DownloadSizeEstimate(averageBytes = 3_500_000L, worstCaseBytes = 3_500_000L),
            estimateDownloadSize(listOf(withHighFormat), AudioQuality.HIGH),
        )
    }
}
