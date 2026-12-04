package io.github.imaxray.arc.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadBatchTrackerTest {
    @Test
    fun `tracks whole batch progress across queued, active, and completed songs`() {
        val tracker = DownloadBatchTracker()
        listOf("s1", "s2", "s3", "s4").forEach(tracker::track)

        tracker.onCompleted("s1")
        val progress = tracker.snapshot(
            listOf(
                ActiveDownloadProgress("s2", percentDownloaded = 50f, isDownloading = true),
                ActiveDownloadProgress("s3", percentDownloaded = 25f, isDownloading = true),
                ActiveDownloadProgress("s4", percentDownloaded = 0f, isDownloading = false),
            ),
        )

        assertEquals(4, progress.total)
        assertEquals(1, progress.completed)
        assertEquals(0, progress.failed)
        assertEquals(2, progress.activeDownloading)
        assertEquals(175, progress.progressUnits)
        assertEquals(400, progress.maxUnits)
        assertEquals(43, progress.percent)
        assertFalse(progress.indeterminate)
    }

    @Test
    fun `counts failed songs toward progress without counting them as completed`() {
        val tracker = DownloadBatchTracker()
        listOf("s1", "s2", "s3", "s4").forEach(tracker::track)

        tracker.onCompleted("s1")
        tracker.onFailed("s2")
        val progress = tracker.snapshot(
            listOf(
                ActiveDownloadProgress("s3", percentDownloaded = 0f, isDownloading = true),
                ActiveDownloadProgress("s4", percentDownloaded = -1f, isDownloading = false),
            ),
        )

        assertEquals(4, progress.total)
        assertEquals(1, progress.completed)
        assertEquals(1, progress.failed)
        assertEquals(200, progress.progressUnits)
        assertEquals(50, progress.percent)
    }

    @Test
    fun `retrying a failed song clears its failed status`() {
        val tracker = DownloadBatchTracker()
        tracker.track("s1")
        tracker.track("s2")
        tracker.onFailed("s1")

        tracker.track("s1")
        val progress = tracker.snapshot(
            listOf(
                ActiveDownloadProgress("s1", percentDownloaded = 20f, isDownloading = true),
                ActiveDownloadProgress("s2", percentDownloaded = 0f, isDownloading = false),
            ),
        )

        assertEquals(2, progress.total)
        assertEquals(0, progress.failed)
        assertEquals(20, progress.progressUnits)
        assertEquals(10, progress.percent)
    }

    @Test
    fun `single song with unknown percentage stays indeterminate`() {
        val tracker = DownloadBatchTracker()
        tracker.track("s1")

        val progress = tracker.snapshot(
            listOf(ActiveDownloadProgress("s1", percentDownloaded = -1f, isDownloading = true)),
        )

        assertEquals(1, progress.total)
        assertTrue(progress.indeterminate)
    }

    @Test
    fun `does not reset batch mid-enqueue before remaining tracked songs finish`() {
        val tracker = DownloadBatchTracker()
        listOf("s1", "s2", "s3").forEach(tracker::track)
        tracker.onCompleted("s1")

        tracker.resetIfFinished(hasActiveDownloads = false)
        assertEquals(3, tracker.snapshot(emptyList()).total)

        tracker.onCompleted("s2")
        tracker.onCompleted("s3")
        tracker.resetIfFinished(hasActiveDownloads = false)
        assertEquals(0, tracker.snapshot(emptyList()).total)
    }

    @Test
    fun `dropping cancelled or already-downloaded items shrinks batch cleanly`() {
        val tracker = DownloadBatchTracker()
        listOf("s1", "s2", "s3").forEach(tracker::track)
        tracker.drop("s2")

        val progress = tracker.snapshot(
            listOf(
                ActiveDownloadProgress("s1", percentDownloaded = 100f, isDownloading = true),
                ActiveDownloadProgress("s3", percentDownloaded = 0f, isDownloading = false),
            ),
        )

        assertEquals(2, progress.total)
        assertEquals(50, progress.percent)
    }
}
