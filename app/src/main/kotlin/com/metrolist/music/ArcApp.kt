/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music

import com.metrolist.music.arc.displayVersion
import com.metrolist.music.arc.swipeUpOpens
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import com.metrolist.innertube.models.SongItem
import com.metrolist.music.constants.AppBarHeight
import com.metrolist.music.constants.CheckForUpdatesKey
import com.metrolist.music.constants.DarkModeKey
import com.metrolist.music.constants.DefaultOpenTabKey
import com.metrolist.music.constants.DensityScaleKey
import com.metrolist.music.constants.DynamicThemeKey
import com.metrolist.music.constants.EnableHighRefreshRateKey
import com.metrolist.music.constants.LastSeenVersionKey
import com.metrolist.music.constants.ListenTogetherInTopBarKey
import com.metrolist.music.constants.MiniPlayerBottomSpacing
import com.metrolist.music.arc.CapsuleButton
import com.metrolist.music.arc.CapsuleNavBar
import com.metrolist.music.arc.earnSearchHoldHint
import com.metrolist.music.arc.CapsuleNavHeight
import com.metrolist.music.arc.CapsuleRow
import com.metrolist.music.arc.TopBarEndPadding
import com.metrolist.music.arc.TopBarTopPadding
import com.metrolist.music.constants.MiniPlayerHeight
import com.metrolist.music.constants.NavigationBarHeight
import com.metrolist.music.constants.PauseListenHistoryKey
import com.metrolist.music.constants.PauseSearchHistoryKey
import com.metrolist.music.constants.PureBlackKey
import com.metrolist.music.constants.SelectedThemeColorKey
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.SearchHistory
import com.metrolist.music.playback.DownloadUtil
import com.metrolist.music.playback.PlayerConnection
import com.metrolist.music.ui.component.AccountSettingsDialog
import com.metrolist.music.ui.component.isRouteSelected
import com.metrolist.music.ui.component.BottomSheetMenu
import com.metrolist.music.ui.component.BottomSheetPage
import com.metrolist.music.ui.component.LocalBottomSheetPageState
import com.metrolist.music.ui.component.LocalMenuState
import com.metrolist.music.ui.component.rememberBottomSheetState
import com.metrolist.music.ui.component.shimmer.ShimmerTheme
import com.metrolist.music.ui.menu.YouTubeSongMenu
import com.metrolist.music.ui.player.BottomSheetPlayer
import com.metrolist.music.ui.screens.Screens
import com.metrolist.music.ui.screens.navigationBuilder
import com.metrolist.music.ui.screens.settings.ChangelogScreen
import com.metrolist.music.ui.screens.settings.DarkMode
import com.metrolist.music.ui.screens.settings.NavigationTab
import com.metrolist.music.ui.theme.DefaultThemeColor
import com.metrolist.music.ui.theme.MetrolistTheme
import com.metrolist.music.ui.utils.appBarScrollBehavior
import com.metrolist.music.ui.utils.resetHeightOffset
import com.metrolist.music.utils.SearchRoutes
import com.metrolist.music.utils.SyncUtils
import com.metrolist.music.utils.ArtistNameAliases
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.safeDataStoreEdit
import com.metrolist.music.utils.get
import com.metrolist.music.utils.rememberEnumPreference
import com.metrolist.music.utils.rememberPreference
import com.metrolist.music.viewmodels.HomeViewModel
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

    val visualsStill = com.metrolist.music.arc.rememberVisualsStill()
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

        CompositionLocalProvider(LocalDensity provides scaledDensity) {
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
                    com.metrolist.music.arc.Usage.onScreen(controller.currentBackStackEntry?.id, destination.route, args)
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
            val routeIndexMap = remember(navigationItems) {
                navigationItems.mapIndexed { i, s -> s.route to i }.toMap()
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

            val playerBottomSheetState =
                rememberBottomSheetState(
                    dismissedBound = 0.dp,
                    collapsedBound =
                        bottomInset +
                            navPadding +
                            MiniPlayerBottomSpacing +
                            MiniPlayerHeight,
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
                ) {
                    var bottom = bottomInset
                    if (shouldShowNavigationBar) {
                        bottom += NavigationBarHeight
                    }
                    if (!playerBottomSheetState.isDismissed) bottom += MiniPlayerHeight + MiniPlayerBottomSpacing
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
            val youTubeSignedOut by com.metrolist.music.arc.SignedOut.youTube.collectAsStateWithLifecycle()
            val driveSignedOut by com.metrolist.music.arc.SignedOut.drive.collectAsStateWithLifecycle()
            LaunchedEffect(youTubeSignedOut) {
                if (!youTubeSignedOut) return@LaunchedEffect
                val result = snackbarHostState.showSnackbar(
                    getString(R.string.arc_signed_out_youtube),
                    getString(R.string.arc_sign_in_again),
                    withDismissAction = true,
                    duration = androidx.compose.material3.SnackbarDuration.Indefinite,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate("login")
            }
            LaunchedEffect(Unit) {
                com.metrolist.music.arc.ReleaseFilter.changes.collectLatest { change ->
                    val message =
                        when (change) {
                            is com.metrolist.music.arc.ReleaseFilter.Change.ArtistIgnored -> getString(R.string.arc_artist_ignored, change.entry.title)
                            is com.metrolist.music.arc.ReleaseFilter.Change.ReleaseHidden -> getString(R.string.arc_release_hidden, change.entry.title)
                        }
                    val result = snackbarHostState.showSnackbar(message, getString(R.string.arc_triage_undo), duration = androidx.compose.material3.SnackbarDuration.Long)
                    if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) com.metrolist.music.arc.ReleaseFilter.undo(this@ArcApp, change)
                }
            }
            LaunchedEffect(driveSignedOut) {
                if (!driveSignedOut) return@LaunchedEffect
                val result = snackbarHostState.showSnackbar(
                    getString(R.string.arc_signed_out_drive),
                    getString(R.string.arc_sign_in_again),
                    withDismissAction = true,
                    duration = androidx.compose.material3.SnackbarDuration.Indefinite,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate("settings/drive")
            }
            com.metrolist.music.arc.FirstLookChoice()
            LaunchedEffect(Unit) {
                if (!com.metrolist.music.arc.DriveMusic.signInDueSoon(this@ArcApp)) return@LaunchedEffect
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
                LocalDownloadUtil provides downloadUtil,
                LocalShimmerTheme provides ShimmerTheme,
                LocalSyncUtils provides syncUtils,
                LocalListenTogetherManager provides listenTogetherManager,
                LocalChangelogState provides showChangelog,
                LocalArtistNameAliases provides artistNameAliases,
            ) {
                if (showChangelog.value) {
                    ChangelogScreen(onDismiss = { showChangelog.value = false })
                }

                Scaffold(
                    topBar = {
                        AnimatedVisibility(
                            visible = shouldShowTopBar,
                            enter = fadeIn(animationSpec = tween(durationMillis = 300)),
                            exit = fadeOut(animationSpec = tween(durationMillis = 200)),
                        ) {
                            // The route has already changed while this fades out, so it can't depend on the route or the old solid bar flashes in.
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
                                if (activePlayerConnection != null) {
                                    BottomSheetPlayer(
                                        state = playerBottomSheetState,
                                        navController = navController,
                                        pureBlack = pureBlack,
                                    )
                                }

                                val navGround = MaterialTheme.colorScheme.background
                                if (shouldShowNavigationBar) {
                                    // Lists scroll on under the floating nav; the page fades in behind it so rows never sit under its icons.
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(CapsuleNavHeight + bottomInset + 28.dp)
                                            .graphicsLayer { alpha = 1f - playerBottomSheetState.progress.coerceIn(0f, 1f) }
                                            .background(
                                                // Light where Home's line runs above the icons, solid from the icons down.
                                                (CapsuleNavHeight + bottomInset + 28.dp).let { height ->
                                                    Brush.verticalGradient(
                                                        0f to navGround.copy(alpha = 0f),
                                                        22.dp / height to navGround.copy(alpha = 0.3f),
                                                        34.dp / height to navGround,
                                                        1f to navGround,
                                                    )
                                                },
                                            ),
                                    )
                                    CapsuleNavBar(
                                        items = navigationItems,
                                        currentRoute = currentRoute,
                                        onItemClick = onNavItemClick,
                                        onSearchLongClick = onSearchLongClick,
                                        modifier =
                                            Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(start = 8.dp, end = 8.dp, bottom = bottomInset + 8.dp)
                                                .graphicsLayer {
                                                    val progress = playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                    translationY = (size.height + 60f) * progress
                                                    alpha = 1f - progress
                                                }
                                                // After the slide, so it leaves with the bar; before it, it would sit over the open player's buttons.
                                                .then(if (playerBottomSheetState.isCollapsed) Modifier.swipeUpOpens(playerBottomSheetState) else Modifier),
                                    )
                                } else if (activePlayerConnection != null && bottomInset > 0.dp) {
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
                    Box(Modifier.fillMaxSize()) {
                        NavHost(
                                navController = navController,
                                startDestination =
                                    when (tabOpenedFromShortcut ?: defaultOpenTab) {
                                        NavigationTab.HOME -> Screens.Home
                                        NavigationTab.SEARCH -> Screens.Search
                                        NavigationTab.LIBRARY -> Screens.Library
                                    }.route,
                                enterTransition = {
                                    val currentRouteIndex = routeIndexMap[targetState.destination.route] ?: -1
                                    val previousRouteIndex = routeIndexMap[initialState.destination.route] ?: -1

                                    if (currentRouteIndex == -1 || currentRouteIndex > previousRouteIndex) {
                                        slideInHorizontally { it / 8 } + fadeIn(tween(200))
                                    } else {
                                        slideInHorizontally { -it / 8 } + fadeIn(tween(200))
                                    }
                                },
                                exitTransition = {
                                    val currentRouteIndex = routeIndexMap[initialState.destination.route] ?: -1
                                    val targetRouteIndex = routeIndexMap[targetState.destination.route] ?: -1

                                    if (targetRouteIndex == -1 || targetRouteIndex > currentRouteIndex) {
                                        slideOutHorizontally { -it / 8 } + fadeOut(tween(200))
                                    } else {
                                        slideOutHorizontally { it / 8 } + fadeOut(tween(200))
                                    }
                                },
                                popEnterTransition = {
                                    val currentRouteIndex = routeIndexMap[targetState.destination.route] ?: -1
                                    val previousRouteIndex = routeIndexMap[initialState.destination.route] ?: -1

                                    if (previousRouteIndex != -1 && previousRouteIndex < currentRouteIndex) {
                                        slideInHorizontally { it / 8 } + fadeIn(tween(200))
                                    } else {
                                        slideInHorizontally { -it / 8 } + fadeIn(tween(200))
                                    }
                                },
                                popExitTransition = {
                                    val currentRouteIndex = routeIndexMap[initialState.destination.route] ?: -1
                                    val targetRouteIndex = routeIndexMap[targetState.destination.route] ?: -1

                                    if (currentRouteIndex != -1 && currentRouteIndex < targetRouteIndex) {
                                        slideOutHorizontally { -it / 8 } + fadeOut(tween(200))
                                    } else {
                                        slideOutHorizontally { it / 8 } + fadeOut(tween(200))
                                    }
                                },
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

                // Rendered outside Scaffold so the full-screen BottomSheetPlayer in bottomBar does not push snackbars off-screen.
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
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

                com.metrolist.music.arc.snippet.SnippetRecordingBar(Modifier.align(Alignment.TopCenter))
                com.metrolist.music.arc.snippet.SnippetEditorHost()
                com.metrolist.music.arc.SpotifyImportHost()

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
                        val updateState by com.metrolist.music.arc.AppUpdate.state.collectAsStateWithLifecycle()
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
                                    com.metrolist.music.arc.AppUpdateProgress(Modifier.padding(bottom = 12.dp))
                                    com.metrolist.music.arc.MarkdownText(
                                        update.release.description.ifBlank { stringResource(R.string.changelog_empty) },
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = updateState !is com.metrolist.music.arc.AppUpdate.State.Downloading &&
                                        updateState !is com.metrolist.music.arc.AppUpdate.State.Installing,
                                    onClick = { com.metrolist.music.arc.AppUpdate.start(this@ArcApp, update.downloadUrl) },
                                ) {
                                    Text(
                                        stringResource(
                                            when {
                                                updateState is com.metrolist.music.arc.AppUpdate.State.Failed -> R.string.try_again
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
