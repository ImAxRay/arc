package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackErrorPolicyTest {
    private fun classify(facts: PlaybackErrorFacts, online: Boolean = true) = PlaybackErrorPolicy.classify(facts, online)

    @Test
    fun `http codes map to their kinds`() {
        assertEquals(PlaybackErrorKind.EXPIRED_URL, classify(PlaybackErrorFacts(httpResponseCode = 403)))
        assertEquals(PlaybackErrorKind.EXPIRED_URL, classify(PlaybackErrorFacts(httpResponseCode = 410)))
        assertEquals(PlaybackErrorKind.RANGE_NOT_SATISFIABLE, classify(PlaybackErrorFacts(httpResponseCode = 416)))
        assertEquals(PlaybackErrorKind.UNRECOVERABLE, classify(PlaybackErrorFacts(httpResponseCode = 500)))
    }

    @Test
    fun `expired url beats a connection failure and being offline`() {
        val facts = PlaybackErrorFacts(httpResponseCode = 403, connectionFailed = true)
        assertEquals(PlaybackErrorKind.EXPIRED_URL, classify(facts))
        assertEquals(PlaybackErrorKind.EXPIRED_URL, classify(facts, online = false))
    }

    @Test
    fun `range not satisfiable beats a reload message`() {
        assertEquals(
            PlaybackErrorKind.RANGE_NOT_SATISFIABLE,
            classify(PlaybackErrorFacts(httpResponseCode = 416, messages = listOf("Page needs to be reloaded"))),
        )
    }

    @Test
    fun `reload message beats an expired url`() {
        assertEquals(
            PlaybackErrorKind.PAGE_RELOAD,
            classify(PlaybackErrorFacts(httpResponseCode = 403, messages = listOf(null, "La pagina deve essere ricaricata"))),
        )
    }

    @Test
    fun `audio track failure comes first`() {
        assertEquals(
            PlaybackErrorKind.AUDIO_RENDERER,
            classify(PlaybackErrorFacts(audioTrackFailed = true, httpResponseCode = 416), online = false),
        )
    }

    @Test
    fun `offline comes after remote errors and before network and client errors`() {
        assertEquals(PlaybackErrorKind.REMOTE, classify(PlaybackErrorFacts(remoteError = true), online = false))
        assertEquals(PlaybackErrorKind.FILE_NOT_FOUND, classify(PlaybackErrorFacts(fileNotFound = true), online = false))
        assertEquals(PlaybackErrorKind.OFFLINE, classify(PlaybackErrorFacts(connectionFailed = true), online = false))
        assertEquals(PlaybackErrorKind.OFFLINE, classify(PlaybackErrorFacts(streamClientFailed = true), online = false))
        assertEquals(PlaybackErrorKind.OFFLINE, classify(PlaybackErrorFacts(), online = false))
    }

    @Test
    fun `network failure beats a stream client failure when online`() {
        assertEquals(
            PlaybackErrorKind.NETWORK,
            classify(PlaybackErrorFacts(connectionFailed = true, streamClientFailed = true)),
        )
        assertEquals(PlaybackErrorKind.STREAM_CLIENT, classify(PlaybackErrorFacts(streamClientFailed = true)))
    }

    @Test
    fun `reload keywords ignore case and nulls`() {
        assertTrue(PlaybackErrorPolicy.isPageReload(listOf("The PAGE MUST BE RELOADED")))
        assertFalse(PlaybackErrorPolicy.isPageReload(listOf("stream reload failed")))
        assertFalse(PlaybackErrorPolicy.isPageReload(listOf(null, "connection reset")))
        assertFalse(PlaybackErrorPolicy.isPageReload(emptyList()))
    }

    @Test
    fun `song retries stop at the limit`() {
        assertFalse(PlaybackErrorPolicy.hasExceededSongRetries(0))
        assertFalse(PlaybackErrorPolicy.hasExceededSongRetries(2))
        assertTrue(PlaybackErrorPolicy.hasExceededSongRetries(3))
    }

    @Test
    fun `network backoff doubles up to the cap`() {
        assertEquals(3_000L, PlaybackErrorPolicy.networkRetryDelayMs(0))
        assertEquals(6_000L, PlaybackErrorPolicy.networkRetryDelayMs(1))
        assertEquals(24_000L, PlaybackErrorPolicy.networkRetryDelayMs(3))
        assertEquals(30_000L, PlaybackErrorPolicy.networkRetryDelayMs(4))
        assertEquals(30_000L, PlaybackErrorPolicy.networkRetryDelayMs(9))
    }

    @Test
    fun `audio errors count up until a quiet minute`() {
        assertEquals(1, PlaybackErrorPolicy.audioErrorsInRow(0, 5_000L))
        assertEquals(4, PlaybackErrorPolicy.audioErrorsInRow(3, 5_000L))
        assertEquals(1, PlaybackErrorPolicy.audioErrorsInRow(3, 60_000L))
    }
}
