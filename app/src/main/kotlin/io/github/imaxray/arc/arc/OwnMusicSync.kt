package io.github.imaxray.arc.arc

import android.content.Context
import android.database.ContentObserver
import android.os.PowerManager
import android.provider.MediaStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import timber.log.Timber

private val DriveLastSyncKey = longPreferencesKey("arcDriveLastSync")
private const val DRIVE_EVERY_MS = 6 * 3_600_000L

private const val DRIVE_REFRESH_COOLDOWN_MS = 5 * 60_000L

/** Picks up new and removed songs on the phone and in Drive without the user asking, a little after start. */
object OwnMusicSync {
    /**
     * A pull to refresh on Home or the library also looks for new songs: the phone every time, Drive at most every
     * few minutes, so pulling again and again doesn't run into Google's request limits.
     */
    suspend fun onPullToRefresh(context: Context, database: MusicDatabase) {
        runCatching { DeviceMusic.sync(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        runCatching { UntitledMusic.sync(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        val last = context.dataStore.data.first()[DriveLastSyncKey] ?: 0L
        if (System.currentTimeMillis() - last < DRIVE_REFRESH_COOLDOWN_MS) return
        if (DriveMusic.accessToken(context) == null) return
        runCatching { DriveMusic.sync(context, database) }
            .onSuccess { context.dataStore.edit { it[DriveLastSyncKey] = System.currentTimeMillis() } }
            .onFailure { Timber.tag("ArcOwnMusic").w(it) }
    }

    /** Music files added to or deleted from the phone reach the library while Arc runs, without a pull to refresh. */
    @OptIn(FlowPreview::class)
    suspend fun watchPhone(context: Context, database: MusicDatabase) {
        callbackFlow {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }.debounce(3_000).collect {
            runCatching { DeviceMusic.sync(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        }
    }

    suspend fun onAppStart(context: Context, database: MusicDatabase) {
        runCatching { BundledTracks.addNew(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        delay(8_000)
        // one token renewal per start, so an ended Drive sign-in is noticed before a Drive song fails
        val driveSignedIn = DriveMusic.accessToken(context) != null
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return
        runCatching { DeviceMusic.sync(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        runCatching { UntitledMusic.sync(context, database) }.onFailure { Timber.tag("ArcOwnMusic").w(it) }
        runCatching { Addons.syncCatalogs(context) }.onFailure { Timber.tag("ArcAddons").w(it) }
        val last = context.dataStore.data.first()[DriveLastSyncKey] ?: 0L
        if (System.currentTimeMillis() - last < DRIVE_EVERY_MS || !driveSignedIn) return
        runCatching { DriveMusic.sync(context, database) }
            .onSuccess { context.dataStore.edit { it[DriveLastSyncKey] = System.currentTimeMillis() } }
            .onFailure { Timber.tag("ArcOwnMusic").w(it) }
    }
}
