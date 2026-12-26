/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import androidx.media3.exoplayer.scheduler.Scheduler
import io.github.imaxray.arc.R
import dagger.hilt.android.AndroidEntryPoint
import io.github.imaxray.arc.playback.ActiveDownloadProgress
import javax.inject.Inject


@AndroidEntryPoint
class ExoDownloadService : DownloadService(
    NOTIFICATION_ID,
    1000L,
    CHANNEL_ID,
    R.string.downloading,
    0
) {
    @Inject
    lateinit var downloadUtil: DownloadUtil

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == REMOVE_ALL_PENDING_DOWNLOADS) {
            downloadUtil.batchTracker.clear()
            downloadManager.currentDownloads.forEach { download ->
                downloadManager.removeDownload(download.request.id)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        if (downloadManager.currentDownloads.isEmpty()) {
            downloadUtil.batchTracker.clear()
        }
        super.onDestroy()
    }

    override fun getDownloadManager() = downloadUtil.downloadManager

    override fun getScheduler(): Scheduler = PlatformScheduler(this, JOB_ID)

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val batch =
            downloadUtil.batchTracker.snapshot(
                downloads.map { download ->
                    ActiveDownloadProgress(
                        id = download.request.id,
                        percentDownloaded = download.percentDownloaded,
                        isDownloading = download.state == Download.STATE_DOWNLOADING,
                    )
                },
            )

        val activeDownloads = downloads.filter { it.state == Download.STATE_DOWNLOADING }
        val activeTitles =
            (activeDownloads.ifEmpty { downloads })
                .mapNotNull { Util.fromUtf8Bytes(it.request.data).takeIf(String::isNotBlank) }

        val contentText =
            when {
                notMetRequirements != 0 && batch.total > 1 ->
                    getString(R.string.arc_downloading_waiting_progress, batch.completed, batch.total)
                activeTitles.isNotEmpty() && activeDownloads.size > 1 ->
                    getString(R.string.arc_downloading_more_songs, activeTitles.first(), activeDownloads.size - 1)
                activeTitles.isNotEmpty() ->
                    activeTitles.first()
                else ->
                    resources.getQuantityString(R.plurals.n_song, downloads.size, downloads.size)
            }

        val progressNotification =
            downloadUtil.downloadNotificationHelper.buildProgressNotification(
                this,
                R.drawable.download,
                null,
                contentText,
                downloads,
                notMetRequirements
            )

        val cancelAction =
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.close),
                getString(android.R.string.cancel),
                PendingIntent.getService(
                    this,
                    0,
                    Intent(this, ExoDownloadService::class.java).setAction(
                        REMOVE_ALL_PENDING_DOWNLOADS
                    ),
                    PendingIntent.FLAG_IMMUTABLE
                )
            ).build()

        val builder =
            Notification.Builder.recoverBuilder(this, progressNotification)
                .setOnlyAlertOnce(true)
                .setActions(cancelAction)

        if (notMetRequirements == 0) {
            if (batch.total > 1) {
                val title =
                    if (batch.failed > 0) {
                        getString(R.string.arc_downloading_progress_failed, batch.completed, batch.total, batch.failed)
                    } else {
                        getString(R.string.arc_downloading_progress, batch.completed, batch.total)
                    }
                builder.setContentTitle(title)
            }
            builder.setProgress(batch.maxUnits, batch.progressUnits, batch.indeterminate)
            if (!batch.indeterminate) {
                builder.setSubText("${batch.percent}%")
            }
        } else if (batch.total > 1) {
            builder.setSubText("${batch.percent}%")
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "download"
        const val NOTIFICATION_ID = 1
        const val JOB_ID = 1
        const val REMOVE_ALL_PENDING_DOWNLOADS = "REMOVE_ALL_PENDING_DOWNLOADS"
    }
}
