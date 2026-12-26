/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.player

import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.animateColorAsState
import io.github.imaxray.arc.arc.ArcAddonNotesKey
import io.github.imaxray.arc.arc.ArcAddonsOnKey
import io.github.imaxray.arc.arc.ArcAudioDetailsKey
import io.github.imaxray.arc.arc.PlaySources
import io.github.imaxray.arc.arc.AddonLists
import io.github.imaxray.arc.arc.ArcHints
import io.github.imaxray.arc.playback.PlaybackSource
import io.github.imaxray.arc.arc.rememberAudioDetails
import io.github.imaxray.arc.arc.rememberOutputIcon
import io.github.imaxray.arc.arc.showOutputSwitcher
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.CrossfadeEnabledKey
import io.github.imaxray.arc.constants.CrossfadeDurationKey
import io.github.imaxray.arc.constants.CrossfadeKeepAlbumsGaplessKey
import io.github.imaxray.arc.arc.AlbumCrossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.datastore.preferences.core.edit
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.imaxray.arc.arc.CapsuleButton
import io.github.imaxray.arc.arc.ArcLabels
import io.github.imaxray.arc.arc.ThumbArcControls
import io.github.imaxray.arc.arc.playerExtras
import io.github.imaxray.arc.arc.likePop
import io.github.imaxray.arc.arc.rememberEndDot
import io.github.imaxray.arc.arc.rememberSongSwitch
import io.github.imaxray.arc.arc.songHandoverLeadMs
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.extensions.toggleRepeatMode
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.utils.rememberPreference

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.State
import androidx.compose.ui.unit.Dp
import io.github.imaxray.arc.arc.PlayHoldState

/** Artists YouTube has no page for are kept under a local id, found (or created) by name. */
internal suspend fun artistPage(database: io.github.imaxray.arc.db.MusicDatabase, song: MediaMetadata, name: String, id: String?): String? =
    id ?: withContext(Dispatchers.IO) {
        database.artistByName(name)?.id ?: run {
            database.withTransaction { insert(song) }
            database.artistByName(name)?.id
        }
    }

/** The arc and its buttons, drawn over the cover layout. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArcControlsLayer(
    metadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    effectiveIsPlaying: Boolean,
    liked: State<Boolean>,
    songRowId: State<String?>,
    repeatMode: Int,
    isListenTogetherGuest: Boolean,
    isCasting: Boolean,
    isMuted: Boolean,
    playbackEnded: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    playHold: PlayHoldState,
    showInlineLyrics: Boolean,
    panelOnLeft: Boolean,
    toCorner: State<Float>,
    bottomInset: Dp,
    bareCover: Boolean,
    /** The window is wide: [SideBySideLayout] draws the cover, and the controls are a [SidePanel] from [panelTop] on. */
    besideCover: Boolean = false,
    panelTop: Dp = 0.dp,
    cornerRoom: Dp = 0.dp,
    cornerArc: Boolean,
    /** A split screen or a flip phone's outer screen leaves the next song out, so more of the cover shows. */
    roomForNext: Boolean = true,
    groundDeep: State<Color>,
    groundNear: State<Color>,
    accent: State<Color>,
    onAccent: State<Color>,
    swipeShift: Animatable<Float, AnimationVector1D>,
    coverSwipe: androidx.compose.runtime.MutableState<Modifier>,
    coverSlide: CoverSlide,
    topLimit: () -> Float,
    onMain: () -> Unit,
    onToggleLyrics: () -> Unit,
    openLyricsMenuByHold: () -> Unit,
    openPlayerMenu: () -> Unit,
    openAlbum: () -> Unit,
    onArtist: (String) -> Unit,
    onOpenQueue: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val arcMetadata = metadata.value ?: return
    val liked = liked.value
    val contentColor by animateColorAsState(MaterialTheme.colorScheme.onBackground, label = "TextBackgroundColor")
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val copiedTitleStr = stringResource(R.string.copied_title)
    val copiedArtistStr = stringResource(R.string.copied_artist)
        val shuffled by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()
        val crossfadeOn by rememberPreference(CrossfadeEnabledKey, false)
        val crossfadeSeconds by rememberPreference(CrossfadeDurationKey, 5f)
        val keepAlbumsGapless by rememberPreference(CrossfadeKeepAlbumsGaplessKey, true)
        LaunchedEffect(context) { AlbumCrossfade.ensureLoaded(context) }
        val albumOverrides by AlbumCrossfade.overrides.collectAsStateWithLifecycle()
        val arcScope = rememberCoroutineScope()
        val handoverLead =
            remember(arcMetadata.id, progress.duration, crossfadeOn, crossfadeSeconds, keepAlbumsGapless, albumOverrides) {
                songHandoverLeadMs(playerConnection.player, crossfadeOn, crossfadeSeconds, keepAlbumsGapless, albumOverrides)
            }
        val arcEndDot =
            rememberEndDot(
                songId = arcMetadata.id,
                positionMs = { progress.sliderPosition ?: progress.effectivePosition },
                durationMs = progress.duration.let { if (it != C.TIME_UNSET && it > 0L) it else 0L },
                crossfadeLeadMs = handoverLead,
                isPlaying = effectiveIsPlaying,
            )
        val nextUp = rememberNextUp(arcMetadata.id, shuffled, repeatMode, on = !isListenTogetherGuest && !isCasting, onOpen = onOpenQueue)
        val showAudioDetails by rememberPreference(ArcAudioDetailsKey, false)
        val database = LocalDatabase.current
        val addonsOn by rememberPreference(ArcAddonsOnKey, false)
        val addonNotes by rememberPreference(ArcAddonNotesKey, false)
        val sources by PlaySources.byMediaId.collectAsStateWithLifecycle()
        val playSource = sources[arcMetadata.id]?.takeIf { addonsOn }
        val sourceName =
            playSource?.let {
                when (it.source) {
                    PlaybackSource.ADDONS -> it.addonName ?: stringResource(R.string.arc_addons)
                    PlaybackSource.DOWNLOADS -> stringResource(R.string.arc_source_downloaded)
                    PlaybackSource.YOUTUBE -> stringResource(R.string.arc_source_youtube)
                }
            }
        val audioDetails =
            if (showAudioDetails) {
                val storedFormat by remember(arcMetadata.id) { database.format(arcMetadata.id) }.collectAsStateWithLifecycle(null)
                listOfNotNull(rememberAudioDetails(playerConnection.player, storedFormat?.bitrate), sourceName).joinToString("  ·  ").ifEmpty { null }
            } else {
                null
            }
        val found by AddonLists.found.collectAsStateWithLifecycle()
        var noteHiddenFor by remember { mutableStateOf<String?>(null) }
        val addonNote =
            if (addonsOn && addonNotes && !showInlineLyrics && noteHiddenFor != arcMetadata.id && ArcHints.showing == null) {
                found?.takeIf { it.mediaId == arcMetadata.id }?.let { stringResource(R.string.arc_addon_now_on, it.addonName) }
                    ?: playSource?.let {
                        val why =
                            when {
                                it.cached -> stringResource(R.string.arc_source_cached)
                                it.offline -> stringResource(R.string.arc_source_offline)
                                else -> it.why
                            }
                        listOfNotNull(sourceName, why).joinToString("\n")
                    }
            } else {
                null
            }
        val videoBottom by io.github.imaxray.arc.arc.VideoState.videoBottom
        val videoLabelTop by animateFloatAsState(videoBottom ?: 0f, tween(GROUND_FADE_MS), label = "videoLabelTop")
        val mainIcon =
            when {
                isListenTogetherGuest -> if (isMuted) R.drawable.volume_off else R.drawable.volume_up
                playbackEnded -> R.drawable.replay
                effectiveIsPlaying -> R.drawable.pause
                else -> R.drawable.play
            }
        val previous = CapsuleButton(R.drawable.skip_previous, playerConnection::seekToPrevious, enabled = !isListenTogetherGuest && canSkipPrevious)
        val next = CapsuleButton(R.drawable.skip_next, playerConnection::seekToNext, enabled = !isListenTogetherGuest && canSkipNext)
        val share = CapsuleButton(R.drawable.share, {
            io.github.imaxray.arc.arc.shareSong(context, arcMetadata.id, arcMetadata.title, arcMetadata.artists.firstOrNull()?.name)
        })
        val like =
            CapsuleButton(
                if (liked) R.drawable.favorite else R.drawable.favorite_border,
                playerConnection::toggleLike,
                active = liked,
                tint = if (liked) MaterialTheme.colorScheme.error else null,
                iconModifier = Modifier.likePop(liked, arcMetadata.id, known = songRowId.value == arcMetadata.id, greetLiked = true),
                tickOnPress = false,
            )
        val extras =
            playerExtras(
                shuffled = shuffled,
                repeatMode = repeatMode,
                lyricsOpen = showInlineLyrics,
                canControl = !isListenTogetherGuest,
                onShuffle = { playerConnection.player.shuffleModeEnabled = !shuffled },
                onRepeat = { playerConnection.player.toggleRepeatMode() },
                onLyrics = onToggleLyrics,
                onLyricsMenu = openLyricsMenuByHold,
                onMenu = openPlayerMenu,
                outputIcon = rememberOutputIcon(),
                onOutput = { showOutputSwitcher(context) },
            )
        val labels =
            ArcLabels(
                title = arcMetadata.title,
                artists = arcMetadata.artists.filter { it.name.isNotBlank() }.map { it.name to it.id },
                onTitle = openAlbum,
                onTitleHold = {
                    clipboardManager.setPrimaryClip(ClipData.newPlainText(copiedTitleStr, arcMetadata.title))
                    Toast.makeText(context, copiedTitleStr, Toast.LENGTH_SHORT).show()
                },
                onArtist = { name, id ->
                    arcScope.launch { artistPage(database, arcMetadata, name, id)?.let(onArtist) }
                },
                onArtistHold = {
                    val names = arcMetadata.artists.joinToString(", ") { it.name }
                    clipboardManager.setPrimaryClip(ClipData.newPlainText(copiedArtistStr, names))
                    Toast.makeText(context, copiedArtistStr, Toast.LENGTH_SHORT).show()
                },
            )
        val switchSide: (Offset) -> Unit = { at ->
            arcScope.launch {
                context.dataStore.edit { it[io.github.imaxray.arc.arc.ArcPanelLeftKey] = it[io.github.imaxray.arc.arc.ArcPanelLeftKey] != true }
                io.github.imaxray.arc.arc.earnSideSwitchHint(context, at)
            }
        }
        val mainNow by rememberUpdatedState(onMain)
        val likedNow by rememberUpdatedState(liked)
        val haptics = LocalHapticFeedback.current
        if (besideCover) {
            rememberSongSwitch(coverSwipe, swipeShift, previous, next)
            var place by remember { mutableStateOf(Offset.Zero) }
            Box(
                // from below the cover on, which has gestures of its own
                Modifier.padding(top = panelTop).fillMaxSize().onPlaced { place = it.positionInRoot() }.pointerInput(Unit) {
                    // the empty part of the panel answers like it does around the phone's arc
                    detectTapGestures(
                        onTap = { mainNow() },
                        onDoubleTap = { if (!likedNow) playerConnection.toggleLike() },
                        onLongPress = { at ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            switchSide(at + place)
                        },
                    )
                },
            )
            SidePanel(
                onLeft = panelOnLeft,
                top = panelTop,
                bottomInset = bottomInset,
                songId = arcMetadata.id,
                progress = progress,
                isPlaying = effectiveIsPlaying,
                mainIcon = mainIcon,
                onMain = onMain,
                playHold = playHold,
                previous = previous,
                next = next,
                like = like,
                extras = extras,
                labels = labels,
                details = audioDetails,
                note = addonNote,
                onNoteTap = { noteHiddenFor = arcMetadata.id },
                handoverLeadMs = handoverLead,
                cornerRoom = cornerRoom,
                accent = { accent.value },
                onAccent = { onAccent.value },
                deep = { groundDeep.value },
                content = contentColor,
                canControl = !isListenTogetherGuest,
                nextUp = nextUp,
            )
            return
        }
        ThumbArcControls(
            audioDetails = audioDetails,
            note = addonNote,
            onNoteTap = { noteHiddenFor = arcMetadata.id },
            mainIcon = mainIcon,
            onMain = onMain,
            hold = playHold,
            previous = previous,
            next = next,
            share = share,
            like = like,
            extras = extras,
            leftHanded = panelOnLeft,
            toCorner = { toCorner.value },
            bottomInset = bottomInset,
            endDot = arcEndDot,
            nextUp = nextUp.takeIf { roomForNext },
            glowArtwork = if (bareCover) arcMetadata.thumbnailUrl else null,
            coverShown = bareCover,
            cornerArc = cornerArc,
            ground = { groundDeep.value },
            groundNear = { groundNear.value },
            labels = labels,
            topLimit = topLimit,
            labelTop = videoLabelTop,
            swipeShift = swipeShift,
            coverSwipe = coverSwipe,
            coverSlide = coverSlide,
            content = contentColor,
            mainFill = { accent.value },
            mainTint = { onAccent.value },
            positionMs = progress::arcPosition,
            durationMs = { progress.duration.let { if (it == C.TIME_UNSET) 0L else it } },
            onScrub = { progress.sliderPosition = it },
            onSeek = progress::seekTo,
            onSwitchSide = switchSide,
        )
}
