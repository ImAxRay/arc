/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.player

import androidx.compose.animation.animateColorAsState
import com.metrolist.music.arc.ArcAddonNotesKey
import com.metrolist.music.arc.ArcAddonsOnKey
import com.metrolist.music.arc.ArcAudioDetailsKey
import com.metrolist.music.arc.PlaySources
import com.metrolist.music.arc.AddonLists
import com.metrolist.music.arc.ArcHints
import io.github.imaxray.arc.playback.PlaybackSource
import com.metrolist.music.arc.rememberAudioDetails
import com.metrolist.music.arc.rememberOutputIcon
import com.metrolist.music.arc.showOutputSwitcher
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.constants.CrossfadeEnabledKey
import com.metrolist.music.constants.CrossfadeDurationKey
import com.metrolist.music.constants.CrossfadeKeepAlbumsGaplessKey
import com.metrolist.music.arc.AbLoopChip
import com.metrolist.music.arc.AbLoopDialog
import com.metrolist.music.arc.AlbumCrossfade
import com.metrolist.music.arc.LoopDot
import com.metrolist.music.arc.repeatHoldFound
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.metrolist.music.arc.CapsuleButton
import com.metrolist.music.arc.ArcLabels
import com.metrolist.music.arc.NextUp
import com.metrolist.music.arc.ThumbArcControls
import com.metrolist.music.arc.playerExtras
import com.metrolist.music.arc.likePop
import com.metrolist.music.arc.rememberEndDot
import com.metrolist.music.arc.songHandoverLeadMs
import com.metrolist.music.extensions.metadata
import com.metrolist.music.extensions.toggleRepeatMode
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.utils.rememberPreference

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.State
import androidx.compose.ui.unit.Dp
import com.metrolist.music.arc.PlayHoldState

/** The arc and its buttons, drawn over the cover layout. */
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
    cornerArc: Boolean,
    groundDeep: State<Color>,
    groundNear: State<Color>,
    accent: State<Color>,
    onAccent: State<Color>,
    swipeShift: Animatable<Float, AnimationVector1D>,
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
        val abLoop by playerConnection.abLoop.collectAsStateWithLifecycle()
        val reversePosState = playerConnection.reverseLoopPositionMs.collectAsStateWithLifecycle()
        val currentLoop = abLoop?.takeIf { it.mediaId == arcMetadata.id }
        var showAbLoopBag by remember { mutableStateOf(false) }
        var showAbLoopDialog by remember { mutableStateOf(false) }
        val arcScope = rememberCoroutineScope()
        LaunchedEffect(arcMetadata.id) { showAbLoopBag = false }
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
        val queueWindows = playerConnection.queueWindows.collectAsStateWithLifecycle()
        val currentWindow = playerConnection.currentWindowIndex.collectAsStateWithLifecycle()
        // the queue list updates on its own after a song change; only a different next song changes the card
        val nextKey by remember {
            derivedStateOf {
                queueWindows.value
                currentWindow.value
                val index = playerConnection.player.nextMediaItemIndex
                index to (if (index == C.INDEX_UNSET) null else playerConnection.player.getMediaItemAt(index).mediaId)
            }
        }
        val nextUp =
            remember(nextKey, shuffled, repeatMode, isListenTogetherGuest, isCasting) {
                val player = playerConnection.player
                val index = player.nextMediaItemIndex
                if (isListenTogetherGuest || isCasting || index == C.INDEX_UNSET || index == player.currentMediaItemIndex) {
                    null
                } else {
                    val item = player.getMediaItemAt(index)
                    val meta = item.mediaMetadata
                    NextUp(
                        item.mediaId,
                        meta.title?.toString().orEmpty(),
                        meta.artist?.toString().orEmpty(),
                        item.metadata?.thumbnailUrl ?: meta.artworkUri?.toString(),
                        onOpen = onOpenQueue,
                    ) { player.removeMediaItem(index) }
                }
            }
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
            if (addonsOn && addonNotes && !showInlineLyrics && noteHiddenFor != arcMetadata.id && !ArcHints.lyricsHold && !ArcHints.repeatHold) {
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
        val videoBottom by com.metrolist.music.arc.VideoState.videoBottom
        val videoLabelTop by animateFloatAsState(videoBottom ?: 0f, tween(GROUND_FADE_MS), label = "videoLabelTop")
        ThumbArcControls(
            audioDetails = audioDetails,
            note = addonNote,
            onNoteTap = { noteHiddenFor = arcMetadata.id },
            mainIcon =
                when {
                    isListenTogetherGuest -> if (isMuted) R.drawable.volume_off else R.drawable.volume_up
                    playbackEnded -> R.drawable.replay
                    effectiveIsPlaying -> R.drawable.pause
                    else -> R.drawable.play
                },
            onMain = onMain,
            hold = playHold,
            previous = CapsuleButton(R.drawable.skip_previous, playerConnection::seekToPrevious, enabled = !isListenTogetherGuest && canSkipPrevious),
            next = CapsuleButton(R.drawable.skip_next, playerConnection::seekToNext, enabled = !isListenTogetherGuest && canSkipNext),
            share =
                CapsuleButton(R.drawable.share, {
                    com.metrolist.music.arc.shareSong(context, arcMetadata.id, arcMetadata.title, arcMetadata.artists.firstOrNull()?.name)
                }),
            like =
                CapsuleButton(
                    if (liked) R.drawable.favorite else R.drawable.favorite_border,
                    playerConnection::toggleLike,
                    active = liked,
                    tint = if (liked) MaterialTheme.colorScheme.error else null,
                    iconModifier = Modifier.likePop(liked, arcMetadata.id, known = songRowId.value == arcMetadata.id, greetLiked = true),
                    tickOnPress = false,
                ),
            extras =
                playerExtras(
                    shuffled = shuffled,
                    repeatMode = repeatMode,
                    lyricsOpen = showInlineLyrics,
                    canControl = !isListenTogetherGuest,
                    onShuffle = { playerConnection.player.shuffleModeEnabled = !shuffled },
                    onRepeat = { playerConnection.player.toggleRepeatMode() },
                    onRepeatHold = {
                        showAbLoopBag = !showAbLoopBag
                        arcScope.launch { repeatHoldFound(context) }
                    },
                    abLoopActive = currentLoop != null,
                    onLyrics = onToggleLyrics,
                    onLyricsMenu = openLyricsMenuByHold,
                    onMenu = openPlayerMenu,
                    outputIcon = rememberOutputIcon(),
                    onOutput = { showOutputSwitcher(context) },
                ),
            leftHanded = panelOnLeft,
            toCorner = { toCorner.value },
            bottomInset = bottomInset,
            endDot = arcEndDot,
            nextUp = nextUp,
            glowArtwork = if (bareCover) arcMetadata.thumbnailUrl else null,
            coverShown = bareCover,
            cornerArc = cornerArc,
            ground = { groundDeep.value },
            groundNear = { groundNear.value },
            labels =
                ArcLabels(
                    title = arcMetadata.title,
                    artists = arcMetadata.artists.filter { it.name.isNotBlank() }.map { it.name to it.id },
                    onTitle = openAlbum,
                    onTitleHold = {
                        clipboardManager.setPrimaryClip(ClipData.newPlainText(copiedTitleStr, arcMetadata.title))
                        Toast.makeText(context, copiedTitleStr, Toast.LENGTH_SHORT).show()
                    },
                    onArtist = { name, id ->
                        // artists YouTube has no page for are kept under a local id, found (or created) by name
                        if (id != null) onArtist(id)
                        else arcScope.launch {
                            val localId = withContext(Dispatchers.IO) {
                                database.artistByName(name)?.id ?: run {
                                    database.withTransaction { insert(arcMetadata) }
                                    database.artistByName(name)?.id
                                }
                            }
                            localId?.let(onArtist)
                        }
                    },
                    onArtistHold = {
                        val names = arcMetadata.artists.joinToString(", ") { it.name }
                        clipboardManager.setPrimaryClip(ClipData.newPlainText(copiedArtistStr, names))
                        Toast.makeText(context, copiedArtistStr, Toast.LENGTH_SHORT).show()
                    },
                ),
            topLimit = topLimit,
            labelTop = videoLabelTop,
            swipeShift = swipeShift,
            content = contentColor,
            mainFill = { accent.value },
            mainTint = { onAccent.value },
            positionMs = progress::arcPosition,
            durationMs = { progress.duration.let { if (it == C.TIME_UNSET) 0L else it } },
            onScrub = { progress.sliderPosition = it },
            onSeek = progress::seekTo,
            abLoop = currentLoop,
            reversePositionMs = { reversePosState.value },
            bagOpen = showAbLoopBag,
            onDismissBag = { showAbLoopBag = false },
            onDropLoopDot = { dot, ms, snap ->
                when (dot) {
                    LoopDot.A -> playerConnection.setLoopA(ms, snap)
                    LoopDot.B -> playerConnection.setLoopB(ms, snap, auditionSeam = true)
                }
            },
            onNudgeLoopDot = playerConnection::nudgeLoopDot,
            onToggleBeatSnap = playerConnection::toggleLoopBeatSnap,
            onClearLoop = playerConnection::clearAbLoop,
        )
        if (currentLoop != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.statusBars))
                    .padding(top = 8.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                AbLoopChip(
                    loop = currentLoop,
                    onTap = { showAbLoopBag = !showAbLoopBag },
                    onClear = {
                        playerConnection.clearAbLoop()
                        showAbLoopBag = false
                    },
                )
            }
        }
        if (showAbLoopDialog) {
            AbLoopDialog(
                durationMs = progress.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: (arcMetadata.duration * 1000L),
                currentPositionMs = progress.effectivePosition,
                currentLoop = currentLoop,
                onSetA = { playerConnection.setLoopA(it) },
                onSetB = { playerConnection.setLoopB(it) },
                onSetRange = { a, b -> playerConnection.setLoopSection(a, b) },
                onClear = playerConnection::clearAbLoop,
                onDismiss = { showAbLoopDialog = false },
            )
        }
}
