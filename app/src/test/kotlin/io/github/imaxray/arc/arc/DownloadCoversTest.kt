package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadCoversTest {
    @Test
    fun sizesOfOneCoverShareAKey() {
        val stored = "https://lh3.googleusercontent.com/abc_DEF-1=w544-h544-l90-rj"
        assertEquals(DownloadCovers.key(stored), DownloadCovers.key("https://lh3.googleusercontent.com/abc_DEF-1=w1080-h1080-p-l90-rj"))
        assertEquals(DownloadCovers.key(stored), DownloadCovers.key("https://lh3.googleusercontent.com/abc_DEF-1=w120-h120-p-l90-rj"))
        assertNotEquals(DownloadCovers.key(stored), DownloadCovers.key("https://lh3.googleusercontent.com/other=w544-h544-l90-rj"))
    }

    @Test
    fun videoThumbnailsKeyByVideo() {
        assertEquals("yt:kg1BljLu9YY", DownloadCovers.key("https://i.ytimg.com/vi/kg1BljLu9YY/hqdefault.jpg?sqp=abc"))
        assertEquals("yt:kg1BljLu9YY", DownloadCovers.key("https://i.ytimg.com/vi/kg1BljLu9YY/maxresdefault.jpg"))
    }

    @Test
    fun localCoversAreLeftAlone() {
        assertNull(DownloadCovers.key("content://media/external/audio/albumart/12"))
    }
}
