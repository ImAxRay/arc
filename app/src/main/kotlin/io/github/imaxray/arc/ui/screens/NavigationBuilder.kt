/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import io.github.imaxray.arc.arc.pageColumns
import io.github.imaxray.arc.arc.LocalPageColumns
import android.app.Activity
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable as fullWidthComposable
import androidx.navigation.compose.dialog
import androidx.navigation.navArgument
import io.github.imaxray.arc.constants.DarkModeKey
import io.github.imaxray.arc.constants.PureBlackKey
import io.github.imaxray.arc.ui.screens.artist.ArtistAlbumsScreen
import io.github.imaxray.arc.ui.screens.artist.ArtistItemsScreen
import io.github.imaxray.arc.ui.screens.artist.ArtistScreen
import io.github.imaxray.arc.ui.screens.artist.ArtistSongsScreen
import io.github.imaxray.arc.ui.screens.equalizer.EqScreen
import io.github.imaxray.arc.ui.screens.equalizer.wizard.WizardScreen
import io.github.imaxray.arc.ui.screens.library.LibraryScreen
import io.github.imaxray.arc.ui.screens.playlist.AutoPlaylistScreen
import io.github.imaxray.arc.ui.screens.playlist.CachePlaylistScreen
import io.github.imaxray.arc.ui.screens.playlist.LocalPlaylistScreen
import io.github.imaxray.arc.ui.screens.playlist.OnlinePlaylistScreen
import io.github.imaxray.arc.ui.screens.playlist.TopPlaylistScreen
import io.github.imaxray.arc.ui.screens.podcast.OnlinePodcastScreen
import io.github.imaxray.arc.ui.screens.recognition.RecognitionHistoryScreen
import io.github.imaxray.arc.ui.screens.recognition.RecognitionScreen
import io.github.imaxray.arc.ui.screens.search.OnlineSearchResult
import io.github.imaxray.arc.ui.screens.search.SearchScreen
import io.github.imaxray.arc.ui.screens.settings.AiSettings
import io.github.imaxray.arc.ui.screens.settings.AndroidAutoSettings
import io.github.imaxray.arc.ui.screens.settings.AppearanceSettings
import io.github.imaxray.arc.ui.screens.settings.BackupAndRestore
import io.github.imaxray.arc.ui.screens.settings.ContentSettings
import io.github.imaxray.arc.ui.screens.settings.DarkMode
import io.github.imaxray.arc.ui.screens.settings.PlayerSettings
import io.github.imaxray.arc.ui.screens.settings.PrivacySettings
import io.github.imaxray.arc.ui.screens.settings.RomanizationSettings
import io.github.imaxray.arc.ui.screens.settings.SettingsScreen
import io.github.imaxray.arc.ui.screens.settings.StorageSettings
import io.github.imaxray.arc.ui.screens.settings.ThemeScreen
import io.github.imaxray.arc.ui.screens.settings.UpdaterScreen
import io.github.imaxray.arc.ui.screens.settings.integrations.DiscordSettings
import io.github.imaxray.arc.ui.screens.settings.integrations.IntegrationScreen
import io.github.imaxray.arc.ui.screens.settings.integrations.LastFMSettings
import io.github.imaxray.arc.ui.screens.settings.integrations.ListenTogetherSettings

import io.github.imaxray.arc.ui.screens.wrapped.WrappedScreen
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference

/** Past this a row's title and its buttons drift too far apart to read as one, so pages of settings stay a centred column. */
internal val MaxListWidth = 640.dp

private val FullWidthRoutes = setOf("recognition?autoStart={autoStart}", "wrapped", "login")

/** Music fills a wide page instead, in columns. */
private fun isMusic(route: String) =
    route in setOf(Screens.Home.route, Screens.Search.route, Screens.Library.route, "history", "stats", "mood_and_genres", "account", "release_radar", io.github.imaxray.arc.utils.SearchRoutes.ROUTE) ||
        listOf("browse/", "youtube_browse/", "album/", "artist/", "online_playlist/", "online_podcast/", "local_playlist/", "auto_playlist/", "cache_playlist/", "top_playlist/").any(route::startsWith)

private fun NavGraphBuilder.composable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = fullWidthComposable(route, arguments) { entry ->
    if (route in FullWidthRoutes) {
        content(entry)
    } else if (isMusic(route)) {
        CompositionLocalProvider(LocalPageColumns provides pageColumns(LocalConfiguration.current.screenWidthDp.dp)) { content(entry) }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = MaxListWidth).fillMaxSize()) { content(entry) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun NavGraphBuilder.navigationBuilder(
    navController: NavHostController,
    scrollBehavior: TopAppBarScrollBehavior,
    latestVersionName: String,
    activity: Activity,
    snackbarHostState: SnackbarHostState,
) {
    composable(Screens.Home.route) {
        HomeScreen(snackbarHostState = snackbarHostState)
    }

    composable(Screens.Search.route) { backStackEntry ->
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
        val isSystemInDarkTheme = isSystemInDarkTheme()
        val useDarkTheme =
            remember(darkTheme, isSystemInDarkTheme) {
                if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
            }
        val pureBlack =
            remember(pureBlackEnabled, useDarkTheme) {
                pureBlackEnabled && useDarkTheme
            }
        SearchScreen(
            pureBlack = pureBlack,
            savedStateHandle = backStackEntry.savedStateHandle
        )
    }

    composable(Screens.Library.route) {
        LibraryScreen()
    }

    composable(Screens.ListenTogether.route) {
        ListenTogetherScreen(navController, showTopBar = false)
    }

    composable(
        route = "listen_together_from_topbar",
    ) {
        ListenTogetherScreen(navController, showTopBar = true)
    }

    composable("history") {
        HistoryScreen(navController)
    }

    composable("stats") {
        StatsScreen(navController)
    }

    composable("mood_and_genres") {
        MoodAndGenresScreen(navController)
    }

    composable("account") {
        AccountScreen(navController)
    }

    composable("release_radar") {
        io.github.imaxray.arc.arc.ReleaseRadarScreen(navController)
    }

    composable(
        route = "browse/{browseId}",
        arguments =
            listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                },
            ),
    ) {
        BrowseScreen(
            navController,
            it.arguments?.getString("browseId"),
        )
    }

    composable(
        route = io.github.imaxray.arc.utils.SearchRoutes.ROUTE,
        arguments =
            listOf(
                navArgument("query") {
                    type = NavType.StringType
                },
                navArgument("filter") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
    ) { backStackEntry ->
        OnlineSearchResult(
            savedStateHandle = backStackEntry.savedStateHandle
        )

    }

    composable(
        route = "album/{albumId}",
        arguments =
            listOf(
                navArgument("albumId") {
                    type = NavType.StringType
                },
            ),
    ) {
        AlbumScreen(navController)
    }

    composable(
        route = "artist/{artistId}?isPodcastChannel={isPodcastChannel}",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
                navArgument("isPodcastChannel") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
    ) {
        ArtistScreen(navController)
    }

    composable(
        route = "artist/{artistId}/songs",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        ArtistSongsScreen(navController)
    }

    composable(
        route = "artist/{artistId}/albums",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        ArtistAlbumsScreen(navController, scrollBehavior)
    }

    composable(
        route = "artist/{artistId}/items?browseId={browseId}?params={params}",
        arguments =
            listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                },
            ),
    ) {
        ArtistItemsScreen(navController)
    }

    composable(
        route = "online_playlist/{playlistId}",
        arguments =
            listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        OnlinePlaylistScreen(navController)
    }

    composable(
        route = "online_podcast/{podcastId}",
        arguments =
            listOf(
                navArgument("podcastId") {
                    type = NavType.StringType
                },
            ),
    ) {
        OnlinePodcastScreen(navController, scrollBehavior)
    }

    composable(
        route = "local_playlist/{playlistId}",
        arguments =
            listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                },
            ),
    ) {
        LocalPlaylistScreen(navController)
    }

    composable(
        route = "auto_playlist/{playlist}",
        arguments =
            listOf(
                navArgument("playlist") {
                    type = NavType.StringType
                },
            ),
    ) {
        AutoPlaylistScreen(navController)
    }

    composable(
        route = "cache_playlist/{playlist}",
        arguments =
            listOf(
                navArgument("playlist") {
                    type = NavType.StringType
                },
            ),
    ) {
        CachePlaylistScreen(navController)
    }

    composable(
        route = "top_playlist/{top}",
        arguments =
            listOf(
                navArgument("top") {
                    type = NavType.StringType
                },
            ),
    ) {
        TopPlaylistScreen(navController)
    }

    composable(
        route = "youtube_browse/{browseId}?params={params}",
        arguments =
            listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                },
            ),
    ) {
        YouTubeBrowseScreen(navController)
    }

    composable("settings") {
        io.github.imaxray.arc.arc.WithScrollSections {
            SettingsScreen(navController, latestVersionName)
        }
    }

    composable("settings/appearance") {
        io.github.imaxray.arc.arc.WithScrollSections {
            AppearanceSettings(navController, snackbarHostState)
        }
    }

    composable("settings/appearance/theme") {
        io.github.imaxray.arc.arc.WithScrollSections {
            ThemeScreen(navController)
        }
    }

    composable("settings/content/romanization") {
        io.github.imaxray.arc.arc.WithScrollSections {
            RomanizationSettings(navController)
        }
    }

    composable("settings/ai") {
        io.github.imaxray.arc.arc.WithScrollSections {
            AiSettings(navController)
        }
    }

    composable("arc/new_songs?start={start}") { entry ->
        io.github.imaxray.arc.arc.NewSongsScreen(entry.arguments?.getString("start"))
    }

    composable("arc/addon_list?base={base}&missed={missed}") { entry ->
        io.github.imaxray.arc.arc.AddonListScreen(
            navController,
            base = entry.arguments?.getString("base").orEmpty(),
            startMissed = entry.arguments?.getString("missed") == "true",
        )
    }

    composable("arc/triage") {
        io.github.imaxray.arc.arc.SongTriageScreen(navController)
    }

    composable("arc/ignored") {
        io.github.imaxray.arc.arc.IgnoredScreen(navController)
    }

    composable("arc/left_out") {
        io.github.imaxray.arc.arc.LeftOutScreen(navController)
    }

    composable("settings/sound") {
        io.github.imaxray.arc.arc.WithScrollSections {
            PlayerSettings(navController, "sound")
        }
    }

    composable("settings/queue") {
        io.github.imaxray.arc.arc.WithScrollSections {
            PlayerSettings(navController, "queue")
        }
    }

    composable("settings/region") {
        io.github.imaxray.arc.arc.WithScrollSections {
            ContentSettings(navController, "region")
        }
    }

    composable("settings/lyrics") {
        io.github.imaxray.arc.arc.WithScrollSections {
            ContentSettings(navController, "lyrics")
        }
    }

    composable("settings/library") {
        io.github.imaxray.arc.arc.WithScrollSections {
            ContentSettings(navController, "library")
        }
    }

    composable("settings/drive") {
        io.github.imaxray.arc.arc.WithScrollSections {
            io.github.imaxray.arc.ui.screens.settings.DriveSettings(navController)
        }
    }

    composable("settings/untitled") {
        io.github.imaxray.arc.arc.WithScrollSections {
            io.github.imaxray.arc.ui.screens.settings.UntitledSettings(navController)
        }
    }

    composable("settings/addons") {
        io.github.imaxray.arc.arc.WithScrollSections {
            io.github.imaxray.arc.ui.screens.settings.AddonsSettings(navController)
        }
    }

    composable("settings/storage") {
        io.github.imaxray.arc.arc.WithScrollSections {
            StorageSettings(navController)
        }
    }

    composable("settings/privacy") {
        io.github.imaxray.arc.arc.WithScrollSections {
            PrivacySettings(navController)
        }
    }

    composable("settings/backup_restore") {
        io.github.imaxray.arc.arc.WithScrollSections {
            BackupAndRestore(navController)
        }
    }

    composable("settings/integrations") {
        io.github.imaxray.arc.arc.WithScrollSections {
            IntegrationScreen(navController)
        }
    }

    composable("settings/integrations/discord") {
        io.github.imaxray.arc.arc.WithScrollSections {
            DiscordSettings(navController)
        }
    }

    composable("settings/integrations/lastfm") {
        io.github.imaxray.arc.arc.WithScrollSections {
            LastFMSettings(navController)
        }
    }

    composable(route = "settings/integrations/listen_together") {
        ListenTogetherSettings(navController)
    }

    composable("settings/updater") {
        io.github.imaxray.arc.arc.WithScrollSections {
            UpdaterScreen(navController)
        }
    }

    composable("login") {
        LoginScreen(navController)
    }

    composable("switch_channel") {
        LoginScreen(
            navController = navController,
            isSwitchingChannel = true,
        )
    }

    composable("wrapped") {
        WrappedScreen()
    }

    composable("arc_artist_albums/{artistId}/{title}") { entry ->
        io.github.imaxray.arc.arc.ArtistAlbumsWindow(
            navController = navController,
            artistId = entry.arguments?.getString("artistId").orEmpty(),
            sectionTitle = entry.arguments?.getString("title").orEmpty(),
        )
    }

    composable("equalizer") {
        EqScreen()
    }

    composable("eq_wizard") {
        WizardScreen(onNavigateBack = {
            navController.popBackStack()
        })
    }

    composable(
        route = "recognition?autoStart={autoStart}",
        arguments =
            listOf(
                navArgument("autoStart") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
    ) {
        RecognitionScreen(navController, it.arguments?.getBoolean("autoStart") ?: false)
    }

    composable("recognition_history") {
        RecognitionHistoryScreen(navController)
    }
    composable("settings/android_auto") {
        io.github.imaxray.arc.arc.WithScrollSections {
            AndroidAutoSettings(navController)
        }
    }
}
