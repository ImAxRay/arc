package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadePolicyTest {
    @Test
    fun `same album stays gapless by default when keepAlbumsGapless is true`() {
        assertEquals(
            0L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = true,
                globalDurationSeconds = 5f,
                globalKeepAlbumsGapless = true,
                sameAlbum = true,
            ),
        )
    }

    @Test
    fun `same album crossfades when keepAlbumsGapless is false`() {
        assertEquals(
            5_000L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = true,
                globalDurationSeconds = 5f,
                globalKeepAlbumsGapless = false,
                sameAlbum = true,
            ),
        )
    }

    @Test
    fun `per-album crossfade overrides global gapless and global off`() {
        assertEquals(
            4_000L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = false,
                globalDurationSeconds = 5f,
                globalKeepAlbumsGapless = true,
                sameAlbum = true,
                albumOverride = AlbumTransition(AlbumTransitionMode.CROSSFADE, 4f),
            ),
        )
        assertEquals(
            5_000L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = false,
                globalDurationSeconds = 5f,
                globalKeepAlbumsGapless = true,
                sameAlbum = true,
                albumOverride = AlbumTransition(AlbumTransitionMode.CROSSFADE, null),
            ),
        )
    }

    @Test
    fun `per-album gapless forces gapless even when global crossfades albums`() {
        assertEquals(
            0L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = true,
                globalDurationSeconds = 6f,
                globalKeepAlbumsGapless = false,
                sameAlbum = true,
                albumOverride = AlbumTransition(AlbumTransitionMode.GAPLESS),
            ),
        )
    }

    @Test
    fun `different albums ignore per-album override`() {
        assertEquals(
            5_000L,
            CrossfadePolicy.resolveDurationMs(
                globalEnabled = true,
                globalDurationSeconds = 5f,
                globalKeepAlbumsGapless = true,
                sameAlbum = false,
                albumOverride = AlbumTransition(AlbumTransitionMode.GAPLESS),
            ),
        )
    }
}
