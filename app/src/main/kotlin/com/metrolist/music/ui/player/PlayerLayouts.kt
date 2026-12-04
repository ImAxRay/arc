/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import com.metrolist.music.arc.rememberOutputIcon
import com.metrolist.music.arc.showOutputSwitcher
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.arc.CornerExtras
import com.metrolist.music.arc.playerExtras
import com.metrolist.music.arc.animatedPanelSide
import com.metrolist.music.arc.CapsuleSize
import com.metrolist.music.arc.vinyl.VinylPlayer
import com.metrolist.music.extensions.togglePlayPause
import com.metrolist.music.extensions.toggleRepeatMode
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.BottomSheetState
import com.metrolist.music.ui.component.Lyrics

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.unit.Dp

/** The turntable layout, with the same bottom buttons as the cover layout. */
@Composable
internal fun AnimatedVisibilityScope.VinylLayout(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    isPlaying: Boolean,
    isCasting: Boolean,
    isListenTogetherGuest: Boolean,
    showInlineLyrics: Boolean,
    navBottomInset: Dp,
    contentColor: Color,
    liked: State<Boolean>,
    repeatMode: Int,
    turntable: Boolean,
    panelOnLeft: Boolean,
    onPrevious: () -> Unit,
    onHoldLabel: () -> Unit,
    onToggleLyrics: () -> Unit,
    openLyricsMenuByHold: () -> Unit,
    openPlayerMenu: () -> Unit,
    onArtist: (String) -> Unit,
    onAlbum: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val reversePosState = playerConnection.reverseLoopPositionMs.collectAsStateWithLifecycle()
    VinylPlayer(
        mediaMetadata = mediaMetadata.value,
        isPlaying = isPlaying,
        canControl = !isListenTogetherGuest,
        scratchPlayer = playerConnection.player.takeUnless { isCasting },
        showLyrics = showInlineLyrics,
        bottomInset = navBottomInset + CapsuleSize + 24.dp,
        positionProvider = { reversePosState.value ?: progress.effectivePosition },
        durationProvider = { progress.duration },
        contentColor = contentColor,
        onTogglePlay = playerConnection::togglePlayPause,
        onPrevious = onPrevious,
        onNext = playerConnection::seekToNext,
        onBeforeScratch = {
            if (playerConnection.service.abLoops.isReverseLoopRunning() || playerConnection.abLoop.value != null) {
                playerConnection.clearAbLoop(resumePlayer = false)
            }
        },
        liked = liked.value,
        onToggleLike = playerConnection::toggleLike,
        turntable = turntable,
        leftHanded = animatedPanelSide(panelOnLeft),
        onHoldLabel = onHoldLabel,
        bottomBar = {
            val shuffled by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()
            // Same buttons at the same spots as the normal player, so switching layouts moves nothing.
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = navBottomInset),
            ) {
                CornerExtras(
                    extras =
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
                        ),
                    side = animatedPanelSide(panelOnLeft),
                    width = maxWidth,
                    content = Color.White,
                )
            }
        },
        onOpenArtist = onArtist,
        onOpenAlbum = onAlbum,
        onSeek = progress::seekTo,
        lyrics = {
            InlineLyricsView(
                mediaMetadata = mediaMetadata.value,
                showLyrics = true,
                sliderPositionProvider = { progress.sliderPosition },
            )
        },
        modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
    )
}

/** The cover (or the lyrics in its place) with the space the arc layer draws its controls into. */
@Composable
internal fun CoverLayout(
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    state: BottomSheetState,
    showInlineLyrics: Boolean,
    coverSquare: Boolean,
    bareCover: Boolean,
    isListenTogetherGuest: Boolean,
    coverBottom: MutableFloatState,
    coverSwipeShift: Animatable<Float, AnimationVector1D>,
    bottomInset: Dp,
    onCoverTap: () -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val hasSong by remember { derivedStateOf { mediaMetadata.value != null } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .padding(bottom = bottomInset)
                .animateContentSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                (if (coverSquare) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.weight(1f))
                    .onGloballyPositioned { coverBottom.floatValue = it.boundsInParent().bottom }
                    .graphicsLayer { translationX = coverSwipeShift.value },
        ) {
            if (bareCover) CoverPeeks(coverSwipeShift) { mediaMetadata.value?.id }
            val sliderPositionProvider = remember(progress) { { progress.sliderPosition } }
            val isExpandedProvider = remember(state) { { state.isExpanded } }
            AnimatedContent(
                targetState = showInlineLyrics,
                label = "Lyrics",
                transitionSpec = { fadeIn(tween(LYRICS_FADE_MS)) togetherWith fadeOut(tween(LYRICS_FADE_MS)) },
            ) { showLyrics ->
                if (showLyrics) {
                    InlineLyricsView(
                        mediaMetadata = mediaMetadata.value,
                        showLyrics = showLyrics,
                        sliderPositionProvider = sliderPositionProvider,
                    )
                } else {
                    Thumbnail(
                        sliderPositionProvider = sliderPositionProvider,
                        modifier = Modifier.nestedScroll(state.preUpPostDownNestedScrollConnection),
                        isPlayerExpanded = isExpandedProvider,
                        isListenTogetherGuest = isListenTogetherGuest,
                        fullBleed = true,
                        onCoverTap = onCoverTap,
                    )
                }
            }
        }

        if (hasSong) controls()

        Spacer(Modifier.height(8.dp))
    }
}
