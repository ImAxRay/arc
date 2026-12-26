/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DecodingResourcesReclaimedTest {
    @Test
    fun `matches direct DECODING_RESOURCES_RECLAIMED error code`() {
        val error = PlaybackException(
            "MediaCodecAudioRenderer error",
            null,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        )

        assertTrue(isDecodingResourcesReclaimedError(error))
    }

    @Test
    fun `matches nested DECODING_RESOURCES_RECLAIMED cause`() {
        val inner = PlaybackException(
            "codec reclaimed",
            null,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        )
        val outer = PlaybackException(
            "wrapped error",
            RuntimeException(inner),
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )

        assertTrue(isDecodingResourcesReclaimedError(outer))
    }

    @Test
    fun `ignores unrelated decoding and IO errors`() {
        val decodingFailed = PlaybackException(
            "corrupt frame",
            null,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
        )
        val ioError = PlaybackException(
            "network failed",
            null,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        )

        assertFalse(isDecodingResourcesReclaimedError(decodingFailed))
        assertFalse(isDecodingResourcesReclaimedError(ioError))
    }

    @Test
    fun `retry delay backs off across attempts`() {
        assertEquals(250L, decodingReclaimedRetryDelayMs(1))
        assertEquals(1_000L, decodingReclaimedRetryDelayMs(2))
        assertEquals(2_500L, decodingReclaimedRetryDelayMs(3))
        assertEquals(2_500L, decodingReclaimedRetryDelayMs(4))
    }
}
