/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.player

import io.github.imaxray.arc.models.MediaMetadata
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.luminance
import io.github.imaxray.arc.arc.StatusLine
import io.github.imaxray.arc.arc.ArcVideoButtonKey
import io.github.imaxray.arc.arc.VideoState
import io.github.imaxray.arc.arc.VideoToggle
import androidx.activity.compose.BackHandler
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Animatable as ColorAnimatable
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material3.LocalContentColor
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
import io.github.imaxray.arc.arc.differenceBlend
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Player.STATE_ENDED
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.DarkModeKey
import io.github.imaxray.arc.constants.KeepScreenOn
import io.github.imaxray.arc.arc.ArcHints
import io.github.imaxray.arc.arc.ArcPanelLeftKey
import io.github.imaxray.arc.arc.ArcPlayerLayoutKey
import io.github.imaxray.arc.arc.ArcLineSignals
import io.github.imaxray.arc.arc.VolumeKnobOverlay
import io.github.imaxray.arc.arc.VolumeKnobState
import io.github.imaxray.arc.arc.twistVolume
import io.github.imaxray.arc.arc.PlayHoldAction
import io.github.imaxray.arc.arc.PlayHoldActionKey
import io.github.imaxray.arc.arc.PlayHoldPicker
import io.github.imaxray.arc.arc.rememberPlayHold
import io.github.imaxray.arc.arc.CornerBoxHeight
import io.github.imaxray.arc.arc.pressBounce
import androidx.compose.material3.IconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.imaxray.arc.ui.theme.LocalThemeColor
import io.github.imaxray.arc.ui.theme.MetrolistTheme
import io.github.imaxray.arc.arc.ArcTopIconModeKey
import io.github.imaxray.arc.arc.TopIconMode
import io.github.imaxray.arc.arc.PlayerShape
import io.github.imaxray.arc.arc.ScaledForTablets
import io.github.imaxray.arc.arc.playerScale
import io.github.imaxray.arc.arc.playerShape
import io.github.imaxray.arc.arc.coverGround
import io.github.imaxray.arc.arc.coverGroundDither
import io.github.imaxray.arc.arc.rememberCoverArt
import io.github.imaxray.arc.arc.swipeUpOpens
import io.github.imaxray.arc.arc.topIconTint
import io.github.imaxray.arc.arc.vinyl.TurntableWindow
import io.github.imaxray.arc.arc.vinyl.rememberPhoneLyingFlat
import io.github.imaxray.arc.ui.menu.PlayerMenu
import io.github.imaxray.arc.ui.utils.ShowMediaInfo
import io.github.imaxray.arc.arc.vinyl.ArcVinylPlayerDefault
import io.github.imaxray.arc.arc.vinyl.ArcVinylPlayerKey
import io.github.imaxray.arc.arc.vinyl.VinylPlayerToggle
import io.github.imaxray.arc.arc.vinyl.vinylSwitchTransition
import io.github.imaxray.arc.db.entities.LyricsEntity
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.extensions.togglePlayPause
import io.github.imaxray.arc.listentogether.RoomRole
import io.github.imaxray.arc.ui.component.BottomSheet
import io.github.imaxray.arc.ui.component.BottomSheetState
import io.github.imaxray.arc.ui.component.LocalBottomSheetPageState
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.rememberBottomSheetState
import io.github.imaxray.arc.ui.screens.settings.DarkMode
import io.github.imaxray.arc.ui.utils.ShowOffsetDialog
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    pureBlack: Boolean,
    /** Over 0, the player also stays open in a column this wide, and there is no mini player. */
    dockWidth: Dp = 0.dp,
) {
    val systemDark = isSystemInDarkTheme()
    val darkMode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val appDark = if (darkMode == DarkMode.AUTO) systemDark else darkMode == DarkMode.ON
    val appScheme = MaterialTheme.colorScheme
    val player = @Composable {
        CompositionLocalProvider(LocalAppColorScheme provides appScheme) {
            PlayerSheet(state, navController, modifier, pureBlack, appDark, dockWidth)
        }
    }
    // The open player is always dark, in the cover's colours, whatever the app's theme.
    if (appDark) {
        player()
    } else {
        MetrolistTheme(darkTheme = true, themeColor = LocalThemeColor.current) {
            // a theme doesn't bring its text colour along: the queue's titles stayed the light theme's dark ones
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = player)
        }
    }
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
    dockWidth: Dp,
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
        derivedStateOf { io.github.imaxray.arc.arc.VideoState.current.value != null && io.github.imaxray.arc.arc.VideoState.view.value == io.github.imaxray.arc.arc.VideoView.VIDEO }
    }
    // called on every pass: a composable call inside && or || shifts the state below it when the left side flips
    val visualsStill = io.github.imaxray.arc.arc.rememberVisualsStill()
    val keepScreenOn = isPlaying && ((isKeepScreenOn && !visualsStill) || showInlineLyrics || videoShown)

    // Holding the main control opens the lyrics menu in lyrics mode. The song list opens by swiping up.
    // 0 is the thumb arc, 1 the small corner arc. A stored 2 is the removed cluster layout.
    val (storedLayout, onPlayerLayoutChange) = rememberPreference(ArcPlayerLayoutKey, 0)
    val playerLayout = storedLayout.coerceIn(0, 1)
    val windowWidth = LocalConfiguration.current.screenWidthDp.dp
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    val shape = playerShape(windowWidth, windowHeight)
    val sideBySide = shape == PlayerShape.SIDE_BY_SIDE
    val playerScale = playerScale(windowWidth, windowHeight)
    val cornerArc = playerLayout == 1 || shape == PlayerShape.SHORT
    // Lyrics that fill the screen keep the compact corner controls whatever the layout; beside the arc they need no room from it.
    val lyricsOverArc = showInlineLyrics && !sideBySide
    val thumbArcMode = !lyricsOverArc && !cornerArc
    // Both layouts show the cover edge to edge under the status bar, with its glow below.
    // A sideways swipe below the cover nudges the cover and its glow along with the finger.
    val coverSwipeShift = remember { Animatable(0f) }
    val coverSwipe = remember { mutableStateOf<Modifier>(Modifier) }
    val coverSlide = remember { CoverSlide() }
    val bareCover = !showInlineLyrics
    val vinylPlayerEnabled by rememberPreference(ArcVinylPlayerKey, ArcVinylPlayerDefault)
    // side by side the cover stays on screen next to the lyrics
    val drawsStatusLine = bareCover || (sideBySide && !vinylPlayerEnabled)
    // The cover keeps its square box until it has faded out for the lyrics, so it never shows centred in the taller lyrics box.
    var coverSquare by remember { mutableStateOf(bareCover) }
    LaunchedEffect(bareCover) {
        if (!bareCover) delay(LYRICS_FADE_MS.toLong())
        coverSquare = bareCover
    }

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

    DisposableEffect(state.isExpanded, appDark, drawsStatusLine) {
        val window = (context as? android.app.Activity)?.window
        if (window != null && state.isExpanded) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.isAppearanceLightStatusBars = false

            // The arc player's cover runs under the status bar, so the player draws its own time and battery instead.
            if (drawsStatusLine) {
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
    LaunchedEffect(queueSheetState) {
        try {
            snapshotFlow { !queueSheetState.isCollapsed && !queueSheetState.isDismissed }.collect { ArcHints.queueOpen = it }
        } finally {
            ArcHints.queueOpen = false
        }
    }

    val sleepDialog = remember { mutableStateOf(false) }
    val (panelOnLeft, setPanelOnLeft) = rememberPreference(ArcPanelLeftKey, false)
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
            io.github.imaxray.arc.ui.menu.LyricsMenu(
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
        scope.launch { io.github.imaxray.arc.arc.earnLyricsHoldHint(context) }
        Unit
    }
    val openLyricsMenuByHold = {
        openLyricsMenu()
        scope.launch { io.github.imaxray.arc.arc.lyricsHoldFound(context) }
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
    val ground = remember { GroundColors() }
    val openPlayerMenu = {
        menuState.show(
            liquid = io.github.imaxray.arc.ui.component.LiquidMenuLook(
                top = ground.near.value,
                bottom = ground.deep.value,
                sheen = ground.accent.value,
            ),
        ) {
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
            io.github.imaxray.arc.arc.openSongAlbum(context, albumScope, navController, id, albumId) { state.collapseSoft() }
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
    // the smallest windows give lyrics everything, the record's half too
    val tinyLyrics = shape == PlayerShape.SHORT && showInlineLyrics
    val toCorner = animateFloatAsState(if (lyricsOverArc || cornerArc) 1f else 0f, spring(0.72f, 260f), label = "arcToCorner")
    val arcCoverBottom = remember { mutableFloatStateOf(0f) }
    val holdMainControl = {
        if (showInlineLyrics) openLyricsMenuTaught() else onPlayerLayoutChange((playerLayout + 1) % 2)
    }
    LaunchedEffect(state.isExpanded) { ArcLineSignals.playerExpanded = state.isExpanded }
    // a snippet is sung along to the lyrics, then the player goes back to how it was
    val snippetRecording by io.github.imaxray.arc.arc.snippet.Snippet.recording.collectAsStateWithLifecycle()
    var lyricsBeforeSnippet by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(snippetRecording != null) {
        if (snippetRecording != null) {
            val text = heldLyrics?.lyrics
            if (!text.isNullOrBlank() && text != io.github.imaxray.arc.db.entities.LyricsEntity.LYRICS_NOT_FOUND) {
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
            // on a wide window there is one layout, for either hand
            onSwitchLayout = { if (sideBySide) setPanelOnLeft(!panelOnLeft) else onPlayerLayoutChange((playerLayout + 1) % 2) },
            onPick = openPlayHoldPicker,
        )

    // read only in draw and layer blocks: the sheet's progress changes every frame while it opens or closes
    val backgroundAlpha = { state.progress.coerceIn(0f, 1f) }

    // The cover and arc layouts sit on a ground in the cover's own colour, so the screen carries on from the cover.
    val coverGroundOn = !vinylPlayerEnabled || tinyLyrics
    CoverGroundUpdates(ground, mediaMetadataState, coverGroundOn, panelOnLeft, pureBlack)
    LaunchedEffect(Unit) { snapshotFlow { ground.near.value }.collect { io.github.imaxray.arc.arc.VideoState.ground.value = it } }

    // opened from the dock, the queue closes back to browsing, not to the full player
    var queueFromDock by remember { mutableStateOf(false) }
    if (queueFromDock) {
        LaunchedEffect(Unit) {
            snapshotFlow { queueSheetState.progress }.first { it > 0.1f }
            snapshotFlow { queueSheetState.progress }.first { it < 0.1f }
            queueFromDock = false
            state.collapseSoft()
        }
    }
    val mainIcon =
        when {
            isListenTogetherGuest -> if (isMuted) R.drawable.volume_off else R.drawable.volume_up
            playbackEnded -> R.drawable.replay
            effectiveIsPlaying -> R.drawable.pause
            else -> R.drawable.play
        }
    if (dockWidth > 0.dp && hasSong) {
        PlayerDock(
            width = dockWidth,
            onLeft = panelOnLeft,
            pageColor = LocalAppColorScheme.current?.background ?: MaterialTheme.colorScheme.background,
            sheet = state,
            song = mediaMetadataState,
            progress = progress,
            mainIcon = mainIcon,
            isPlaying = effectiveIsPlaying,
            liked = songLiked,
            songRowId = songRowId,
            repeatMode = repeatMode,
            canControl = !isListenTogetherGuest,
            canSkipPrevious = canSkipPrevious,
            canSkipNext = canSkipNext,
            playHold = playHold,
            onMain = onMain,
            onLyrics = {
                showInlineLyrics = true
                state.expandSoft()
            },
            onLyricsMenu = openLyricsMenuByHold,
            onMenu = openPlayerMenu,
            onAlbum = openAlbum,
            onArtist = openArtist,
            onQueue = {
                queueFromDock = true
                state.expandSoft()
                queueSheetState.expandSoft()
            },
        )
    }

    val volumeKnob = remember { VolumeKnobState() }
    val knobHaptics = LocalHapticFeedback.current
    val castDeviceName by castHandler?.castDeviceName?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) }
    io.github.imaxray.arc.arc.WatchHost()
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
                read = { if (isCasting) castHandler?.castVolume?.value ?: 1f else io.github.imaxray.arc.arc.DeviceVolume.read(context) },
                write = { volume ->
                    if (isCasting) {
                        castHandler?.setVolume(volume)
                    } else {
                        playerConnection.service.playerVolume.value = 1f
                        io.github.imaxray.arc.arc.DeviceVolume.write(context, volume)
                    }
                },
            ),
        background = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer)
                        .coverGroundDither(
                            enabled = coverGroundOn,
                            near = { ground.near.value },
                            deep = { ground.deep.value },
                            alpha = backgroundAlpha,
                        ),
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
            val scheme = LocalAppColorScheme.current ?: themeScheme
            MaterialTheme(colorScheme = scheme) {
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                    MiniPlayer(
                        positionState = progress.positionState,
                        durationState = progress.durationState,
                        isCollapsed = state.isCollapsed,
                        onClick = { state.expandSoft() },
                    )
                }
            }
        },
    ) {
        val onBackgroundColor = MaterialTheme.colorScheme.secondary
        val controlsContent: @Composable ColumnScope.() -> Unit = {
            if (tinyLyrics) {
                Spacer(Modifier.height(TinyLyricsRow))
            } else if (thumbArcMode) {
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
        TurntableWindow(turntable, playing = isPlaying, keepStatusHidden = bareCover)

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
        // side by side the cover stays when the lyrics open, on the other half
        val coverBeside = !vinylPlayerEnabled && !videoShown
        val useTruePixelNegative = topIconMode == TopIconMode.NEGATIVE && coverVisibleTop

        val (shownOnLeft, sideFade) = rememberSideFade(panelOnLeft, fades = sideBySide && state.isExpanded)
        ScaledForTablets(playerScale) {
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
                val bottomPadding = queueSheetState.collapsedBound
                // measured in the window's own dp, used in the scaled ones
                val bottomSpace = navBottomInset / playerScale
                val arcControls: @Composable (Dp) -> Unit = { panelTop ->
                    if (hasSong) ArcControlsLayer(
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
                        panelOnLeft = shownOnLeft,
                        toCorner = toCorner,
                        bottomInset = if (sideBySide) navBottomInset else bottomPadding + bottomSpace + 8.dp,
                        bareCover = bareCover,
                        besideCover = sideBySide,
                        panelTop = panelTop,
                        // the video and vinyl buttons, which are as large as the rest of a tablet's player
                        cornerRoom = if (panelTop < 100.dp) 100.dp * playerScale else 0.dp,
                        cornerArc = cornerArc,
                        roomForNext = shape != PlayerShape.SHORT,
                        groundDeep = ground.deep.asState(),
                        groundNear = ground.near.asState(),
                        accent = ground.accent.asState(),
                        onAccent = ground.onAccent.asState(),
                        swipeShift = coverSwipeShift,
                        coverSwipe = coverSwipe,
                        coverSlide = coverSlide,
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
                AnimatedContent(
                    targetState = vinylPlayerEnabled && !tinyLyrics,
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
                        navBottomInset = bottomSpace,
                        contentColor = onBackgroundColor,
                        liked = songLiked,
                        repeatMode = repeatMode,
                        turntable = turntable,
                        // the 60 Hz request covers the whole window, so only while nothing is drawn over the record
                        recordAlone = state.isExpanded && queueSheetState.isCollapsed && !menuState.isVisible && !bottomSheetPageState.isVisible,
                        panelOnLeft = panelOnLeft,
                        sideBySide = sideBySide,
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
                } else if (sideBySide) ScaledForTablets(1f / playerScale) {
                    SideBySideLayout(
                        mediaMetadata = mediaMetadataState,
                        progress = progress,
                        state = state,
                        showInlineLyrics = showInlineLyrics,
                        isListenTogetherGuest = isListenTogetherGuest,
                        isPlaying = effectiveIsPlaying,
                        panelOnLeft = shownOnLeft,
                        sideFade = { sideFade.value },
                        ground = ground,
                        coverSwipeShift = coverSwipeShift,
                        coverSwipe = coverSwipe,
                        coverSlide = coverSlide,
                        onCoverTap = openAlbum,
                        lyricsScale = playerScale,
                        controls = arcControls,
                    )
                } else {
                    CoverLayout(
                        mediaMetadata = mediaMetadataState,
                        progress = progress,
                        state = state,
                        showInlineLyrics = showInlineLyrics,
                        coverSquare = coverSquare && shape == PlayerShape.TALL,
                        short = shape == PlayerShape.SHORT,
                        bareCover = bareCover,
                        isListenTogetherGuest = isListenTogetherGuest,
                        coverBottom = arcCoverBottom,
                        coverSwipeShift = coverSwipeShift,
                        coverSwipe = coverSwipe,
                        coverSlide = coverSlide,
                        bottomInset = bottomPadding + bottomSpace,
                        onCoverTap = openAlbum,
                        controls = controlsContent,
                    )
                    AnimatedVisibility(!tinyLyrics, enter = fadeIn(tween(LYRICS_FADE_MS)), exit = fadeOut(tween(LYRICS_FADE_MS))) { arcControls(0.dp) }
                    AnimatedVisibility(
                        tinyLyrics && hasSong,
                        enter = fadeIn(tween(LYRICS_FADE_MS)),
                        exit = fadeOut(tween(LYRICS_FADE_MS)),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { TinyLyricsControls(
                            mainIcon = mainIcon,
                            onMain = onMain,
                            playHold = playHold,
                            accent = { ground.accent.value },
                            onAccent = { ground.onAccent.value },
                            content = MaterialTheme.colorScheme.onBackground,
                            playOnLeft = panelOnLeft,
                            onLyrics = toggleLyrics,
                            onLyricsMenu = openLyricsMenuByHold,
                            modifier = Modifier.padding(bottom = bottomPadding + bottomSpace),
                        ) }
                    }
                }
                }

                if (!turntable && !tinyLyrics) {
                    PlayerTopButtons(
                        ground = ground,
                        topIconMode = topIconMode,
                        coverUnderLeft = if (sideBySide) coverBeside && shownOnLeft == showInlineLyrics else coverVisibleTop,
                        coverUnderRight = if (sideBySide) coverBeside && shownOnLeft != showInlineLyrics else coverVisibleTop,
                        useTruePixelNegative = useTruePixelNegative,
                        onBackgroundColor = onBackgroundColor,
                        vinylPlayerEnabled = vinylPlayerEnabled,
                        showInlineLyrics = showInlineLyrics,
                        videoShown = videoShown,
                        onCollapse = { state.collapseSoft() },
                        onLongClick = cycleTopIconMode,
                    )
                }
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
    coverUnderLeft: Boolean,
    coverUnderRight: Boolean,
    useTruePixelNegative: Boolean,
    onBackgroundColor: Color,
    vinylPlayerEnabled: Boolean,
    showInlineLyrics: Boolean,
    videoShown: Boolean,
    onCollapse: () -> Unit,
    onLongClick: () -> Unit,
) {
    val leftBackdropRgb = if (coverUnderLeft) ground.topLeft.value else ground.near.value.toArgb()
    val videoBackdropRgb = if (coverUnderRight) ground.topRightInner.value else ground.near.value.toArgb()
    val vinylBackdropRgb = if (coverUnderRight) ground.topRight.value else ground.near.value.toArgb()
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
                    // beside the vinyl toggle (8 dp + its 48 dp) in the top row, which videos start below
                    .padding(top = 8.dp, end = 56.dp),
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
internal fun CoverGroundUpdates(colors: GroundColors, song: State<MediaMetadata?>, on: Boolean, panelOnLeft: Boolean, pureBlack: Boolean) {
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
