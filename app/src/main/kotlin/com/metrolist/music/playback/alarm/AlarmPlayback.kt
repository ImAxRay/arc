package com.metrolist.music.playback.alarm

import android.content.Context
import android.content.Intent
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.playback.MusicService.Companion.EXTRA_ALARM_ID
import com.metrolist.music.playback.MusicService.Companion.EXTRA_ALARM_PLAYLIST_ID
import com.metrolist.music.playback.MusicService.Companion.EXTRA_ALARM_RANDOM_SONG
import com.metrolist.music.playback.queues.ListQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.random.Random

/** Starts an alarm's playlist when its alarm fires, and keeps the alarm schedule current. */
internal class AlarmPlayback(
    private val context: Context,
    private val database: MusicDatabase,
    private val scope: CoroutineScope,
    private val play: (ListQueue) -> Unit,
) {
    fun onTrigger(intent: Intent) {
        scope.launch(Dispatchers.IO) {
            try {
                MusicAlarmScheduler.scheduleFromPreferences(context)
            } catch (t: Throwable) {
                Timber.tag(TAG).e(t, "Failed to reschedule alarms after trigger")
            }
        }
        val playlistId = intent.getStringExtra(EXTRA_ALARM_PLAYLIST_ID).orEmpty()
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        if (playlistId.isBlank()) {
            if (alarmId.isNotBlank()) {
                scope.launch(Dispatchers.IO) {
                    try {
                        disable(alarmId)
                    } catch (t: Throwable) {
                        Timber.tag(TAG).e(t, "Failed to disable alarm with invalid playlist")
                    }
                }
            }
            return
        }
        val randomSong = intent.getBooleanExtra(EXTRA_ALARM_RANDOM_SONG, false)
        scope.launch {
            try {
                val playlistSongs = withContext(Dispatchers.IO) { database.playlistSongs(playlistId).first() }
                if (playlistSongs.isEmpty()) {
                    if (alarmId.isNotBlank()) withContext(Dispatchers.IO) { disable(alarmId) }
                    return@launch
                }
                val items = playlistSongs.map { it.song.toMediaItem() }
                val playlistName = withContext(Dispatchers.IO) { database.playlist(playlistId).first()?.playlist?.name }
                withContext(Dispatchers.IO) { MusicAlarmScheduler.scheduleFromPreferences(context) }

                val alarmItems =
                    if (randomSong) {
                        val firstIndex = Random.nextInt(items.size)
                        listOf(items[firstIndex]) + items.filterIndexed { index, _ -> index != firstIndex }
                    } else {
                        items
                    }
                play(ListQueue(title = playlistName, items = alarmItems, startIndex = 0, position = 0L))
            } catch (t: Throwable) {
                Timber.tag(TAG).e(t, "Failed to start alarm playback")
            }
        }
    }

    private suspend fun disable(alarmId: String) {
        val updated =
            MusicAlarmStore.load(context).map { alarm ->
                if (alarm.id == alarmId) alarm.copy(enabled = false, nextTriggerAt = -1L) else alarm
            }
        MusicAlarmScheduler.scheduleAll(context, updated)
    }

    private companion object {
        const val TAG = "MusicService"
    }
}
