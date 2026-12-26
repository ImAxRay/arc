/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc

import android.content.Context
import io.github.imaxray.arc.arc.displayVersion
import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.imaxray.arc.constants.DismissedStandaloneUpdateKey
import io.github.imaxray.arc.constants.UpdateNotificationsEnabledKey
import io.github.imaxray.arc.utils.ReleaseInfo
import io.github.imaxray.arc.utils.Updater
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.flow.first

internal const val UPDATES_CHANNEL_ID = "arc_updates"

internal data class AvailableUpdate(
    val release: ReleaseInfo,
    val downloadUrl: String,
) {
    val dismissalKey = DismissedStandaloneUpdateKey
}

/** Looks for a newer release, posts the update notification if wanted, and returns the update to offer. */
internal suspend fun Context.checkForAppUpdate(onLatestVersionName: (String) -> Unit): AvailableUpdate? {
    val preferences = dataStore.data.first()
    val notificationsEnabled = preferences[UpdateNotificationsEnabledKey] ?: true
    val (releaseInfo, hasUpdate) = Updater.checkForUpdate().getOrNull() ?: (null to false)
    // only a newer release counts; a build ahead of GitHub's latest isn't offered the older one
    onLatestVersionName(releaseInfo?.takeIf { hasUpdate }?.versionName ?: BuildConfig.BASE_VERSION_NAME)

    val update =
        releaseInfo
            ?.takeIf { hasUpdate }
            ?.let { release ->
                Updater.getDownloadUrlForCurrentVariant(release)?.let { downloadUrl ->
                    AvailableUpdate(release, downloadUrl)
                }
            }
    val offered = update?.takeUnless {
        it.release.tagName == preferences[it.dismissalKey]
    }

    if (update != null && offered != null && notificationsEnabled) {
        // Arc downloads its own updates, so the notification just opens the app and its update dialog.
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(this, 1001, intent, flags)
        val notification =
            NotificationCompat
                .Builder(this, UPDATES_CHANNEL_ID)
                .setSmallIcon(R.drawable.update)
                .setContentTitle(getString(R.string.update_available_title))
                .setContentText(displayVersion(update.release.versionName))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(this).notify(1001, notification)
            io.github.imaxray.arc.arc.ArcChime.play(this, UPDATES_CHANNEL_ID)
        }
    }
    return offered
}
