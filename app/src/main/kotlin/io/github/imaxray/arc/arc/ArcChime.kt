package io.github.imaxray.arc.arc

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import io.github.imaxray.arc.R
import kotlin.random.Random

/**
 * Arc's notification sounds, also used by the new-songs drop: five short chimes, picked at random but never the same one twice in a row. Android fixes a
 * channel's sound when the channel is made, so Arc's sounding channels are silent and Arc plays a chime after posting,
 * unless the user has silenced Arc, that channel, the ringer or Do Not Disturb.
 */
object ArcChime {
    private val sounds = intArrayOf(R.raw.arc_chime_1, R.raw.arc_chime_2, R.raw.arc_chime_3, R.raw.arc_chime_4, R.raw.arc_chime_5)
    private var last = -1

    /** The next chime to play, never the one played last. */
    fun next(): Int {
        val pick = if (last < 0) Random.nextInt(sounds.size) else (last + 1 + Random.nextInt(sounds.size - 1)) % sounds.size
        last = pick
        return sounds[pick]
    }

    /** A channel without the system sound; post on it, then call [play]. */
    fun channel(id: String, name: String, importance: Int) =
        NotificationChannel(id, name, importance).apply { setSound(null, null) }

    fun play(context: Context, channelId: String) {
        val app = context.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled() || nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        val importance = nm.getNotificationChannel(channelId)?.importance ?: return
        if (importance < NotificationManager.IMPORTANCE_DEFAULT) return
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        notification.play(app, next(), 1f)
    }

    /** The new-songs drop cue: a chime on the media stream, so the ringer doesn't silence it. */
    fun cue(context: Context) = media.play(context.applicationContext, next(), 0.8f)

    private val notification = Chimes(AudioAttributes.USAGE_NOTIFICATION)
    private val media = Chimes(AudioAttributes.USAGE_MEDIA)

    /**
     * All five chimes, decoded once on first use and kept, so later chimes start at once; MediaPlayer prepared a new
     * decoder every time, which was an audible gap before the attack.
     */
    private class Chimes(private val usage: Int) {
        private var pool: SoundPool? = null
        private val ids = HashMap<Int, Int>()
        private val ready = HashSet<Int>()
        private var waiting = -1
        private var waitingVolume = 1f

        @Synchronized
        fun play(app: Context, sound: Int, volume: Float) {
            val pool = pool ?: create(app)
            val id = ids[sound] ?: return
            if (id in ready) {
                pool.play(id, volume, volume, 1, 0, 1f)
            } else {
                waiting = id
                waitingVolume = volume
            }
        }

        private fun create(app: Context): SoundPool {
            val created =
                SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usage)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    ).build()
            created.setOnLoadCompleteListener { loaded, id, status -> onLoaded(loaded, id, status) }
            sounds.forEach { ids[it] = created.load(app, it, 1) }
            pool = created
            return created
        }

        @Synchronized
        private fun onLoaded(pool: SoundPool, id: Int, status: Int) {
            if (status != 0) return
            ready += id
            if (id == waiting) {
                waiting = -1
                pool.play(id, waitingVolume, waitingVolume, 1, 0, 1f)
            }
        }
    }
}
