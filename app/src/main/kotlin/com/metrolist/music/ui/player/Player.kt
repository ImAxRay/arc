/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.player

import com.metrolist.music.models.MediaMetadata
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.luminance
import com.metrolist.music.arc.StatusLine
import com.metrolist.music.arc.ArcVideoButtonKey
import com.metrolist.music.arc.VideoState
import com.metrolist.music.arc.VideoToggle
import androidx.activity.compose.BackHandler
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Animatable as ColorAnimatable
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.metrolist.music.arc.differenceBlend
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Player.STATE_ENDED
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.metrolist.music.LocalListenTogetherManager
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.constants.DarkModeKey
import com.metrolist.music.constants.KeepScreenOn
import com.metrolist.music.arc.ArcPanelLeftKey
import com.metrolist.music.arc.ArcPlayerLayoutKey
import com.metrolist.music.arc.ArcLineSignals
import com.metrolist.music.arc.VolumeKnobOverlay
import com.metrolist.music.arc.VolumeKnobState
import com.metrolist.music.arc.twistVolume
import com.metrolist.music.arc.PlayHoldAction
import com.metrolist.music.arc.PlayHoldActionKey
import com.metrolist.music.arc.PlayHoldPicker
import com.metrolist.music.arc.rememberPlayHold
import com.metrolist.music.arc.CornerBoxHeight
import com.metrolist.music.arc.pressBounce
import androidx.compose.material3.IconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.metrolist.music.ui.theme.LocalThemeColor
import com.metrolist.music.ui.theme.MetrolistTheme
import com.metrolist.music.arc.ArcTopIconModeKey
import com.metrolist.music.arc.TopIconMode
import com.metrolist.music.arc.coverGround
import com.metrolist.music.arc.rememberCoverArt
import com.metrolist.music.arc.swipeUpOpens
import com.metrolist.music.arc.topIconTint
import com.metrolist.music.arc.vinyl.TurntableWindow
import com.metrolist.music.arc.vinyl.rememberPhoneLyingFlat
import com.metrolist.music.ui.menu.PlayerMenu
import com.metrolist.music.ui.utils.ShowMediaInfo
import com.metrolist.music.arc.vinyl.ArcVinylPlayerDefault
import com.metrolist.music.arc.vinyl.ArcVinylPlayerKey
import com.metrolist.music.arc.vinyl.VinylPlayerToggle
import com.metrolist.music.arc.vinyl.vinylSwitchTransition
import com.metrolist.music.db.entities.LyricsEntity
import com.metrolist.music.extensions.metadata
import com.metrolist.music.extensions.togglePlayPause
import com.metrolist.music.listentogether.RoomRole
import com.metrolist.music.ui.component.BottomSheet
import com.metrolist.music.ui.component.BottomSheetState
import com.metrolist.music.ui.component.LocalBottomSheetPageState
import com.metrolist.music.ui.component.LocalMenuState
import com.metrolist.music.ui.component.rememberBottomSheetState
import com.metrolist.music.ui.screens.settings.DarkMode
import com.metrolist.music.ui.utils.ShowOffsetDialog
import com.metrolist.music.utils.rememberEnumPreference
import com.metrolist.music.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    pureBlack: Boolean,
) {
    val systemDark = isSystemInDarkTheme()
    val darkMode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val appDark = if (darkMode == DarkMode.AUTO) systemDark else darkMode == DarkMode.ON
    val appScheme = MaterialTheme.colorScheme
    val player = @Composable {
        CompositionLocalProvider(LocalAppColorScheme provides appScheme) {
            PlayerSheet(state, navController, modifier, pureBlack, appDark)
        }
    }
    // The open player is always dark, in the cover's colours, whatever the app's theme.
    if (appDark) player() else MetrolistTheme(darkTheme = true, themeColor = LocalThemeColor.current, content = player)
}

/** The app's own colours, for the mini player, which stays in the app's theme while the open player is always dark. */
private val LocalAppColorScheme = staticCompositionLocalOf<ColorScheme?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheet(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier,
    pureBlack: Boolean,
    appDark: Boolean,
) {
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val menuState = LocalMenuState.current
    val copiedTitleStr = stringResource(R.string.copied_title)
    val copiedArtistStr = stringResource(R.string.copied_artist)
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val playerConnection = LocalPlayerConnection.current ?: return

    var showInlineLyrics by rememberSaveable {
        mutableStateOf(false)
    }

    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val isKeepScreenOn by rememberPreference(KeepScreenOn, false)
    // The player is the only place that holds the screen on; the lyrics view used to clear it whenever it was rebuilt.
    // a video in the cover spot is watched like the full-screen one, so it holds the screen on too
    // derived: the video state is written on every song change, which re-ran the whole player even when nothing showed
    val videoShown by remember {
        derivedStateOf { com.metrolist.music.arc.VideoState.current.value != null && com.metrolist.music.arc.VideoState.view.value == com.metrolist.music.arc.VideoView.VIDEO }
    }
    // called on every pass: a composable call inside && or || shifts the state below it when the left side flips
    val visualsStill = com.metrolist.music.arc.rememberVisualsStill()
    val keepScreenOn = isPlaying && ((isKeepScreenOn && !visualsStill) || showInlineLyrics || videoShown)

    // Holding the main control opens the lyrics menu in lyrics mode. The song list opens by swiping up.
    // 0 is the thumb arc, 1 the small corner arc. A stored 2 is the removed cluster layout.
    val (storedLayout, onPlayerLayoutChange) = rememberPreference(ArcPlayerLayoutKey, 0)
    val playerLayout = storedLayout.coerceIn(0, 1)
    val cornerArc = playerLayout == 1
    // Lyrics fill the screen, so they keep the compact corner controls whatever the layout.
    val thumbArcMode = !showInlineLyrics && !cornerArc
    // Both layouts show the cover edge to edge under the status bar, with its glow below.
    // A sideways swipe below the cover nudges the cover and its glow along with the finger.
    val coverSwipeShift = remember { Animatable(0f) }
    val bareCover = !showInlineLyrics
    // The cover keeps its square box until it has faded out for the lyrics, so it never shows centred in the taller lyrics box.
    var coverSquare by remember { mutableStateOf(bareCover) }
    LaunchedEffect(bareCover) {
        if (!bareCover) delay(LYRICS_FADE_MS.toLong())
        coverSquare = bareCover
    }
    // The line bends around the corner controls, with the title beside it, in lyrics mode and in the corner layout.
    val lyricsLine = showInlineLyrics || cornerArc

    // Apart from the status bar, so switching between song and video doesn't flash the bar in and out again.
    DisposableEffect(state.isExpanded, keepScreenOn) {
        val window = (context as? android.app.Activity)?.window
        if (keepScreenOn && state.isExpanded) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(state.isExpanded, appDark, bareCover) {
        val window = (context as? android.app.Activity)?.window
        if (window != null && state.isExpanded) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.isAppearanceLightStatusBars = false

            // The arc player's cover runs under the status bar, so the player draws its own time and battery instead.
            if (bareCover) {
                insetsController.hide(WindowInsetsCompat.Type.statusBars())
                insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                insetsController.show(WindowInsetsCompat.Type.statusBars())
            }
        }

        onDispose {
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.isAppearanceLightStatusBars = !appDark
                insetsController.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }

    BackHandler(enabled = state.isExpanded) {
        state.collapseSoft()
    }

    // Only "ended" changes what the player shows. Each song change passes through buffering, which must not
    // recompose the whole player twice more, so the raw state is read in effects only.
    val playbackStateValue = playerConnection.playbackState.collectAsStateWithLifecycle()
    val playbackEnded by remember { derivedStateOf { playbackStateValue.value == STATE_ENDED } }
    val mediaMetadataState = playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    // read in lambdas and child layouts only: it changes with every song
    val mediaMetadata by mediaMetadataState
    val hasSong by remember { derivedStateOf { mediaMetadataState.value != null } }
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    // the DB row arrives a frame after each song change and changes with every edit, so the controls only follow the heart
    val songLiked = remember { derivedStateOf { currentSong?.song?.liked == true } }
    val songRowId = remember { derivedStateOf { currentSong?.song?.id } }
    val automix by playerConnection.service.automixItems.collectAsStateWithLifecycle()
    val repeatMode by playerConnection.repeatMode.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val isMuted by playerConnection.isMuted.collectAsStateWithLifecycle()

    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsStateWithLifecycle(initialValue = RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == RoomRole.GUEST

    // Cast state - safely access castConnectionHandler to prevent crashes during service lifecycle changes
    val castHandler =
        remember(playerConnection) {
            try {
                playerConnection.service.castConnectionHandler
            } catch (e: Exception) {
                null
            }
        }
    val isCastingState = castHandler?.isCasting?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val isCasting by isCastingState
    val castPositionState = castHandler?.castPosition?.collectAsStateWithLifecycle() ?: remember { mutableLongStateOf(0L) }
    val castDurationState = castHandler?.castDuration?.collectAsStateWithLifecycle() ?: remember { mutableLongStateOf(0L) }
    val castIsPlaying by castHandler?.castIsPlaying?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }

    val effectiveIsPlaying = if (isCasting) castIsPlaying else isPlaying

    val progress = rememberPlayerProgress(playerConnection, castHandler, isCastingState, castPositionState)

    LaunchedEffect(canSkipNext, automix) {
        if (!canSkipNext && automix.isNotEmpty()) {
            playerConnection.service.addToQueueAutomix(automix[0], 0)
        }
    }

    val scope = rememberCoroutineScope()

    PlayerProgressUpdates(
        progress = progress,
        isPlaying = isPlaying,
        isCasting = isCasting,
        expanded = state.isExpanded,
        visualsStill = visualsStill,
        playbackState = playbackStateValue,
        song = mediaMetadataState,
        castPositionState = castPositionState,
        castDurationState = castDurationState,
    )

    // Auto-switch from repeat one to repeat all when a song ends naturally (the player passed ENDED and moved on), not on manual skips
    val guestNow by rememberUpdatedState(isListenTogetherGuest)
    LaunchedEffect(Unit) {
        var previousMediaId: String? = null
        snapshotFlow { mediaMetadata?.id to playbackEnded }.collect { (currentId, ended) ->
            if (currentId != null && currentId != previousMediaId && previousMediaId != null && ended &&
                repeatMode == Player.REPEAT_MODE_ONE && !guestNow
            ) {
                playerConnection.player.setRepeatMode(Player.REPEAT_MODE_ALL)
            }
            previousMediaId = currentId
        }
    }

    // navigation bars only: the status bar fades in and out with lyrics, and reading it re-ran the whole player every frame
    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The queue no longer peeks out as a bar. It rests just off screen until something opens it.
    val dismissedBound = 0.dp

    // The arc player hides the status bar and menus bring it back, so the gap ignores whether it's showing; otherwise the queue jumps.
    @OptIn(ExperimentalLayoutApi::class)
    val queueTopGap = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 20.dp
    val queueSheetState =
        rememberBottomSheetState(
            dismissedBound = dismissedBound,
            // Stops short of the top so it looks like the bar opened up, not a new screen.
            expandedBound = state.expandedBound - queueTopGap,
            collapsedBound = dismissedBound + 1.dp,
            initialAnchor = 1,
        )

    val sleepDialog = remember { mutableStateOf(false) }
    val panelOnLeft by rememberPreference(ArcPanelLeftKey, false)
    val sleepTimerOn =
        remember(playerConnection.service.sleepTimer?.triggerTime, playerConnection.service.sleepTimer?.pauseWhenSongEnd) {
            playerConnection.service.sleepTimer?.isActive ?: false
        }
    val toggleSleepTimer: () -> Unit = {
        if (sleepTimerOn) {
            playerConnection.service.sleepTimer?.clear()
        } else {
            sleepDialog.value = true
        }
    }
    val heldLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
    val openLyricsMenu = {
        menuState.show {
            com.metrolist.music.ui.menu.LyricsMenu(
                lyricsProvider = { heldLyrics },
                songProvider = { currentSong?.song },
                mediaMetadataProvider = { mediaMetadata ?: error("No song playing") },
                onDismiss = menuState::dismiss,
                onShowOffsetDialog = {
                    bottomSheetPageState.show { ShowOffsetDialog(songProvider = { currentSong?.song }) }
                },
            )
        }
    }
    val openLyricsMenuTaught = {
        openLyricsMenu()
        scope.launch { com.metrolist.music.arc.earnLyricsHoldHint(context) }
        Unit
    }
    val openLyricsMenuByHold = {
        openLyricsMenu()
        scope.launch { com.metrolist.music.arc.lyricsHoldFound(context) }
        Unit
    }
    val (playHoldAction, onPlayHoldAction) = rememberEnumPreference(PlayHoldActionKey, PlayHoldAction.ASK)
    val openPlayHoldPicker = {
        menuState.show {
            PlayHoldPicker(playHoldAction) {
                onPlayHoldAction(it)
                menuState.dismiss()
            }
        }
    }
    val openPlayerMenu = {
        menuState.show {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                playerBottomSheetState = state,
                onShowDetailsDialog = {
                    mediaMetadata?.id?.let { id -> bottomSheetPageState.show { ShowMediaInfo(id) } }
                },
                onDismiss = menuState::dismiss,
                onSleepTimer = toggleSleepTimer,
                onLyrics = openLyricsMenuTaught,
                playerLayout = playerLayout,
                onPlayerLayout = onPlayerLayoutChange,
            )
        }
    }
    val albumScope = rememberCoroutineScope()
    val openAlbum = {
        val albumId = mediaMetadata?.album?.id ?: currentSong?.album?.id ?: currentSong?.song?.albumId
        mediaMetadata?.id?.let { id ->
            com.metrolist.music.arc.openSongAlbum(context, albumScope, navController, id, albumId) { state.collapseSoft() }
        }
        Unit
    }
    val toggleLyrics = { showInlineLyrics = !showInlineLyrics }
    val openArtist: (String) -> Unit = { id ->
        navController.navigate("artist/$id")
        state.collapseSoft()
    }
    val onMain: () -> Unit = {
        when {
            isListenTogetherGuest -> playerConnection.toggleMute()
            isCasting -> if (castIsPlaying) castHandler?.pause() else castHandler?.play()
            playbackEnded -> {
                playerConnection.player.seekTo(0, 0)
                playerConnection.player.playWhenReady = true
            }
            else -> playerConnection.togglePlayPause()
        }
    }
    val toCorner = animateFloatAsState(if (showInlineLyrics || cornerArc) 1f else 0f, spring(0.72f, 260f), label = "arcToCorner")
    val arcCoverBottom = remember { mutableFloatStateOf(0f) }
    val holdMainControl = {
        if (showInlineLyrics) openLyricsMenuTaught() else onPlayerLayoutChange((playerLayout + 1) % 2)
    }
    LaunchedEffect(state.isExpanded) { ArcLineSignals.playerExpanded = state.isExpanded }
    // a snippet is sung along to the lyrics, then the player goes back to how it was
    val snippetRecording by com.metrolist.music.arc.snippet.Snippet.recording.collectAsStateWithLifecycle()
    var lyricsBeforeSnippet by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(snippetRecording != null) {
        if (snippetRecording != null) {
            val text = heldLyrics?.lyrics
            if (!text.isNullOrBlank() && text != com.metrolist.music.db.entities.LyricsEntity.LYRICS_NOT_FOUND) {
                lyricsBeforeSnippet = showInlineLyrics
                showInlineLyrics = true
            }
        } else {
            lyricsBeforeSnippet?.let { showInlineLyrics = it }
            lyricsBeforeSnippet = null
        }
    }
    val playHold =
        rememberPlayHold(
            action = playHoldAction,
            playerConnection = playerConnection,
            inLyrics = showInlineLyrics,
            expanded = state.isExpanded,
            onLyricsMenu = openLyricsMenuTaught,
            onSwitchLayout = { onPlayerLayoutChange((playerLayout + 1) % 2) },
            onPick = openPlayHoldPicker,
        )

    // read only in draw and layer blocks: the sheet's progress changes every frame while it opens or closes
    val backgroundAlpha = { state.progress.coerceIn(0f, 1f) }

    val vinylPlayerEnabled by rememberPreference(ArcVinylPlayerKey, ArcVinylPlayerDefault)
    // The cover and arc layouts sit on a ground in the cover's own colour, so the screen carries on from the cover.
    val orientation = LocalConfiguration.current.orientation
    val coverGroundOn = !vinylPlayerEnabled && orientation != Configuration.ORIENTATION_LANDSCAPE
    val ground = remember { GroundColors() }
    CoverGroundUpdates(ground, mediaMetadataState, coverGroundOn, panelOnLeft, pureBlack)
    LaunchedEffect(Unit) { snapshotFlow { ground.near.value }.collect { com.metrolist.music.arc.VideoState.ground.value = it } }

    val volumeKnob = remember { VolumeKnobState() }
    val knobHaptics = LocalHapticFeedback.current
    val castDeviceName by castHandler?.castDeviceName?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) }
    com.metrolist.music.arc.WatchHost()
    BottomSheet(
        state = state,
        modifier = modifier,
        // On the content, which only exists while the player is open, so Home keeps its taps. Switching the sheet's
        // own modifiers when it left "expanded" restarted its drag handler and dropped every swipe down.
        contentModifier =
            Modifier.twistVolume(
                state = volumeKnob,
                haptics = knobHaptics,
                enabled = { state.isExpanded },
                read = { if (isCasting) castHandler?.castVolume?.value ?: 1f else com.metrolist.music.arc.DeviceVolume.read(context) },
                write = { volume ->
                    if (isCasting) {
                        castHandler?.setVolume(volume)
                    } else {
                        playerConnection.service.playerVolume.value = 1f
                        com.metrolist.music.arc.DeviceVolume.write(context, volume)
                    }
                },
            ),
        background = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer)
                        .drawBehind { if (coverGroundOn) drawRect(ground.near.value, alpha = backgroundAlpha()) },
            )
        },
        onDismiss =
            if (!isListenTogetherGuest) {
                {
                    playerConnection.service.clearAutomix()
                    playerConnection.player.stop()
                    playerConnection.player.clearMediaItems()
                }
            } else {
                null
            },
        collapsedContent = {
            // read both on every pass: a composable read behind ?: rebuilt the mini player whenever the song's colours came or went
            val themeScheme = MaterialTheme.colorScheme
            MaterialTheme(colorScheme = LocalAppColorScheme.current ?: themeScheme) {
                MiniPlayer(
                    positionState = progress.positionState,
                    durationState = progress.durationState,
                    isCollapsed = state.isCollapsed,
                    onClick = { state.expandSoft() },
                )
            }
        },
    ) {
        val onBackgroundColor = MaterialTheme.colorScheme.secondary
        val controlsContent: @Composable ColumnScope.() -> Unit = {
            if (thumbArcMode) {
                // The arc layer drawn over the player takes this space, so the art and title sit above it.
                Spacer(Modifier.weight(1f))
            } else Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = ((toCorner.value - 0.5f) * 2f).coerceIn(0f, 1f) },
            ) {
                Spacer(Modifier.height(24.dp))
                // The arc layer moves its buttons into this space.
                Spacer(Modifier.fillMaxWidth().height(CornerBoxHeight))
            }
        }

        val lyingFlat =
            rememberPhoneLyingFlat(vinylPlayerEnabled && state.isExpanded && !showInlineLyrics && queueSheetState.isCollapsed)
        // Back leaves turntable mode until the phone has been picked up again.
        var turntableDismissed by remember { mutableStateOf(false) }
        LaunchedEffect(lyingFlat) { if (!lyingFlat) turntableDismissed = false }
        val turntable = lyingFlat && !turntableDismissed
        BackHandler(enabled = turntable) { turntableDismissed = true }
        TurntableWindow(turntable, keepStatusHidden = bareCover)

        val (topIconMode, setTopIconMode) = rememberEnumPreference(ArcTopIconModeKey, TopIconMode.COMPLEMENTARY)
        var topModeBannerTicks by remember { mutableStateOf(0) }
        var showTopModeBanner by remember { mutableStateOf(false) }
        LaunchedEffect(topModeBannerTicks) {
            if (topModeBannerTicks == 0) return@LaunchedEffect
            showTopModeBanner = true
            delay(1600L)
            showTopModeBanner = false
        }
        val topIconHaptics = LocalHapticFeedback.current
        val cycleTopIconMode: () -> Unit = {
            topIconHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
            setTopIconMode(topIconMode.next())
            topModeBannerTicks++
        }
        val coverVisibleTop = !vinylPlayerEnabled && !showInlineLyrics && !videoShown
        val useTruePixelNegative = topIconMode == TopIconMode.NEGATIVE && coverVisibleTop

        // Wrap cover + top icons in an offscreen compositing layer only in true pixel-negative mode
        // so BlendMode.Difference inverts the exact album cover pixels behind each icon glyph.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (useTruePixelNegative) {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                    },
        ) {
            when (LocalConfiguration.current.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> {
                    LandscapePlayer(
                        state = state,
                        showInlineLyrics = showInlineLyrics,
                        mediaMetadata = mediaMetadataState,
                        progress = progress,
                        isListenTogetherGuest = isListenTogetherGuest,
                        controls = controlsContent,
                    )
                }

                else -> {
                    val bottomPadding = queueSheetState.collapsedBound
                    AnimatedContent(
                        targetState = vinylPlayerEnabled,
                        transitionSpec = { vinylSwitchTransition() },
                        label = "vinylSwitch",
                        modifier = Modifier.fillMaxSize().swipeUpOpens(queueSheetState),
                    ) { showVinyl -> if (showVinyl) {
                        VinylLayout(
                            mediaMetadata = mediaMetadataState,
                            progress = progress,
                            isPlaying = isPlaying,
                            isCasting = isCasting,
                            isListenTogetherGuest = isListenTogetherGuest,
                            showInlineLyrics = showInlineLyrics,
                            navBottomInset = navBottomInset,
                            contentColor = onBackgroundColor,
                            liked = songLiked,
                            repeatMode = repeatMode,
                            turntable = turntable,
                            panelOnLeft = panelOnLeft,
                            onPrevious = {
                                if (isCasting) castHandler?.skipToPrevious() else playerConnection.player.seekToPreviousMediaItem()
                            },
                            onHoldLabel = holdMainControl,
                            onToggleLyrics = toggleLyrics,
                            openLyricsMenuByHold = openLyricsMenuByHold,
                            openPlayerMenu = openPlayerMenu,
                            onArtist = openArtist,
                            onAlbum = {
                                val albumId = mediaMetadata?.album?.id ?: currentSong?.album?.id ?: currentSong?.song?.albumId
                                if (albumId != null) {
                                    navController.navigate("album/$albumId")
                                    state.collapseSoft()
                                }
                            },
                        )
                    } else CoverLayout(
                        mediaMetadata = mediaMetadataState,
                        progress = progress,
                        state = state,
                        showInlineLyrics = showInlineLyrics,
                        coverSquare = coverSquare,
                        bareCover = bareCover,
                        isListenTogetherGuest = isListenTogetherGuest,
                        coverBottom = arcCoverBottom,
                        coverSwipeShift = coverSwipeShift,
                        bottomInset = bottomPadding + navBottomInset,
                        onCoverTap = openAlbum,
                        controls = controlsContent,
                    )
                    if (!showVinyl && hasSong) {
                        ArcControlsLayer(
                            metadata = mediaMetadataState,
                            progress = progress,
                            effectiveIsPlaying = effectiveIsPlaying,
                            liked = songLiked,
                            songRowId = songRowId,
                            repeatMode = repeatMode,
                            isListenTogetherGuest = isListenTogetherGuest,
                            isCasting = isCasting,
                            isMuted = isMuted,
                            playbackEnded = playbackEnded,
                            canSkipPrevious = canSkipPrevious,
                            canSkipNext = canSkipNext,
                            playHold = playHold,
                            showInlineLyrics = showInlineLyrics,
                            panelOnLeft = panelOnLeft,
                            toCorner = toCorner,
                            bottomInset = bottomPadding + navBottomInset + 8.dp,
                            bareCover = bareCover,
                            cornerArc = cornerArc,
                            groundDeep = ground.deep.asState(),
                            groundNear = ground.near.asState(),
                            accent = ground.accent.asState(),
                            onAccent = ground.onAccent.asState(),
                            swipeShift = coverSwipeShift,
                            topLimit = { arcCoverBottom.floatValue },
                            onMain = onMain,
                            onToggleLyrics = toggleLyrics,
                            openLyricsMenuByHold = openLyricsMenuByHold,
                            openPlayerMenu = openPlayerMenu,
                            openAlbum = openAlbum,
                            onArtist = openArtist,
                            onOpenQueue = queueSheetState::expandSoft,
                        )
                    }
                    }
                }
            }

            if (!turntable) {
                PlayerTopButtons(
                    ground = ground,
                    topIconMode = topIconMode,
                    coverVisibleTop = coverVisibleTop,
                    useTruePixelNegative = useTruePixelNegative,
                    onBackgroundColor = onBackgroundColor,
                    vinylPlayerEnabled = vinylPlayerEnabled,
                    showInlineLyrics = showInlineLyrics,
                    videoShown = videoShown,
                    orientation = orientation,
                    onCollapse = { state.collapseSoft() },
                    onLongClick = cycleTopIconMode,
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = showTopModeBanner && !turntable,
            enter = androidx.compose.animation.fadeIn(tween(150)),
            exit = androidx.compose.animation.fadeOut(tween(250)),
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .padding(top = 14.dp),
        ) {
            val modeLabel =
                stringResource(
                    when (topIconMode) {
                        TopIconMode.ADAPTIVE -> R.string.arc_top_icons_mode_adaptive
                        TopIconMode.NEGATIVE -> R.string.arc_top_icons_mode_negative
                        TopIconMode.COMPLEMENTARY -> R.string.arc_top_icons_mode_complementary
                        TopIconMode.CLASSIC -> R.string.arc_top_icons_mode_classic
                    },
                )
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                androidx.compose.material3.Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
        // The vinyl hides the status bar like the cover layouts, so it gets the same clock and battery line.
        if (!turntable && vinylPlayerEnabled && bareCover) StatusLine(dark = onBackgroundColor.luminance() < 0.5f)
        VolumeKnobOverlay(
            volumeKnob,
            output = if (isCasting) castDeviceName ?: stringResource(R.string.arc_this_phone) else stringResource(R.string.arc_this_phone),
            modifier = Modifier.matchParentSize(),
        )

        Queue(
            state = queueSheetState,
            topGap = queueTopGap,
            sleepDialog = sleepDialog,
            playerBottomSheetState = state,
            background = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
            onBackgroundColor = onBackgroundColor,
            pureBlack = pureBlack,
            showInlineLyrics = showInlineLyrics,
            onToggleLyrics = toggleLyrics,
        )
    }
}

/** The songs on either side, just past the cover's edges, so they slide into view while a sideways swipe nudges the cover. */
@Composable
internal fun BoxScope.CoverPeeks(shift: Animatable<Float, *>, songId: () -> String?) {
    val peeking by remember { derivedStateOf { shift.value != 0f } }
    if (!peeking) return
    val player = LocalPlayerConnection.current?.player ?: return
    val (previous, next) =
        remember(songId()) {
            fun artwork(index: Int) = if (index == C.INDEX_UNSET) null else player.getMediaItemAt(index).let { it.metadata?.thumbnailUrl ?: it.mediaMetadata.artworkUri?.toString() }
            artwork(player.previousMediaItemIndex) to artwork(player.nextMediaItemIndex)
        }
    listOf(previous to -1f, next to 1f).forEach { (artwork, side) ->
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().graphicsLayer { translationX = side * size.width },
            )
        }
    }
}

internal const val LYRICS_FADE_MS = 250

internal const val GROUND_FADE_MS = 500

/** Isolated so animated ground/icon color reads only recompose the top buttons, never the whole player. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.PlayerTopButtons(
    ground: GroundColors,
    topIconMode: TopIconMode,
    coverVisibleTop: Boolean,
    useTruePixelNegative: Boolean,
    onBackgroundColor: Color,
    vinylPlayerEnabled: Boolean,
    showInlineLyrics: Boolean,
    videoShown: Boolean,
    orientation: Int,
    onCollapse: () -> Unit,
    onLongClick: () -> Unit,
) {
    val leftBackdropRgb = if (coverVisibleTop) ground.topLeft.value else ground.near.value.toArgb()
    val videoBackdropRgb = if (coverVisibleTop) ground.topRightInner.value else ground.near.value.toArgb()
    val vinylBackdropRgb = if (coverVisibleTop) ground.topRight.value else ground.near.value.toArgb()
    val collapseTint by animateColorAsState(
        topIconTint(topIconMode, leftBackdropRgb, onBackgroundColor, active = true, truePixelNegative = useTruePixelNegative),
        tween(GROUND_FADE_MS / 2),
        label = "collapseTint",
    )
    val vinylTint by animateColorAsState(
        topIconTint(topIconMode, vinylBackdropRgb, onBackgroundColor, active = vinylPlayerEnabled, truePixelNegative = useTruePixelNegative),
        tween(GROUND_FADE_MS / 2),
        label = "vinylTint",
    )
    val videoTint by animateColorAsState(
        topIconTint(topIconMode, videoBackdropRgb, onBackgroundColor, active = videoShown, truePixelNegative = useTruePixelNegative),
        tween(GROUND_FADE_MS / 2),
        label = "videoTint",
    )

    VinylPlayerToggle(
        contentColor = onBackgroundColor,
        modifier = Modifier.align(Alignment.TopEnd),
        tintOverride = vinylTint,
        differenceNegative = useTruePixelNegative,
        onLongClick = onLongClick,
    )
    val showVideoButton by rememberPreference(ArcVideoButtonKey, true)
    if (!vinylPlayerEnabled && !showInlineLyrics && showVideoButton && VideoState.available.value) {
        VideoToggle(
            contentColor = onBackgroundColor,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    // beside the vinyl toggle (8 dp + its 48 dp) in the top row, which videos start below; no vinyl toggle in landscape
                    .padding(top = 8.dp, end = if (orientation == Configuration.ORIENTATION_LANDSCAPE) 8.dp else 56.dp),
            tintOverride = videoTint,
            differenceNegative = useTruePixelNegative,
            onLongClick = onLongClick,
        )
    }
    CollapsePlayerButton(
        contentColor = collapseTint,
        onClick = onCollapse,
        differenceNegative = useTruePixelNegative,
        onLongClick = onLongClick,
        modifier = Modifier.align(Alignment.TopStart),
    )
}

/** Rolls the player down, for anyone who doesn't know the swipe. Sits opposite the vinyl toggle. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CollapsePlayerButton(
    contentColor: Color,
    onClick: () -> Unit,
    differenceNegative: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val press = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 8.dp, start = 8.dp)
                .pressBounce(press)
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    interactionSource = press,
                    indication = androidx.compose.material3.ripple(bounded = true),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onClick()
                    },
                    onLongClick = onLongClick,
                ),
    ) {
        Icon(
            painterResource(R.drawable.expand_more),
            contentDescription = stringResource(R.string.arc_collapse_player),
            tint = contentColor,
            modifier = Modifier.differenceBlend(differenceNegative),
        )
    }
}

/** The cover's own colours for the ground under the player. Read them in draw blocks and small leaves: they fade on every song change. */
internal class GroundColors {
    val near = ColorAnimatable(Color.Black)
    val deep = ColorAnimatable(Color.Black)
    val accent = ColorAnimatable(Color.White)
    val onAccent = ColorAnimatable(Color.Black)
    val topLeft = mutableStateOf(android.graphics.Color.BLACK)
    val topRightInner = mutableStateOf(android.graphics.Color.BLACK)
    val topRight = mutableStateOf(android.graphics.Color.BLACK)
    var started = false
}

/** Fades [colors] to the playing song's cover, in its own scope so a song change doesn't recompose the whole player. */
@Composable
private fun CoverGroundUpdates(colors: GroundColors, song: State<MediaMetadata?>, on: Boolean, panelOnLeft: Boolean, pureBlack: Boolean) {
    val base = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer
    val art = rememberCoverArt(song.value?.thumbnailUrl.takeIf { on }, upcoming = null, titleOnLeft = panelOnLeft)
    val target = remember(art?.edge) { art?.let { coverGround(it.edge) } }
    val near = target?.near ?: base
    val deep = target?.deep ?: base
    val accent = target?.accent ?: Color.White
    val onAccent = target?.onAccent ?: Color.Black
    LaunchedEffect(art?.topLeft, art?.topRightInner, art?.topRight, base) {
        colors.topLeft.value = art?.topLeft ?: base.toArgb()
        colors.topRightInner.value = art?.topRightInner ?: base.toArgb()
        colors.topRight.value = art?.topRight ?: base.toArgb()
    }
    LaunchedEffect(near, deep, accent, onAccent) {
        // the first colours show at once, like the first value of animateColorAsState
        if (!colors.started) {
            colors.started = true
            colors.near.snapTo(near)
            colors.deep.snapTo(deep)
            colors.accent.snapTo(accent)
            colors.onAccent.snapTo(onAccent)
            return@LaunchedEffect
        }
        launch { colors.near.animateTo(near, tween(GROUND_FADE_MS)) }
        launch { colors.deep.animateTo(deep, tween(GROUND_FADE_MS)) }
        launch { colors.accent.animateTo(accent, tween(GROUND_FADE_MS)) }
        launch { colors.onAccent.animateTo(onAccent, tween(GROUND_FADE_MS)) }
    }
}
