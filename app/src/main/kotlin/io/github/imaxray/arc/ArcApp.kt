/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc

import io.github.imaxray.arc.arc.ScreenMotion
import io.github.imaxray.arc.arc.displayVersion
import io.github.imaxray.arc.arc.swipeUpOpens
import android.annotation.SuppressLint
import android.content.Intent
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.util.Consumer
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import io.github.imaxray.arc.innertube.models.SongItem
import io.github.imaxray.arc.constants.AppBarHeight
import io.github.imaxray.arc.constants.CheckForUpdatesKey
import io.github.imaxray.arc.constants.DarkModeKey
import io.github.imaxray.arc.constants.DefaultOpenTabKey
import io.github.imaxray.arc.constants.DensityScaleKey
import io.github.imaxray.arc.constants.DynamicThemeKey
import io.github.imaxray.arc.constants.EnableHighRefreshRateKey
import io.github.imaxray.arc.constants.LastSeenVersionKey
import io.github.imaxray.arc.constants.ListenTogetherInTopBarKey
import io.github.imaxray.arc.constants.MiniPlayerBottomSpacing
import io.github.imaxray.arc.arc.CapsuleButton
import io.github.imaxray.arc.arc.CapsuleNavBar
import io.github.imaxray.arc.arc.breakUpAtDock
import io.github.imaxray.arc.arc.earnSearchHoldHint
import io.github.imaxray.arc.arc.CapsuleNavHeight
import io.github.imaxray.arc.arc.CapsuleRow
import io.github.imaxray.arc.arc.TopBarEndPadding
import io.github.imaxray.arc.arc.TopBarTopPadding
import io.github.imaxray.arc.constants.MiniPlayerHeight
import io.github.imaxray.arc.constants.NavigationBarHeight
import io.github.imaxray.arc.constants.PauseListenHistoryKey
import io.github.imaxray.arc.constants.PauseSearchHistoryKey
import io.github.imaxray.arc.constants.PureBlackKey
import io.github.imaxray.arc.constants.SelectedThemeColorKey
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.SearchHistory
import io.github.imaxray.arc.playback.DownloadUtil
import io.github.imaxray.arc.playback.PlayerConnection
import io.github.imaxray.arc.ui.component.AccountSettingsDialog
import io.github.imaxray.arc.ui.component.isRouteSelected
import io.github.imaxray.arc.ui.component.BottomSheetMenu
import io.github.imaxray.arc.ui.component.BottomSheetPage
import io.github.imaxray.arc.ui.component.LocalBottomSheetPageState
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.rememberBottomSheetState
import io.github.imaxray.arc.ui.component.shimmer.ShimmerTheme
import io.github.imaxray.arc.ui.menu.YouTubeSongMenu
import io.github.imaxray.arc.ui.player.BottomSheetPlayer
import io.github.imaxray.arc.ui.screens.Screens
import io.github.imaxray.arc.ui.screens.navigationBuilder
import io.github.imaxray.arc.ui.screens.settings.ChangelogScreen
import io.github.imaxray.arc.ui.screens.settings.DarkMode
import io.github.imaxray.arc.ui.screens.settings.NavigationTab
import io.github.imaxray.arc.ui.theme.DefaultThemeColor
import io.github.imaxray.arc.ui.theme.MetrolistTheme
import io.github.imaxray.arc.ui.utils.appBarScrollBehavior
import io.github.imaxray.arc.ui.utils.resetHeightOffset
import io.github.imaxray.arc.utils.SearchRoutes
import io.github.imaxray.arc.utils.SyncUtils
import io.github.imaxray.arc.utils.ArtistNameAliases
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.safeDataStoreEdit
import io.github.imaxray.arc.utils.get
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.HomeViewModel
import com.valentinilk.shimmer.LocalShimmerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/** Routes that cover the whole screen with a tool of their own, so the bottom navigation steps aside. */
private val NoNavigationBarRoutes = listOf("recognition", "wrapped", "login", "equalizer", "eq_wizard", "listen_together")

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainActivity.ArcApp(
    latestVersionName: String,
    onLatestVersionNameChange: (String) -> Unit,
    playerConnection: PlayerConnection?,
    database: MusicDatabase,
    downloadUtil: DownloadUtil,
    syncUtils: SyncUtils,
) {
    val checkForUpdates by rememberPreference(CheckForUpdatesKey, defaultValue = true)
    var availableUpdate by remember { mutableStateOf<AvailableUpdate?>(null) }

    if (BuildConfig.UPDATER_AVAILABLE) {
        LaunchedEffect(checkForUpdates) {
            if (checkForUpdates) {
                availableUpdate = checkForAppUpdate(onLatestVersionNameChange)
            } else {
                onLatestVersionNameChange(BuildConfig.BASE_VERSION_NAME)
                availableUpdate = null
            }
        }
    }

    val visualsStill = io.github.imaxray.arc.arc.rememberVisualsStill()
    val enableDynamicTheme = rememberPreference(DynamicThemeKey, defaultValue = true).value && !visualsStill
    val enableHighRefreshRate = rememberPreference(EnableHighRefreshRateKey, defaultValue = true).value && !visualsStill

    LaunchedEffect(enableHighRefreshRate) {
        val window = this@ArcApp.window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val layoutParams = window.attributes
            if (enableHighRefreshRate) {
                layoutParams.preferredDisplayModeId = 0
            } else {
                val modes = window.windowManager.defaultDisplay.supportedModes
                val mode60 =
                    modes.firstOrNull { kotlin.math.abs(it.refreshRate - 60f) < 1f }
                        ?: modes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }

                if (mode60 != null) {
                    layoutParams.preferredDisplayModeId = mode60.modeId
                }
            }
            window.attributes = layoutParams
        } else {
            val params = window.attributes
            if (enableHighRefreshRate) {
                params.preferredRefreshRate = 0f
            } else {
                params.preferredRefreshRate = 60f
            }
            window.attributes = params
        }
    }

    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val useDarkTheme =
        remember(darkTheme, isSystemInDarkTheme) {
            if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
        }

    LaunchedEffect(useDarkTheme) {
        setSystemBarAppearance(useDarkTheme)
    }

    val userDensityScale by rememberPreference(DensityScaleKey, defaultValue = 1f)
    val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
    val pureBlack =
        remember(pureBlackEnabled, useDarkTheme) {
            pureBlackEnabled && useDarkTheme
        }

    val (selectedThemeColorInt) = rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())
    val selectedThemeColor = Color(selectedThemeColorInt)

    val showChangelog = rememberSaveable { mutableStateOf(false) }

    val themeColor = rememberCoverThemeColor(playerConnection, enableDynamicTheme, selectedThemeColor)

    val cornerStyle by rememberEnumPreference(io.github.imaxray.arc.arc.ArcCornerStyleKey, io.github.imaxray.arc.arc.ArcCornerStyle.PEBBLE)

    MetrolistTheme(
        darkTheme = useDarkTheme,
        pureBlack = pureBlack,
        themeColor = themeColor,
    ) {
        val currentDensity = LocalDensity.current
        val scaledDensity: Density = remember(currentDensity, userDensityScale) {
            Density(
                density = currentDensity.density * userDensityScale,
                fontScale = currentDensity.fontScale,
            )
        }

        CompositionLocalProvider(LocalDensity provides scaledDensity, io.github.imaxray.arc.arc.LocalArcCorners provides cornerStyle) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface),
        ) {
            val density = LocalDensity.current
            val windowsInsets = WindowInsets.systemBars
            // navigation bars only: the player hides and shows the status bar, which would re-run this whole screen
            val bottomInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

            val navController = rememberNavController()
            DisposableEffect(navController) {
                val listener = androidx.navigation.NavController.OnDestinationChangedListener { controller, destination, args ->
                    io.github.imaxray.arc.arc.Usage.onScreen(controller.currentBackStackEntry?.id, destination.route, args)
                }
                navController.addOnDestinationChangedListener(listener)
                onDispose { navController.removeOnDestinationChangedListener(listener) }
            }

            LaunchedEffect(Unit) {
                val lastSeenVersion = dataStore.data.first()[LastSeenVersionKey] ?: ""
                val currentVersion = BuildConfig.BASE_VERSION_NAME
                if (lastSeenVersion != currentVersion) {
                    showChangelog.value = true
                }
            }

            val homeViewModel: HomeViewModel = hiltViewModel()
            val accountImageUrl by homeViewModel.accountImageUrl.collectAsStateWithLifecycle()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val (previousTab, setPreviousTab) = rememberSaveable { mutableStateOf("home") }

            val (listenTogetherInTopBar) = rememberPreference(ListenTogetherInTopBarKey, defaultValue = true)
            val navigationItems =
                remember(listenTogetherInTopBar) {
                    if (listenTogetherInTopBar) {
                        Screens.MainScreens.filter { it != Screens.ListenTogether }
                    } else {
                        Screens.MainScreens
                    }
                }
            val screenMotion = remember(navigationItems) {
                ScreenMotion(navigationItems.mapIndexed { i, s -> s.route to i }.toMap())
            }
            val (defaultOpenTabInt) = rememberPreference(DefaultOpenTabKey, defaultValue = NavigationTab.HOME.name)
            val defaultOpenTab = remember(defaultOpenTabInt) {
                try {
                    NavigationTab.valueOf(defaultOpenTabInt)
                } catch (_: IllegalArgumentException) {
                    NavigationTab.HOME
                }
            }
            val tabOpenedFromShortcut =
                remember {
                    when (intent?.action) {
                        MainActivity.ACTION_SEARCH -> NavigationTab.SEARCH
                        MainActivity.ACTION_LIBRARY -> NavigationTab.LIBRARY
                        else -> null
                    }
                }

            val topLevelScreens =
                remember {
                    listOf(
                        Screens.Home.route,
                        Screens.Library.route,
                        Screens.ListenTogether.route,
                        "settings",
                    )
                }

            val (query, onQueryChange) =
                rememberSaveable(stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue())
                }

            val onSearch: (String) -> Unit =
                remember {
                    { searchQuery ->
                        if (searchQuery.isNotEmpty()) {
                            navController.navigate(SearchRoutes.resultRoute(searchQuery))

                            lifecycleScope.launch(Dispatchers.IO) {
                                if (dataStore.data.first()[PauseSearchHistoryKey] != true) {
                                    runCatching {
                                        database.insert(SearchHistory(query = searchQuery))
                                    }.onFailure { throwable ->
                                        Timber
                                            .tag("MainActivity")
                                            .w(throwable, "Failed to save search history for query: %s", searchQuery)
                                    }
                                }
                            }
                        }
                    }
                }

            val currentRoute by remember {
                derivedStateOf { navBackStackEntry?.destination?.route }
            }

            val inSearchScreen by remember {
                derivedStateOf { currentRoute?.startsWith("search/") == true }
            }
            // Leaving recognition that the search bar's mic opened goes home, where the Search hold gets explained.
            var lastRoute by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(currentRoute) {
                val left = lastRoute?.startsWith("recognition") == true && currentRoute?.startsWith("recognition") != true
                lastRoute = currentRoute
                if (left && earnSearchHoldHint(this@ArcApp)) {
                    navController.navigate(Screens.Home.route) {
                        popUpTo(navController.graph.startDestinationId) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }
            val navigationItemRoutes =
                remember(navigationItems) {
                    navigationItems.map { it.route }.toSet()
                }

            val shouldShowNavigationBar =
                remember(currentRoute, navigationItemRoutes) {
                    // Everywhere except the screens that are tools of their own, like settings.
                    val route = currentRoute
                    route == null ||
                        navigationItemRoutes.contains(route) ||
                        NoNavigationBarRoutes.none { route.startsWith(it) }
                }

            val navPadding =
                if (shouldShowNavigationBar) {
                    CapsuleNavHeight + 8.dp
                } else {
                    0.dp
                }

            val songKnown by remember(playerConnection) {
                (playerConnection?.mediaMetadata ?: kotlinx.coroutines.flow.MutableStateFlow(null)).map { it != null }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(playerConnection?.mediaMetadata?.value != null)
            val dockOn by rememberPreference(io.github.imaxray.arc.arc.ArcPlayerDockKey, true)
            val dockWidth = if (dockOn && songKnown && currentRoute != "wrapped") io.github.imaxray.arc.arc.playerDockWidth(maxWidth, maxHeight) else 0.dp
            val docked = dockWidth > 0.dp
            val panelLeft by rememberPreference(io.github.imaxray.arc.arc.ArcPanelLeftKey, false)
            // everything but the player keeps to its own side of the window
            val browsing = Modifier.padding(start = if (panelLeft) dockWidth else 0.dp, end = if (panelLeft) 0.dp else dockWidth)
            val dockWater = remember { io.github.imaxray.arc.arc.WaterRipples(shared = true) }
            val scrollsDockWater =
                remember {
                    object : NestedScrollConnection {
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            // Home feeds the water itself
                            if (navController.currentDestination?.route != Screens.Home.route) dockWater.pushFlow(-consumed.x * 0.85f, -consumed.y * 0.72f)
                            return Offset.Zero
                        }
                    }
                }

            val playerBottomSheetState =
                rememberBottomSheetState(
                    dismissedBound = 0.dp,
                    collapsedBound = if (docked) 0.dp else bottomInset + navPadding + MiniPlayerBottomSpacing + MiniPlayerHeight,
                    expandedBound = maxHeight,
                )

            val playerReadyState =
                playerConnection?.service?.isPlayerReady?.collectAsStateWithLifecycle()
                    ?: remember { mutableStateOf(false) }
            val playerReady by playerReadyState
            val activePlayerConnection = if (playerReady) playerConnection else null

            val playerAwareWindowInsets =
                remember(
                    bottomInset,
                    shouldShowNavigationBar,
                    playerBottomSheetState.isDismissed,
                    docked,
                ) {
                    var bottom = bottomInset
                    if (shouldShowNavigationBar) {
                        bottom += NavigationBarHeight
                    }
                    if (!docked && !playerBottomSheetState.isDismissed) bottom += MiniPlayerHeight + MiniPlayerBottomSpacing
                    windowsInsets
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                        .add(WindowInsets(top = AppBarHeight, bottom = bottom))
                }
            appBarScrollBehavior(
                canScroll = {
                    !inSearchScreen &&
                        (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed)
                },
            )

            val topAppBarScrollBehavior =
                appBarScrollBehavior(
                    canScroll = {
                        !inSearchScreen &&
                            (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed)
                    },
                )

            LaunchedEffect(navBackStackEntry) {
                if (inSearchScreen) {
                    val searchQuery =
                        SearchRoutes.decodeQuery(
                            navBackStackEntry?.arguments?.getString("query").orEmpty(),
                        )
                    onQueryChange(
                        TextFieldValue(
                            searchQuery,
                            TextRange(searchQuery.length),
                        ),
                    )
                } else if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                    onQueryChange(TextFieldValue())
                }

                if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                    if (navigationItems.fastAny { it.route == previousTab }) {
                        topAppBarScrollBehavior.state.resetHeightOffset()
                    }
                }

                topAppBarScrollBehavior.state.resetHeightOffset()

                if (navBackStackEntry?.destination?.route == "equalizer" &&
                    playerBottomSheetState.isExpanded
                ) {
                    playerBottomSheetState.collapseSoft()
                }

                navController.currentBackStackEntry?.destination?.route?.let {
                    setPreviousTab(it)
                }
            }

            LaunchedEffect(activePlayerConnection) {
                val player = runCatching { activePlayerConnection?.player }.getOrNull()
                if (player?.currentMediaItem == null) {
                    if (!playerBottomSheetState.isDismissed) {
                        playerBottomSheetState.dismiss()
                    }
                    return@LaunchedEffect
                }

                if (playerBottomSheetState.isDismissed) {
                    playerBottomSheetState.collapseSoft()
                }
            }

            // a crossfade swaps in a new player, so follow it or a dismissed mini player never comes back
            val currentPlayer =
                activePlayerConnection?.service?.playerFlow?.collectAsStateWithLifecycle()?.value
            DisposableEffect(currentPlayer, playerBottomSheetState) {
                val player = currentPlayer ?: return@DisposableEffect onDispose { }
                val listener =
                    object : Player.Listener {
                        override fun onMediaItemTransition(
                            mediaItem: MediaItem?,
                            reason: Int,
                        ) {
                            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                                mediaItem != null &&
                                playerBottomSheetState.isDismissed
                            ) {
                                playerBottomSheetState.collapseSoft()
                            }
                        }
                    }
                player.addListener(listener)
                onDispose {
                    player.removeListener(listener)
                }
            }

            var shouldShowTopBar by rememberSaveable { mutableStateOf(false) }

            // The top fade follows contentOffset, so each screen keeps its own: back on a scrolled screen, the fade is back too.
            val topOffsets = remember { mutableMapOf<String, Float>() }
            var topOffsetEntry by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(navBackStackEntry?.id) {
                val state = topAppBarScrollBehavior.state
                topOffsetEntry?.let { topOffsets[it] = state.contentOffset }
                topOffsetEntry = navBackStackEntry?.id
                state.contentOffset = topOffsetEntry?.let { topOffsets[it] } ?: 0f
            }
            val setTopFade: (Float) -> Unit = remember { { topAppBarScrollBehavior.state.contentOffset = it } }

            LaunchedEffect(navBackStackEntry, listenTogetherInTopBar) {
                val currentRoute = navBackStackEntry?.destination?.route
                val isListenTogetherScreen =
                    currentRoute == Screens.ListenTogether.route ||
                        currentRoute == "listen_together_from_topbar"
                shouldShowTopBar = currentRoute in topLevelScreens &&
                    currentRoute != "settings" &&
                    !(isListenTogetherScreen && listenTogetherInTopBar)
            }

            val coroutineScope = rememberCoroutineScope()
            var sharedSong: SongItem? by remember {
                mutableStateOf(null)
            }
            val snackbarHostState = remember { SnackbarHostState() }
            val youTubeSignedOut by io.github.imaxray.arc.arc.SignedOut.youTube.collectAsStateWithLifecycle()
            val driveSignedOut by io.github.imaxray.arc.arc.SignedOut.drive.collectAsStateWithLifecycle()
            LaunchedEffect(youTubeSignedOut) {
                if (!youTubeSignedOut || !io.github.imaxray.arc.arc.SignedOut.remindNow(this@ArcApp, "youtube")) return@LaunchedEffect
                val result = snackbarHostState.showSnackbar(
                    getString(R.string.arc_signed_out_youtube),
                    getString(R.string.arc_sign_in_again),
                    withDismissAction = true,
                    duration = androidx.compose.material3.SnackbarDuration.Indefinite,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate("login")
            }
            LaunchedEffect(Unit) {
                io.github.imaxray.arc.arc.ReleaseFilter.changes.collectLatest { change ->
                    val message =
                        when (change) {
                            is io.github.imaxray.arc.arc.ReleaseFilter.Change.ArtistIgnored -> getString(R.string.arc_artist_ignored, change.entry.title)
                            is io.github.imaxray.arc.arc.ReleaseFilter.Change.ReleaseHidden -> getString(R.string.arc_release_hidden, change.entry.title)
                        }
                    val result = snackbarHostState.showSnackbar(message, getString(R.string.arc_triage_undo), duration = androidx.compose.material3.SnackbarDuration.Long)
                    if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) io.github.imaxray.arc.arc.ReleaseFilter.undo(this@ArcApp, change)
                }
            }
            LaunchedEffect(driveSignedOut) {
                if (!driveSignedOut || !io.github.imaxray.arc.arc.SignedOut.remindNow(this@ArcApp, "drive")) return@LaunchedEffect
                val result = snackbarHostState.showSnackbar(
                    getString(R.string.arc_signed_out_drive),
                    getString(R.string.arc_sign_in_again),
                    withDismissAction = true,
                    duration = androidx.compose.material3.SnackbarDuration.Indefinite,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate("settings/drive")
            }
            io.github.imaxray.arc.arc.FirstLookChoice()
            LaunchedEffect(Unit) {
                if (!io.github.imaxray.arc.arc.DriveMusic.signInDueSoon(this@ArcApp) || !io.github.imaxray.arc.arc.SignedOut.remindNow(this@ArcApp, "driveDueSoon")) return@LaunchedEffect
                val result = snackbarHostState.showSnackbar(
                    getString(R.string.arc_drive_due_soon),
                    getString(R.string.arc_sign_in_again),
                    withDismissAction = true,
                    duration = androidx.compose.material3.SnackbarDuration.Indefinite,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate("settings/drive")
            }

            LaunchedEffect(Unit) {
                if (pendingIntent != null) {
                    handleRecognitionIntent(pendingIntent!!, navController)
                    handleDeepLinkIntent(pendingIntent!!, navController)
                    pendingIntent = null
                } else {
                    handleRecognitionIntent(intent, navController)
                    handleDeepLinkIntent(intent, navController)
                }
            }

            DisposableEffect(Unit) {
                val listener =
                    Consumer<Intent> { intent ->
                        handleRecognitionIntent(intent, navController)
                        handleDeepLinkIntent(intent, navController)
                    }

                addOnNewIntentListener(listener)
                onDispose { removeOnNewIntentListener(listener) }
            }

            var showAccountDialog by remember { mutableStateOf(false) }

            val pauseListenHistory by rememberPreference(PauseListenHistoryKey, defaultValue = false)
            val eventCount by remember(database) { database.eventCount() }.collectAsStateWithLifecycle(initialValue = 0)
            val showHistoryButton =
                remember(pauseListenHistory, eventCount) {
                    !(pauseListenHistory && eventCount == 0)
                }

            val artistNameAliases by ArtistNameAliases.aliases.collectAsStateWithLifecycle()

            CompositionLocalProvider(
                LocalDatabase provides database,
                LocalNavController provides navController,
                LocalContentColor provides if (pureBlack) Color.White else contentColorFor(MaterialTheme.colorScheme.surface),
                LocalPlayerConnection provides playerConnection,
                LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                io.github.imaxray.arc.arc.LocalTopFade provides setTopFade,
                LocalDownloadUtil provides downloadUtil,
                LocalShimmerTheme provides ShimmerTheme,
                LocalSyncUtils provides syncUtils,
                LocalListenTogetherManager provides listenTogetherManager,
                LocalChangelogState provides showChangelog,
                io.github.imaxray.arc.arc.LocalPanelLeft provides (panelLeft != docked),
                io.github.imaxray.arc.arc.LocalDockWater provides dockWater.takeIf { docked },
                LocalArtistNameAliases provides artistNameAliases,
            ) {
                if (showChangelog.value) {
                    ChangelogScreen(onDismiss = { showChangelog.value = false })
                }

                Scaffold(
                    topBar = {
                        AnimatedVisibility(
                            visible = shouldShowTopBar,
                            modifier = browsing,
                            enter = fadeIn(animationSpec = tween(durationMillis = 300)),
                            exit = fadeOut(animationSpec = tween(durationMillis = 200)),
                        ) {
                            // The route has already changed while this fades out, so it can't depend on the route or the old solid bar flashes in.
                            val topGround = MaterialTheme.colorScheme.background
                            // Lists scroll on under the floating icons; a fade behind them keeps rows from showing through.
                            // It comes in with scrolling, so Home's water still shows behind the icons at rest.
                            val topBarState = topAppBarScrollBehavior.state
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        val shown = (-topBarState.contentOffset / 48.dp.toPx()).coerceIn(0f, 1f)
                                        if (shown == 0f) return@drawBehind
                                        val fadeEnd = size.height + 20.dp.toPx()
                                        drawRect(
                                            alpha = shown,
                                            brush =
                                            Brush.verticalGradient(
                                                0f to topGround,
                                                (size.height - 12.dp.toPx()) / fadeEnd to topGround,
                                                1f to topGround.copy(alpha = 0f),
                                                endY = fadeEnd,
                                            ),
                                            size = androidx.compose.ui.geometry.Size(size.width, fadeEnd),
                                        )
                                    },
                            ) {
                            CapsuleRow(
                                buttons =
                                    buildList {
                                        if (showHistoryButton) {
                                            add(CapsuleButton(R.drawable.history, { navController.navigate("history") }))
                                        }
                                        add(CapsuleButton(R.drawable.stats, { navController.navigate("stats") }))
                                        if (listenTogetherInTopBar) {
                                            add(CapsuleButton(R.drawable.group_outlined, { navController.navigate("listen_together_from_topbar") }))
                                        }
                                        add(
                                            CapsuleButton(
                                                onClick = { showAccountDialog = true },
                                                content = {
                                                    BadgedBox(badge = {
                                                        if (latestVersionName != BuildConfig.BASE_VERSION_NAME) Badge()
                                                    }) {
                                                        if (accountImageUrl != null) {
                                                            AsyncImage(
                                                                model = accountImageUrl,
                                                                contentDescription = stringResource(R.string.account),
                                                                modifier = Modifier.size(24.dp).clip(CircleShape),
                                                            )
                                                        } else {
                                                            Icon(
                                                                painter = painterResource(R.drawable.account),
                                                                contentDescription = stringResource(R.string.account),
                                                                modifier = Modifier.size(24.dp),
                                                            )
                                                        }
                                                    }
                                                },
                                            ),
                                        )
                                    },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                                        .padding(top = TopBarTopPadding, end = TopBarEndPadding)
                                        .wrapContentWidth(Alignment.End),
                            )
                            }
                        }
                    },
                    bottomBar = {
                        val currentBackStackEntry = navController.currentBackStackEntry // reads reactively outside remember

                        var currentTab by remember { mutableStateOf(navigationItems.firstOrNull()?.route) }
                        LaunchedEffect(currentRoute) {
                            navigationItems.firstOrNull { isRouteSelected(currentRoute, it.route, navigationItems) }?.let { currentTab = it.route }
                        }
                        val onNavItemClick: (Screens, Boolean) -> Unit =
                            remember(
                                navController,
                                coroutineScope,
                                topAppBarScrollBehavior,
                                playerBottomSheetState,
                                currentBackStackEntry,
                                currentTab,
                            ) {
                                { screen: Screens, isSelected: Boolean ->
                                    if (playerBottomSheetState.isExpanded) {
                                        playerBottomSheetState.collapseSoft()
                                    }
                                    if (isSelected) {
                                        val targetEntry =
                                            try {
                                                val route = navController.currentBackStackEntry?.destination?.route
                                                if (route == SearchRoutes.ROUTE || route == "search_input") {
                                                    navController.getBackStackEntry("search_input")
                                                } else {
                                                    navController.currentBackStackEntry
                                                }
                                            } catch (e: Exception) {
                                                null
                                            }

                                        if (screen == Screens.Search) {
                                            val current = targetEntry?.savedStateHandle?.get<Int>("scrollToTopCount") ?: 0
                                            targetEntry?.savedStateHandle?.set("scrollToTopCount", current + 1)
                                        } else {
                                            targetEntry?.savedStateHandle?.set("scrollToTop", true)
                                        }

                                        coroutineScope.launch {
                                            topAppBarScrollBehavior.state.resetHeightOffset()
                                        }
                                    } else if (screen.route == currentTab && navController.popBackStack(screen.route, inclusive = false)) {
                                        coroutineScope.launch { topAppBarScrollBehavior.state.resetHeightOffset() }
                                    } else {
                                        // a tab button lands on that tab's own screen, not on whatever page was last open in it
                                        navController.navigate(screen.route) {
                                            popUpTo(navController.graph.startDestinationId)
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }

                        val onSearchLongClick: () -> Unit =
                            remember(navController) {
                                {
                                    navController.navigate("recognition") {
                                        launchSingleTop = true
                                    }
                                }
                            }

                        // Pre-calculate values for graphicsLayer to avoid reading state during composition

                        if (currentRoute != "wrapped") {
                            Box {
                                val navGround = MaterialTheme.colorScheme.background
                                // The mini player floats on the same solid band as the nav: solid from its top edge down, fading out above it.
                                val miniOnBand = !docked && activePlayerConnection != null && !playerBottomSheetState.isDismissed
                                if (shouldShowNavigationBar) {
                                    // Lists scroll on under the floating nav; the page fades in behind it so rows never sit under its icons.
                                    val bandFade = 24.dp
                                    val bandHeight =
                                        if (miniOnBand) bottomInset + navPadding + MiniPlayerBottomSpacing + MiniPlayerHeight + bandFade
                                        else CapsuleNavHeight + bottomInset + 28.dp
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .then(browsing)
                                            .fillMaxWidth()
                                            .height(bandHeight)
                                            .graphicsLayer { alpha = 1f - playerBottomSheetState.progress.coerceIn(0f, 1f) }
                                            .background(
                                                if (miniOnBand) {
                                                    Brush.verticalGradient(0f to navGround.copy(alpha = 0f), bandFade / bandHeight to navGround, 1f to navGround)
                                                } else {
                                                    Brush.verticalGradient(
                                                        0f to navGround.copy(alpha = 0f),
                                                        22.dp / bandHeight to navGround.copy(alpha = 0.3f),
                                                        34.dp / bandHeight to navGround,
                                                        1f to navGround,
                                                    )
                                                },
                                            ),
                                    )
                                }
                                if (activePlayerConnection != null) {
                                    BottomSheetPlayer(
                                        state = playerBottomSheetState,
                                        navController = navController,
                                        pureBlack = pureBlack,
                                        dockWidth = dockWidth,
                                    )
                                }

                                if (shouldShowNavigationBar) {
                                    CapsuleNavBar(
                                        items = navigationItems,
                                        currentRoute = currentRoute,
                                        onItemClick = onNavItemClick,
                                        onSearchLongClick = onSearchLongClick,
                                        beside = docked,
                                        modifier =
                                            Modifier
                                                .align(Alignment.BottomCenter)
                                                .then(browsing)
                                                .padding(start = 8.dp, end = 8.dp, bottom = bottomInset + 8.dp)
                                                .graphicsLayer {
                                                    val progress = playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                    // past the screen's bottom edge, or a strip of its tap-to-switch-sides zone stays over the open player
                                                    translationY = (size.height + (bottomInset + 8.dp).toPx() + 60f) * progress
                                                    alpha = 1f - progress
                                                }
                                                // After the slide, so it leaves with the bar; before it, it would sit over the open player's buttons.
                                                .then(if (playerBottomSheetState.isCollapsed) Modifier.swipeUpOpens(playerBottomSheetState) else Modifier),
                                    )
                                } else if (!docked && activePlayerConnection != null && bottomInset > 0.dp) {
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(bottomInset + MiniPlayerBottomSpacing + 16.dp)
                                            .graphicsLayer { alpha = 1f - playerBottomSheetState.progress.coerceIn(0f, 1f) }
                                            .background(
                                                Brush.verticalGradient(
                                                    0f to navGround.copy(alpha = 0f),
                                                    0.5f to navGround,
                                                    1f to navGround,
                                                ),
                                            ),
                                    )
                                }
                            }
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
                ) {
                    val window = LocalConfiguration.current
                    val pageWidth = (maxWidth - dockWidth).value.toInt()
                    val page = remember(window, pageWidth, docked) { if (docked) Configuration(window).apply { screenWidthDp = pageWidth } else window }
                    CompositionLocalProvider(LocalConfiguration provides page) {
                    Box(browsing.fillMaxSize().then(if (docked) Modifier.nestedScroll(scrollsDockWater).breakUpAtDock(dockWater, panelLeft, 20.dp, MaterialTheme.colorScheme.background) else Modifier)) {
                        NavHost(
                                navController = navController,
                                startDestination =
                                    when (tabOpenedFromShortcut ?: defaultOpenTab) {
                                        NavigationTab.HOME -> Screens.Home
                                        NavigationTab.SEARCH -> Screens.Search
                                        NavigationTab.LIBRARY -> Screens.Library
                                    }.route,
                                enterTransition = { screenMotion.enter(initialState.destination.route, targetState.destination.route, back = false) },
                                exitTransition = { screenMotion.exit(initialState.destination.route, targetState.destination.route, back = false) },
                                popEnterTransition = { screenMotion.enter(initialState.destination.route, targetState.destination.route, back = true) },
                                popExitTransition = { screenMotion.exit(initialState.destination.route, targetState.destination.route, back = true) },
                                modifier = Modifier.nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
                            ) {
                                navigationBuilder(
                                    navController = navController,
                                    scrollBehavior = topAppBarScrollBehavior,
                                    latestVersionName = latestVersionName,
                                    activity = this@ArcApp,
                                    snackbarHostState = snackbarHostState,
                                )
                            }
                    }
                    }
                }

                // Rendered outside Scaffold so the full-screen BottomSheetPlayer in bottomBar does not push snackbars off-screen.
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .then(browsing)
                            .windowInsetsPadding(
                                playerAwareWindowInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            ).padding(bottom = 8.dp),
                )

                BottomSheetMenu(
                    state = LocalMenuState.current,
                )

                BottomSheetPage(
                    state = LocalBottomSheetPageState.current,
                )

                io.github.imaxray.arc.arc.snippet.SnippetRecordingBar(Modifier.align(Alignment.TopCenter))
                io.github.imaxray.arc.arc.snippet.SnippetEditorHost()
                io.github.imaxray.arc.arc.SpotifyImportHost()

                if (showAccountDialog) {
                    AccountSettingsDialog(
                        onDismiss = {
                            showAccountDialog = false
                            homeViewModel.refresh()
                        },
                        latestVersionName = latestVersionName,
                    )
                }

                sharedSong?.let { song ->
                    playerConnection?.let {
                        Dialog(
                            onDismissRequest = { sharedSong = null },
                            properties = DialogProperties(usePlatformDefaultWidth = false),
                        ) {
                            Surface(
                                modifier = Modifier.padding(24.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = AlertDialogDefaults.containerColor,
                                tonalElevation = AlertDialogDefaults.TonalElevation,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    YouTubeSongMenu(
                                        song = song,
                                        onDismiss = { sharedSong = null },
                                    )
                                }
                            }
                        }
                    }
                }

                if (!showChangelog.value) {
                    availableUpdate?.let { update ->
                        val dismissUpdate: () -> Unit = {
                            availableUpdate = null
                            lifecycleScope.launch {
                                safeDataStoreEdit {
                                    it[update.dismissalKey] = update.release.tagName
                                }
                            }
                        }
                        val updateState by io.github.imaxray.arc.arc.AppUpdate.state.collectAsStateWithLifecycle()
                        AlertDialog(
                            // Only "Later" remembers the dismissal; tapping outside just hides it until the next check.
                            onDismissRequest = { availableUpdate = null },
                            title = { Text(stringResource(R.string.update_available_title)) },
                            text = {
                                Column(
                                    modifier =
                                        Modifier
                                            .heightIn(max = 480.dp)
                                            .verticalScroll(rememberScrollState()),
                                ) {
                                    Text(
                                        text =
                                            stringResource(R.string.update_available_message, displayVersion(update.release.versionName)),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.changelog),
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                                    )
                                    io.github.imaxray.arc.arc.AppUpdateProgress(Modifier.padding(bottom = 12.dp))
                                    io.github.imaxray.arc.arc.MarkdownText(
                                        update.release.description.ifBlank { stringResource(R.string.changelog_empty) },
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = updateState !is io.github.imaxray.arc.arc.AppUpdate.State.Downloading &&
                                        updateState !is io.github.imaxray.arc.arc.AppUpdate.State.Installing,
                                    onClick = { io.github.imaxray.arc.arc.AppUpdate.start(this@ArcApp, update.downloadUrl) },
                                ) {
                                    Text(
                                        stringResource(
                                            when {
                                                updateState is io.github.imaxray.arc.arc.AppUpdate.State.Failed -> R.string.try_again
                                                else -> R.string.update_action
                                            },
                                        ),
                                    )
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = dismissUpdate) {
                                    Text(stringResource(R.string.kmp_upgrade_later))
                                }
                            },
                        )
                    }
                }
            }
        }
        }
    }
}
