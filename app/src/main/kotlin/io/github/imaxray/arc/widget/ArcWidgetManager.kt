package io.github.imaxray.arc.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.hct.Hct
import io.github.imaxray.arc.MainActivity
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.Visuals
import io.github.imaxray.arc.arc.coverGround
import io.github.imaxray.arc.arc.edgeColor
import io.github.imaxray.arc.constants.ArcWidgetSmallProgressKey
import io.github.imaxray.arc.constants.ArcWidgetStyle
import io.github.imaxray.arc.constants.ArcWidgetStyleKey
import io.github.imaxray.arc.playback.MusicService
import io.github.imaxray.arc.ui.utils.resize
import io.github.imaxray.arc.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt

/** Arc's home-screen widget. Follows its size: small is a centered record with an optional circular World Pinch progress arc, strip is compact controls, and player pairs the vinyl with a curved World Pinch tonearm. */
@Singleton
class ArcWidgetManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class NowPlaying(
        val title: String? = null,
        val artist: String? = null,
        val artworkUri: String? = null,
        val isPlaying: Boolean = false,
        // Sound is actually coming out; isPlaying also covers buffering, like the app's play button.
        val moving: Boolean = isPlaying,
        val liked: Boolean = false,
        val durationMs: Long = 0,
        val positionMs: Long = 0,
        val stampedAt: Long = SystemClock.elapsedRealtime(),
    ) {
        fun positionNow(): Long {
            val moved = if (moving) SystemClock.elapsedRealtime() - stampedAt else 0
            val position = positionMs + moved
            return if (durationMs > 0) position.coerceIn(0, durationMs) else position.coerceAtLeast(0)
        }

        fun permille() = if (durationMs > 0) (positionNow() * 1000 / durationMs).toInt() else 0

        fun sameLayoutAs(other: NowPlaying): Boolean =
            title == other.title &&
                artist == other.artist &&
                artworkUri == other.artworkUri &&
                isPlaying == other.isPlaying
    }

    private enum class Size { Small, Strip, Player }

    private data class WidgetInfo(val id: Int, val size: Size, val width: Int, val height: Int)

    private class Look(val edge: Int, val accent: Int)

    private data class GroundKey(val edge: Int, val style: ArcWidgetStyle, val small: Boolean, val noSong: Boolean, val width: Int, val height: Int)

    private val widgets get() = AppWidgetManager.getInstance(context)
    private val mutex = Mutex()

    @Volatile private var now = NowPlaying()
    @Volatile private var sizes: Map<Int, Size> = emptyMap()
    @Volatile private var smallProgressEnabled: Boolean = true
    private val playerArmTravelPx = ConcurrentHashMap<Int, Float>()
    private val lastPlayerArmPx = ConcurrentHashMap<Int, Int>()
    @Volatile private var lastSmallRingVal: Int = -1
    @Volatile private var lastStripPermille: Int = -1

    private var coverRaw: Bitmap? = null
    private var coverLabel: Bitmap? = null
    private var coverLabelAngle: Float = Float.NaN
    private var coverSquare: Bitmap? = null
    private var look: Look? = null
    private var coverUri: String? = null
    private val groundCache = HashMap<GroundKey, Bitmap>()

    private val spin = SpinTracker()
    @Volatile private var counterDue = false
    @Volatile private var drawn: NowPlaying? = null

    suspend fun update(state: NowPlaying) {
        val last = drawn
        now = state
        // Only clock, duration, or like changed: partial updates avoid rebuilding the spinner or resending bitmaps.
        if (last != null && last.sameLayoutAs(state)) {
            val likedChanged = last.liked != state.liked
            val clockChanged = last.moving != state.moving ||
                last.durationMs != state.durationMs ||
                abs(state.positionNow() - last.positionNow()) >= CLOCK_SYNC_THRESHOLD_MS
            // Some launchers (Niagara) rebuild the spinner on any partial update, back at its start angle:
            // mid-spin, a like goes through a full render (which re-anchors) and the clock rides the next whole-turn tick.
            val spinning = msToNextTurn() != null
            // No tick comes while the sound stands still, so the clock has to be stopped here.
            if (spinning && (likedChanged || (clockChanged && !state.moving))) {
                render()
                return
            }
            drawn = state
            if (likedChanged) updateLiked(state.liked)
            if (clockChanged) {
                if (spinning) counterDue = true else updateProgress(state.durationMs, state.positionMs, counter = true)
            }
            return
        }
        render()
    }

    suspend fun render() = mutex.withLock {
        withContext(Dispatchers.Default) {
            val infos = widgets.getAppWidgetIds(ComponentName(context, MusicWidgetReceiver::class.java)).map { widgetInfo(it) }
            val nextSizes = infos.associate { it.id to it.size }
            sizes = nextSizes
            playerArmTravelPx.keys.retainAll(nextSizes.keys)
            lastPlayerArmPx.keys.retainAll(nextSizes.keys)
            if (infos.isEmpty()) {
                drawn = null
                return@withContext
            }

            val prefs = context.dataStore.data.first()
            val style = ArcWidgetStyle.entries.firstOrNull { it.name == prefs[ArcWidgetStyleKey] } ?: ArcWidgetStyle.MATTE
            val smallProgress = prefs[ArcWidgetSmallProgressKey] ?: true
            smallProgressEnabled = smallProgress

            val state = now
            val songChanged = state.artworkUri != coverUri
            if (songChanged) {
                val art = state.artworkUri?.let { loadArt(it.resize(320, 320), 320) }
                val prepared = art?.let {
                    val edge = edgeColor(it, 0, it.height * 4 / 5, it.width, it.height)
                    Triple(
                        rotatedLabel(it, 0f, LABEL_SIZE_PX),
                        shaped(it),
                        Look(edge, coverGround(edge).accent.toArgb()),
                    )
                }
                coverRaw = art
                coverLabel = prepared?.first
                coverLabelAngle = if (prepared != null) 0f else Float.NaN
                coverSquare = prepared?.second
                look = prepared?.third
                coverUri = state.artworkUri
                groundCache.clear()
                spin.reset()
            }

            val still = Visuals.still.value
            val nowMs = SystemClock.elapsedRealtime()
            // The spinner needs addStableView (API 31); older launchers show the record still.
            val spinning = coverRaw != null && state.isPlaying && !still && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val spinStep = spin.step(nowMs = nowMs, spinning = spinning, canCoast = coverRaw != null && !still)

            val labelBitmap = coverRaw?.let { raw ->
                if (coverLabel != null && coverLabelAngle == spinStep.discAngle) {
                    coverLabel
                } else {
                    rotatedLabel(raw, spinStep.discAngle, LABEL_SIZE_PX).also {
                        coverLabel = it
                        coverLabelAngle = spinStep.discAngle
                    }
                }
            }
            val activeLook = look ?: defaultLook().also { look = it }

            val permille = state.permille()
            lastSmallRingVal = if (state.title != null && smallProgress) smallRingProgress(permille) else -1
            lastStripPermille = permille

            drawn = state
            infos.forEach { info ->
                widgets.updateAppWidget(
                    info.id,
                    views(
                        info = info,
                        state = state,
                        permille = permille,
                        style = style,
                        smallProgress = smallProgress,
                        activeLook = activeLook,
                        labelBitmap = labelBitmap,
                        spinStep = spinStep,
                    ),
                )
            }
        }
    }

    /** Time to the next full turn of the record (back at child 0), where progress ticks land; null while still. */
    fun msToNextTurn(): Long? = spin.msToNextTurn(SystemClock.elapsedRealtime())

    private suspend fun updateLiked(liked: Boolean) = mutex.withLock {
        val playerIds = sizes.filterValues { it == Size.Player }.keys
        if (playerIds.isEmpty()) return@withLock
        withContext(Dispatchers.Default) {
            val activeLook = look ?: defaultLook().also { look = it }
            val rv = RemoteViews(context.packageName, R.layout.widget_arc_player).apply {
                setImageViewResource(R.id.arc_like, if (liked) R.drawable.favorite else R.drawable.favorite_border)
                setInt(R.id.arc_like, "setColorFilter", if (liked) activeLook.accent else Color.WHITE)
                setContentDescription(R.id.arc_like, context.getString(if (liked) R.string.action_remove_like else R.string.action_like))
            }
            widgets.partiallyUpdateAppWidget(playerIds.toIntArray(), rv)
        }
    }

    /** Moves the tonearm, small ring, or strip bar, and resyncs the counter when [counter] is set, without resending covers or interrupting spin. */
    suspend fun updateProgress(durationMs: Long, positionMs: Long, counter: Boolean) {
        if (sizes.isEmpty()) return
        val asked = now
        if (counter || counterDue) {
            counterDue = false
            mutex.withLock { applyProgressUpdate(asked, durationMs, positionMs, counter = true) }
        } else if (mutex.tryLock()) {
            try {
                applyProgressUpdate(asked, durationMs, positionMs, counter = false)
            } finally {
                mutex.unlock()
            }
        }
    }

    private suspend fun applyProgressUpdate(asked: NowPlaying, durationMs: Long, positionMs: Long, counter: Boolean) {
        val currentSizes = sizes
        if (currentSizes.isEmpty()) return
        // Paused or on another song since this was asked: that update draws the widget itself, and must not be undone here.
        val current = now
        if (!current.sameLayoutAs(asked)) return
        val state = current.copy(durationMs = durationMs, positionMs = positionMs, stampedAt = SystemClock.elapsedRealtime())
        now = state
        withContext(Dispatchers.Default) {
            val permille = state.permille()

            val playerIds = currentSizes.filterValues { it == Size.Player }.keys
            if (playerIds.isNotEmpty()) {
                playerIds.forEach { id ->
                    val travel = playerArmTravelPx[id] ?: dpF(DEFAULT_ARM_TRAVEL_DP)
                    val translationY = travel * permille / 1000f
                    val armPx = translationY.roundToInt()
                    val moveArm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastPlayerArmPx[id] != armPx
                    if (moveArm || counter) {
                        val rv = RemoteViews(context.packageName, R.layout.widget_arc_player)
                        if (moveArm) {
                            rv.setFloat(R.id.arc_arm_layer, "setTranslationY", translationY)
                            lastPlayerArmPx[id] = armPx
                        }
                        if (counter) rv.setCounter(state)
                        widgets.partiallyUpdateAppWidget(intArrayOf(id), rv)
                    }
                }
            }

            if (smallProgressEnabled) {
                val smallIds = currentSizes.filterValues { it == Size.Small }.keys
                if (smallIds.isNotEmpty()) {
                    val ringVal = smallRingProgress(permille)
                    if (lastSmallRingVal != ringVal) {
                        lastSmallRingVal = ringVal
                        val rv = RemoteViews(context.packageName, R.layout.widget_arc_small).apply {
                            setProgressBar(R.id.arc_ring_tail, 1000, ringVal, false)
                            setProgressBar(R.id.arc_ring_head, 1000, ringVal, false)
                        }
                        widgets.partiallyUpdateAppWidget(smallIds.toIntArray(), rv)
                    }
                }
            }

            val stripIds = currentSizes.filterValues { it == Size.Strip }.keys
            if (stripIds.isNotEmpty() && lastStripPermille != permille) {
                lastStripPermille = permille
                val rv = RemoteViews(context.packageName, R.layout.widget_arc_strip).apply {
                    setProgressBar(R.id.arc_line, 1000, permille, false)
                }
                widgets.partiallyUpdateAppWidget(stripIds.toIntArray(), rv)
            }
        }
    }

    // Portrait size: the launcher reports width as the minimum and height as the maximum.
    private fun widgetInfo(id: Int): WidgetInfo {
        val options = widgets.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val size = when {
            width == 0 -> Size.Player
            width < 200 -> Size.Small
            height < 135 -> Size.Strip
            else -> Size.Player
        }
        return WidgetInfo(id = id, size = size, width = width, height = height)
    }

    private fun views(
        info: WidgetInfo,
        state: NowPlaying,
        permille: Int,
        style: ArcWidgetStyle,
        smallProgress: Boolean,
        activeLook: Look,
        labelBitmap: Bitmap?,
        spinStep: SpinTracker.Step,
    ): RemoteViews {
        val layout = when (info.size) {
            Size.Small -> R.layout.widget_arc_small
            Size.Strip -> R.layout.widget_arc_strip
            Size.Player -> R.layout.widget_arc_player
        }
        return RemoteViews(context.packageName, layout).apply {
            setOnClickPendingIntent(R.id.arc_root, openApp())

            if (info.size == Size.Strip) {
                coverSquare?.let { setImageViewBitmap(R.id.arc_cover, it) } ?: setImageViewResource(R.id.arc_cover, R.drawable.arc_widget_blank)
                setProgressBar(R.id.arc_line, 1000, permille, false)
                setImageViewResource(R.id.arc_play_icon, if (state.isPlaying) R.drawable.arc_widget_pause else R.drawable.arc_widget_play)
                setOnClickPendingIntent(R.id.arc_play, playback(MusicWidgetReceiver.ACTION_PLAY_PAUSE, 1))
                setTextViewText(R.id.arc_title, state.title ?: context.getString(R.string.no_song_playing))
                setTextViewText(R.id.arc_artist, state.artist ?: context.getString(R.string.tap_to_open))
                setOnClickPendingIntent(R.id.arc_prev, playback(MusicWidgetReceiver.ACTION_PREVIOUS, 2))
                setOnClickPendingIntent(R.id.arc_next, playback(MusicWidgetReceiver.ACTION_NEXT, 3))
                setViewVisibility(R.id.arc_prev, if (info.width >= 300) View.VISIBLE else View.GONE)
                return@apply
            }

            setRecord(info, state, permille, style, smallProgress, activeLook, labelBitmap, spinStep)
            if (info.size == Size.Small) return@apply

            setImageViewResource(R.id.arc_play_icon, if (state.isPlaying) R.drawable.arc_widget_pause else R.drawable.arc_widget_play)
            setOnClickPendingIntent(R.id.arc_play, playback(MusicWidgetReceiver.ACTION_PLAY_PAUSE, 1))

            val titleText = state.title ?: context.getString(R.string.no_song_playing)
            setTextViewText(R.id.arc_title, titleText)
            setTextViewTextSize(R.id.arc_title, TypedValue.COMPLEX_UNIT_SP, if (titleText.length > 18) 15.5f else 18f)
            setTextViewText(R.id.arc_artist, state.artist ?: context.getString(R.string.tap_to_open))
            setOnClickPendingIntent(R.id.arc_next, playback(MusicWidgetReceiver.ACTION_NEXT, 3))

            setCounter(state)

            setOnClickPendingIntent(R.id.arc_like, playback(MusicWidgetReceiver.ACTION_LIKE, 4))
            setImageViewResource(R.id.arc_like, if (state.liked) R.drawable.favorite else R.drawable.favorite_border)
            setInt(R.id.arc_like, "setColorFilter", if (state.liked) activeLook.accent else Color.WHITE)
            setContentDescription(R.id.arc_like, context.getString(if (state.liked) R.string.action_remove_like else R.string.action_like))

            val hasSong = state.title != null
            val song = if (hasSong) View.VISIBLE else View.GONE
            setViewVisibility(R.id.arc_like, song)
            setViewVisibility(R.id.arc_play, song)
            setViewVisibility(R.id.arc_next, song)
            setViewVisibility(R.id.arc_idle_play, if (hasSong) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.arc_idle_play, playback(MusicWidgetReceiver.ACTION_PLAY_PAUSE, 1))
        }
    }

    /** With no song, the faceplate shows an empty platter (small) or a recessed 'a' + 'r c •' (player). */
    private fun RemoteViews.setRecord(
        info: WidgetInfo,
        state: NowPlaying,
        permille: Int,
        style: ArcWidgetStyle,
        smallProgress: Boolean,
        activeLook: Look,
        labelBitmap: Bitmap?,
        spinStep: SpinTracker.Step,
    ) {
        val hasSong = state.title != null
        val song = if (hasSong) View.VISIBLE else View.GONE
        val small = info.size == Size.Small
        val spinning = spinStep.spinning
        val coasting = spinStep.coasting
        val keepCoastVisible = spinStep.keepCoastVisible

        setViewVisibility(R.id.arc_record, song)
        if (!small) setViewVisibility(R.id.arc_info, song)
        setViewVisibility(R.id.arc_word, View.GONE)
        setOnClickPendingIntent(R.id.arc_hit, playback(MusicWidgetReceiver.ACTION_PLAY_PAUSE, 1))

        if (labelBitmap != null) {
            setImageViewBitmap(R.id.arc_cover, labelBitmap)
            if (coasting || keepCoastVisible) setImageViewBitmap(R.id.arc_cover_coast_b, labelBitmap)
        } else {
            setImageViewResource(R.id.arc_cover, R.drawable.arc_widget_blank)
        }

        // A hidden ViewFlipper keeps its flip timer running, so a reused one resumes at a random quarter
        // turn. Each start (new spinSession) adds a new spinner at child 0, the paused angle; while it
        // plays, the same stable id makes every reapply, progress ticks included, keep that spinner.
        removeAllViews(R.id.arc_spin_box)
        if (spinning && labelBitmap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val spinner = RemoteViews(context.packageName, R.layout.widget_arc_spin).apply {
                SPIN_VIEW_IDS.forEach { setImageViewBitmap(it, labelBitmap) }
            }
            addStableView(R.id.arc_spin_box, spinner, spinStep.spinSession)
        }

        when {
            spinning -> {
                setViewVisibility(R.id.arc_coast, View.GONE)
                setDisplayedChild(R.id.arc_coast, 0)
            }
            coasting -> {
                setViewVisibility(R.id.arc_coast, View.VISIBLE)
                setDisplayedChild(R.id.arc_coast, 1)
            }
            keepCoastVisible -> setViewVisibility(R.id.arc_coast, View.VISIBLE)
            else -> {
                setViewVisibility(R.id.arc_coast, View.GONE)
                setDisplayedChild(R.id.arc_coast, 0)
            }
        }

        val width = info.width
        val height = info.height
        val sized = width > 0 && height > 0
        // Render at full 1x dp (2x dp for the idle artwork) so the gradients stay smooth.
        val scale = if (!hasSong) 2 else 1
        val bmpW = ((if (sized) width else if (small) 180 else 400) * scale).coerceIn(120, if (!hasSong) 760 else 440)
        val bmpH = ((if (sized) height else if (small) 180 else 196) * scale).coerceIn(100, if (!hasSong) 420 else 320)
        setImageViewBitmap(R.id.arc_ground, cachedGround(activeLook.edge, style, small, !hasSong, bmpW, bmpH))

        if (small) {
            val showRing = hasSong && smallProgress
            setViewVisibility(R.id.arc_small_ring, if (showRing) View.VISIBLE else View.GONE)
            if (showRing) {
                val ringVal = smallRingProgress(permille)
                setProgressBar(R.id.arc_ring_tail, 1000, ringVal, false)
                setProgressBar(R.id.arc_ring_head, 1000, ringVal, false)
                setInt(R.id.arc_ring_cap, "setColorFilter", activeLook.accent)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val tint = ColorStateList.valueOf(activeLook.accent)
                    setColorStateList(R.id.arc_ring_tail, "setProgressTintList", tint)
                    setColorStateList(R.id.arc_ring_head, "setProgressTintList", tint)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sized) {
                val side = minOf(width, height).toFloat()
                val ringSize = side * 0.89f
                val record = if (smallProgress) ringSize * 0.765f else side * 0.82f
                val label = record * 0.43f
                setSizeDp(R.id.arc_small_ring, ringSize, ringSize)
                setSizeDp(R.id.arc_record, record * 1.3f, record * 2f)
                setSizeDp(R.id.arc_disc, label, label)
                setSizeDp(R.id.arc_hit, record, record)
            }
            return
        }

        // Player size: Niagara-safe inset, World Pinch tonearm with curved pull-back on pause.
        val air = dp(((height - 170) / 3f).coerceIn(0f, 12f))
        setViewPadding(R.id.arc_inset, if (width >= 380) dp(16f) else 0, air, 0, air)
        setViewVisibility(R.id.arc_time, if (height == 0 || height >= 165) View.VISIBLE else View.GONE)

        setInt(R.id.arc_arm, "setColorFilter", activeLook.accent)
        if (Visuals.still.value) {
            setViewVisibility(R.id.arc_arm_layer, if (state.isPlaying) View.VISIBLE else View.GONE)
            setBoolean(R.id.arc_arm, "setEnabled", true)
            setBoolean(R.id.arc_arm_shadow, "setEnabled", true)
        } else {
            setViewVisibility(R.id.arc_arm_layer, View.VISIBLE)
            setBoolean(R.id.arc_arm, "setEnabled", state.isPlaying)
            setBoolean(R.id.arc_arm_shadow, "setEnabled", state.isPlaying)
        }

        val recordDp = if (sized) minOf(height * 1.094f, width * 0.55f) else 186f
        val armTravel = dpF(recordDp * 2f * (19f / 200f))
        playerArmTravelPx[info.id] = armTravel

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val translationY = armTravel * permille / 1000f
            lastPlayerArmPx[info.id] = translationY.roundToInt()
            setFloat(R.id.arc_arm_layer, "setTranslationY", translationY)
            if (!sized) return
            val label = recordDp * 0.43f
            val dip = TypedValue.COMPLEX_UNIT_DIP
            setSizeDp(R.id.arc_record, recordDp * 1.3f, recordDp * 2f)
            setSizeDp(R.id.arc_disc, label, label)
            setSizeDp(R.id.arc_hit, label, label)
            setViewLayoutMargin(R.id.arc_record, RemoteViews.MARGIN_END, recordDp * -0.247f, dip)
            setViewLayoutMargin(R.id.arc_record, RemoteViews.MARGIN_TOP, recordDp * 0.03f, dip)
            setViewPadding(R.id.arc_info, dp(18f), dp(18f), dp(recordDp * 0.903f + 4f), 0)
        }
    }

    private fun RemoteViews.setSizeDp(viewId: Int, widthDp: Float, heightDp: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setViewLayoutWidth(viewId, widthDp, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(viewId, heightDp, TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    private fun smallRingProgress(permille: Int): Int =
        (permille * 97 / 100).coerceIn(15, 970)

    private fun dp(value: Float) = (value * context.resources.displayMetrics.density).toInt()

    private fun dpF(value: Float) = value * context.resources.displayMetrics.density

    // The launcher ticks the counter itself, so it costs Arc nothing while it runs.
    private fun RemoteViews.setCounter(state: NowPlaying) {
        val position = state.positionNow()
        setChronometer(R.id.arc_time, SystemClock.elapsedRealtime() - position, null, state.moving)
        // A stopped counter still works out its time from the clock when the launcher redraws it, so it would jump ahead.
        if (!state.moving) setTextViewText(R.id.arc_time, DateUtils.formatElapsedTime(position / 1000))
    }

    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS)

    // Widget taps may start a foreground service from the background, so play goes straight to it.
    private fun playback(action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(context, code, Intent(context, MusicService::class.java).setAction(action), FLAGS)

    private suspend fun loadArt(url: String, size: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url).size(size, size).allowHardware(false).build()
                SingletonImageLoader.get(context).execute(request).image?.toBitmap()
            }.getOrNull()
        }

    private fun defaultLook(): Look {
        val edge = context.getColor(R.color.arc_widget_arm)
        return Look(edge, coverGround(edge).accent.toArgb())
    }

    private fun cachedGround(edge: Int, style: ArcWidgetStyle, small: Boolean, noSong: Boolean, width: Int, height: Int): Bitmap {
        val key = GroundKey(edge, style, small, noSong, width, height)
        groundCache[key]?.let { return it }
        if (groundCache.size >= MAX_GROUND_CACHE) groundCache.clear()
        return renderGround(edge, style, small, noSong, width, height).also { groundCache[key] = it }
    }

    /** Metal faceplate (with the idle graphics when [noSong]) or the record's colour bleeding in from its side. */
    private fun renderGround(edge: Int, style: ArcWidgetStyle, small: Boolean, noSong: Boolean, width: Int, height: Int): Bitmap {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val w = width.toFloat()
        val h = height.toFloat()

        if (noSong) {
            // Neutral dark faceplate.
            val basePaint = Paint(Paint.DITHER_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(Color.parseColor("#22252B"), Color.parseColor("#17191E"), Color.parseColor("#0F1014")),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w, h, basePaint)
            val sheenPaint = Paint(Paint.DITHER_FLAG).apply {
                shader = RadialGradient(
                    w * 0.14f, -h * 0.15f, maxOf(w, h) * 0.85f,
                    intArrayOf(Color.argb(24, 210, 220, 240), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w, h, sheenPaint)
            if (small) drawSmallIdlePlatter(canvas, w, h) else drawWideIdleWordmark(canvas, w, h)
            return output
        }

        val hct = Hct.fromInt(edge)
        val grey = hct.chroma < 8.0
        val hue = hct.hue
        val chroma = if (grey) hct.chroma else (hct.chroma * 1.15).coerceIn(22.0, 56.0)

        when (style) {
            ArcWidgetStyle.MATTE -> {
                // A dark tonal band (17.5 -> 13.5 -> 10.2), lit from the upper left.
                val plateChroma = if (grey) hct.chroma * 0.55 else (hct.chroma * 0.62).coerceIn(12.0, 26.0)
                val topLeft = Hct.from(hue, plateChroma, 17.5).toInt()
                val mid = Hct.from(hue, plateChroma * 0.94, 13.5).toInt()
                val bottomRight = Hct.from(hue, plateChroma * 0.88, 10.2).toInt()
                val basePaint = Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(topLeft, mid, bottomRight),
                        floatArrayOf(0f, 0.54f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, basePaint)

                val sheenColor = Hct.from(hue, plateChroma * 0.9, 24.0).toInt()
                val sheenPaint = Paint(Paint.DITHER_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.14f, -h * 0.15f, maxOf(w, h) * 0.86f,
                        intArrayOf(ColorUtils.setAlphaComponent(sheenColor, 48), Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, sheenPaint)
            }

            ArcWidgetStyle.BLEED -> {
                canvas.drawColor(Color.parseColor("#121316"))
                val cx = if (small) w * 0.5f else w * 0.88f
                val cy = h * 0.5f
                val radius = maxOf(w, h) * if (small) 0.78f else 0.72f
                val primary = Hct.from(hue, if (grey) chroma else chroma.coerceIn(24.0, 56.0), 36.0).toInt()
                val secondary = Hct.from(hue, if (grey) chroma else (chroma * 0.85).coerceIn(18.0, 44.0), 20.0).toInt()
                val bleedPaint = Paint(Paint.DITHER_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, radius.coerceAtLeast(1f),
                        intArrayOf(
                            ColorUtils.setAlphaComponent(primary, 224),
                            ColorUtils.setAlphaComponent(secondary, 152),
                            Color.TRANSPARENT,
                        ),
                        floatArrayOf(0f, 0.46f, 0.88f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, bleedPaint)
            }
        }
        return output
    }

    /** Empty turntable platter in the middle, its bottom-right quarter cut out and mirrored inward, with a Signal dot. */
    private fun drawSmallIdlePlatter(canvas: Canvas, w: Float, h: Float) {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.355f
        val outerOval = RectF(cx - r, cy - r, cx + r, cy + r)
        val flippedOval = RectF(cx, cy, cx + 2f * r, cy + 2f * r)

        val platterPath = Path().apply {
            arcTo(outerOval, 90f, 270f, true)
            arcTo(flippedOval, 270f, -90f, false)
            close()
        }

        canvas.save()
        canvas.clipPath(platterPath)
        val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                cx + r * 0.09f, cy + r * 0.10f, r,
                intArrayOf(Color.argb(88, 0, 0, 0), Color.argb(122, 0, 0, 0), Color.argb(180, 0, 0, 0)),
                floatArrayOf(0f, 0.75f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(cx - r - 2f, cy - r - 2f, cx + r + 2f, cy + r + 2f, wellPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.01f).coerceAtLeast(1f)
        }
        floatArrayOf(0.88f, 0.72f, 0.50f, 0.30f).forEachIndexed { idx, factor ->
            ringPaint.color = if (idx == 0) Color.argb(18, 255, 255, 255) else Color.argb(10, 255, 255, 255)
            canvas.drawCircle(cx, cy, r * factor, ringPaint)
        }

        val innerShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.03f).coerceAtLeast(2f)
            color = Color.argb(165, 0, 0, 0)
        }
        canvas.drawArc(outerOval, 153f, 180f, false, innerShadow)
        canvas.restore()

        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.014f).coerceAtLeast(1.2f)
            color = Color.argb(32, 255, 255, 255)
        }
        canvas.drawArc(outerOval, 90f, 75f, false, rimPaint)
        rimPaint.color = Color.argb(52, 255, 255, 255)
        canvas.drawArc(flippedOval, 270f, -90f, false, rimPaint)

        // Brushed metallic center spindle pin at exact (cx, cy).
        val pinR = (r * 0.098f).coerceAtLeast(4f)
        val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(145, 0, 0, 0) }
        canvas.drawCircle(cx + pinR * 0.18f, cy + pinR * 0.28f, pinR * 1.45f, collarPaint)
        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - pinR, cy - pinR, cx + pinR, cy + pinR,
                intArrayOf(Color.parseColor("#F5F4F0"), Color.parseColor("#AEB3BC"), Color.parseColor("#3D414A")),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, pinR, pinPaint)
        val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 255, 255, 255) }
        canvas.drawCircle(cx - pinR * 0.28f, cy - pinR * 0.28f, pinR * 0.24f, specPaint)

        // Signal dot nested in the flipped bottom-right corner pocket.
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF5A26") }
        canvas.drawCircle(cx + r * 0.68f, cy + r * 0.68f, r * 0.078f, dotPaint)
    }

    /** Recessed quarter-circle 'a' bleeding off left, with 'r c •' in Chalk continuing flush off 'a's tail baseline. */
    private fun drawWideIdleWordmark(canvas: Canvas, w: Float, h: Float) {
        val u = h * 0.54f
        val strokeW = 0.42f * u
        val rA = u - strokeW * 0.5f
        val ox = -w * 0.06f
        // Baseline on the bottom edge.
        val oy = h - 2f * u
        val aCx = ox + u
        val midY = oy + u
        val tailCx = aCx + 2f * u - 2f * strokeW
        val tailBottomY = oy + 2f * u

        val bodyOval = RectF(aCx - rA, midY - rA, aCx + rA, midY + rA)
        val tailOval = RectF(tailCx - rA, midY - rA, tailCx + rA, midY + rA)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeWidth = strokeW
        }

        // Subtle lower-right rim catchlight behind recessed 'a'.
        strokePaint.color = Color.argb(28, 255, 255, 255)
        canvas.save()
        canvas.translate(h * 0.004f, h * 0.005f)
        canvas.drawArc(bodyOval, 90f, 270f, false, strokePaint)
        canvas.drawArc(tailOval, 180f, -90f, false, strokePaint)
        canvas.restore()

        // Recessed dark channel for big 'a'.
        strokePaint.color = Color.argb(114, 0, 0, 0)
        canvas.drawArc(bodyOval, 90f, 270f, false, strokePaint)
        canvas.drawArc(tailOval, 180f, -90f, false, strokePaint)

        // Tight top-left inner wall line on 'a'.
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (h * 0.006f).coerceAtLeast(1.2f)
            color = Color.argb(118, 0, 0, 0)
        }
        val outerBodyOval = RectF(aCx - u + 1f, midY - u + 1f, aCx + u - 1f, midY + u - 1f)
        canvas.drawArc(outerBodyOval, 153f, 198f, false, wallPaint)

        // Small Chalk 'r c •' continuing flush along the exact baseline where big 'a's flipped tail ends!
        val rcH = h * 0.225f
        val uSmall = rcH / 1.45f
        val wSmall = 0.42f * uSmall
        val rR = uSmall - wSmall * 0.5f
        val rcBaseY = tailBottomY
        val rTopY = rcBaseY - rcH
        val rCy = rTopY + uSmall
        val rcStartX = tailCx + h * 0.065f
        val rCx = rcStartX + uSmall
        val rStemX = rCx - rR

        val chalkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            color = Color.parseColor("#F3F2EE")
            strokeWidth = wSmall
        }
        val rPath = Path().apply {
            moveTo(rStemX, rcBaseY)
            lineTo(rStemX, rCy)
            arcTo(RectF(rCx - rR, rCy - rR, rCx + rR, rCy + rR), 180f, 90f, false)
        }
        canvas.drawPath(rPath, chalkPaint)

        val cOuterR = rcH * 0.5f
        val wC = wSmall * 0.86f
        val rC = cOuterR - wC * 0.5f
        val cCy = rcBaseY - cOuterR
        val cCx = rCx + 0.12f * uSmall + cOuterR
        val cExt = 0.12f * uSmall
        chalkPaint.strokeWidth = wC
        val cPath = Path().apply {
            moveTo(cCx + cExt, cCy + rC)
            lineTo(cCx, cCy + rC)
            arcTo(RectF(cCx - rC, cCy - rC, cCx + rC, cCy + rC), 90f, 180f, false)
            lineTo(cCx + cExt, cCy - rC)
            arcTo(RectF(cCx + cExt - rC, cCy - rC, cCx + cExt + rC, cCy + rC), 270f, 2f, false)
        }
        canvas.drawPath(cPath, chalkPaint)

        val dotR = maxOf(2.5f, wSmall * 0.28f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF5A26") }
        canvas.drawCircle(cCx + 0.41f * uSmall, rcBaseY - dotR, dotR, dotPaint)
    }

    /** Compact center-cropped square bitmap rotated to [angle] for the vinyl label (clipped to a circle by `arc_disc`). */
    private fun rotatedLabel(source: Bitmap, angle: Float, targetSize: Int): Bitmap {
        val side = minOf(source.width, source.height)
        val size = minOf(side, targetSize)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val half = size / 2f
        val scale = (if (angle != 0f) size + 2f else size.toFloat()) / side.toFloat()
        val matrix = Matrix().apply {
            setTranslate(-source.width / 2f, -source.height / 2f)
            postScale(scale, scale)
            if (angle != 0f) postRotate(angle)
            postTranslate(half, half)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        Canvas(output).drawBitmap(source, matrix, paint)
        return output
    }

    /** A square crop of [source] with softened corners (for the Strip layout). */
    private fun shaped(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setTranslate(-(source.width - side) / 2f, -(source.height - side) / 2f) })
            }
        }
        val radius = side * 0.08f
        Canvas(output).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), radius, radius, paint)
        return output
    }

    internal companion object {
        const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        const val TURN_MS = SpinTracker.TURN_MS
        const val CLOCK_SYNC_THRESHOLD_MS = 500L
        const val LABEL_SIZE_PX = 192
        const val MAX_GROUND_CACHE = 6
        const val DEFAULT_ARM_TRAVEL_DP = 35.34f
        val SPIN_VIEW_IDS = intArrayOf(R.id.arc_spin_0, R.id.arc_spin_1, R.id.arc_spin_2, R.id.arc_spin_3)
    }
}
