package io.github.imaxray.arc.playback

import kotlin.math.roundToInt

data class ActiveDownloadProgress(
    val id: String,
    val percentDownloaded: Float,
    val isDownloading: Boolean,
)

data class DownloadBatchProgress(
    val total: Int,
    val completed: Int,
    val failed: Int,
    val activeDownloading: Int,
    val progressUnits: Int,
    val maxUnits: Int,
    val percent: Int,
    val indeterminate: Boolean,
)

/**
 * Tracks a download session from first queued song until the queue drains so the notification can
 * show whole-batch progress (e.g. 142 / 895) instead of shrinking as individual items finish.
 */
class DownloadBatchTracker {
    private val lock = Any()
    private val batchIds = LinkedHashSet<String>()
    private val completedIds = HashSet<String>()
    private val failedIds = HashSet<String>()

    fun track(id: String) = synchronized(lock) {
        batchIds.add(id)
        completedIds.remove(id)
        failedIds.remove(id)
    }

    fun onActive(id: String) = synchronized(lock) {
        batchIds.add(id)
        completedIds.remove(id)
        failedIds.remove(id)
    }

    fun onCompleted(id: String) = synchronized(lock) {
        if (id in batchIds) {
            completedIds.add(id)
            failedIds.remove(id)
        }
    }

    fun onFailed(id: String) = synchronized(lock) {
        if (id in batchIds) {
            failedIds.add(id)
            completedIds.remove(id)
        }
    }

    fun drop(id: String) = synchronized(lock) {
        batchIds.remove(id)
        completedIds.remove(id)
        failedIds.remove(id)
    }

    fun resetIfFinished(hasActiveDownloads: Boolean) = synchronized(lock) {
        if (!hasActiveDownloads && completedIds.size + failedIds.size >= batchIds.size) {
            batchIds.clear()
            completedIds.clear()
            failedIds.clear()
        }
    }

    fun clear() = synchronized(lock) {
        batchIds.clear()
        completedIds.clear()
        failedIds.clear()
    }

    fun snapshot(activeDownloads: List<ActiveDownloadProgress>): DownloadBatchProgress = synchronized(lock) {
        for (download in activeDownloads) {
            batchIds.add(download.id)
            completedIds.remove(download.id)
            failedIds.remove(download.id)
        }

        val total = batchIds.size.coerceAtLeast(activeDownloads.size)
        if (total == 0) {
            return DownloadBatchProgress(
                total = 0,
                completed = 0,
                failed = 0,
                activeDownloading = 0,
                progressUnits = 0,
                maxUnits = 100,
                percent = 0,
                indeterminate = true,
            )
        }

        val completed = completedIds.size
        val failed = failedIds.size
        var activeDownloading = 0
        var activeUnits = 0f
        var anyKnownProgress = completed > 0 || failed > 0

        for (download in activeDownloads) {
            if (download.isDownloading) activeDownloading++
            if (download.percentDownloaded >= 0f) {
                activeUnits += download.percentDownloaded.coerceIn(0f, 100f)
                anyKnownProgress = true
            }
        }

        val maxUnits = total * 100
        val finishedUnits = (completed + failed) * 100f
        val progressUnits = (finishedUnits + activeUnits).roundToInt().coerceIn(0, maxUnits)
        val percent = ((progressUnits * 100L) / maxUnits).toInt().coerceIn(0, 100)

        return DownloadBatchProgress(
            total = total,
            completed = completed,
            failed = failed,
            activeDownloading = activeDownloading,
            progressUnits = progressUnits,
            maxUnits = maxUnits,
            percent = percent,
            indeterminate = total == 1 && !anyKnownProgress,
        )
    }
}
