/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.coroutineScope
import androidx.navigation.NavHostController
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.music.constants.ListenTogetherUsernameKey
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.playback.queues.YouTubeQueue
import com.metrolist.music.utils.SearchRoutes
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.reportException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.imaxray.arc.match.SongMatch

/**
 * Handles the ACTION_RECOGNITION intent from recognition results and the launch activity.
 * Always navigates to the recognition screen to show the result.
 */
internal fun MainActivity.handleRecognitionIntent(
    intent: Intent,
    navController: NavHostController,
) {
    if (intent.action != MainActivity.ACTION_RECOGNITION) return
    val autoStart = intent.getBooleanExtra(MainActivity.EXTRA_AUTO_START_RECOGNITION, false)
    intent.action = null
    intent.removeExtra(MainActivity.EXTRA_AUTO_START_RECOGNITION)
    navController.navigate(if (autoStart) "recognition?autoStart=true" else "recognition") {
        launchSingleTop = true
    }
}

internal fun MainActivity.handleDeepLinkIntent(
    intent: Intent,
    navController: NavHostController,
) {
    val sharedText = intent.extras?.getString(Intent.EXTRA_TEXT)
    val uri = intent.data ?: (com.metrolist.music.arc.SpotifyLinks.findIn(sharedText) ?: sharedText)?.toUri() ?: return
    intent.data = null
    intent.removeExtra(Intent.EXTRA_TEXT)
    val coroutineScope = lifecycle.coroutineScope

    if (com.metrolist.music.arc.Addons.isSetupLink(uri)) {
        val shared = com.metrolist.music.arc.Addons.readSetup(uri.toString())
        if (shared == null) {
            Toast.makeText(this, R.string.arc_addons_import_none, Toast.LENGTH_SHORT).show()
        } else {
            com.metrolist.music.arc.Addons.pendingImport.value = shared
            navController.navigate("settings/addons") { launchSingleTop = true }
        }
        return
    }

    if (com.metrolist.music.arc.SpotifyLinks.isSpotify(uri.host)) {
        openSpotifyLink(uri.toString(), navController)
        return
    }

    val listenCode =
        uri.getQueryParameter("code")
            ?: uri.getQueryParameter("room")
            ?: uri.pathSegments.getOrNull(1)
    val isListenLink = uri.pathSegments.firstOrNull() == "listen" || uri.host?.equals("listen", ignoreCase = true) == true
    if (!listenCode.isNullOrBlank() && isListenLink) {
        coroutineScope.launch(Dispatchers.IO) {
            val username = dataStore.data.first()[ListenTogetherUsernameKey].orEmpty().ifBlank { "Guest" }
            withContext(Dispatchers.Main) {
                listenTogetherManager.joinRoom(listenCode, username)
            }
        }
        return
    }

    when (val path = uri.pathSegments.firstOrNull()) {
        "playlist" -> {
            val playlistId = uri.getQueryParameter("list")
            if (playlistId.isNullOrBlank() || playlistId.equals("null", ignoreCase = true)) {
                Toast.makeText(this@handleDeepLinkIntent, R.string.playlist_unavailable, Toast.LENGTH_SHORT).show()
                return
            }

            if (playlistId.startsWith("OLAK5uy_")) {
                coroutineScope.launch(Dispatchers.IO) {
                    YouTube
                        .albumSongs(playlistId)
                        .onSuccess { songs ->
                            songs.firstOrNull()?.album?.id?.let { browseId ->
                                withContext(Dispatchers.Main) {
                                    navController.navigate("album/$browseId")
                                }
                            }
                        }.onFailure { reportException(it) }
                }
            } else {
                navController.navigate("online_playlist/$playlistId")
            }
        }

        "browse" -> {
            uri.lastPathSegment?.let { browseId ->
                navController.navigate("album/$browseId")
            }
        }

        "channel", "c" -> {
            uri.lastPathSegment?.let { artistId ->
                navController.navigate("artist/$artistId")
            }
        }

        "search" -> {
            uri.getQueryParameter("q")?.let {
                navController.navigate(SearchRoutes.resultRoute(it))
            }
        }

        else -> {
            val videoId =
                when {
                    path == "watch" -> uri.getQueryParameter("v")
                    uri.host == "youtu.be" -> uri.pathSegments.firstOrNull()
                    else -> null
                }

            val playlistId = uri.getQueryParameter("list")

            if (videoId != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    val queue = YouTube.queue(listOf(videoId), playlistId).onFailure { reportException(it) }.getOrNull()
                    val first = queue?.firstOrNull()
                    val resolvedVideoId = first?.id ?: videoId
                    withContext(Dispatchers.Main) {
                        playDeepLinkQueue(
                            YouTubeQueue(
                                WatchEndpoint(videoId = resolvedVideoId, playlistId = playlistId),
                                first?.toMediaMetadata(),
                            ),
                        )
                    }
                }
            } else if (playlistId != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    val queue = YouTube.queue(null, playlistId).onFailure { reportException(it) }.getOrNull()
                    val firstItem = queue?.firstOrNull()
                    withContext(Dispatchers.Main) {
                        playDeepLinkQueue(
                            YouTubeQueue(
                                WatchEndpoint(videoId = firstItem?.id, playlistId = playlistId),
                                firstItem?.toMediaMetadata(),
                            ),
                        )
                    }
                }
            }
        }
    }
}

private fun MainActivity.openSpotifyLink(url: String, navController: NavHostController) {
    Toast.makeText(this@openSpotifyLink, R.string.arc_spotify_finding, Toast.LENGTH_SHORT).show()
    lifecycle.coroutineScope.launch(Dispatchers.IO) {
        val found = com.metrolist.music.arc.SpotifyLinks.resolve(url)
        if (found == null) {
            withContext(Dispatchers.Main) { Toast.makeText(this@openSpotifyLink, R.string.arc_spotify_not_found, Toast.LENGTH_LONG).show() }
            return@launch
        }
        val query = listOfNotNull(found.title, found.artist).joinToString(" ")
        when (found.kind) {
            com.metrolist.music.arc.SpotifyLinks.Kind.SONG -> {
                suspend fun pick(filter: YouTube.SearchFilter) = YouTube.search(query, filter).getOrNull()
                    ?.items?.filterIsInstance<com.metrolist.innertube.models.SongItem>()
                    ?.firstOrNull { SongMatch.sameRelease(found.title, found.artist, it.title, it.artists.map { a -> a.name }) }
                val song = pick(YouTube.SearchFilter.FILTER_SONG) ?: pick(YouTube.SearchFilter.FILTER_VIDEO)
                withContext(Dispatchers.Main) {
                    if (song != null) {
                        playDeepLinkQueue(YouTubeQueue(WatchEndpoint(videoId = song.id), song.toMediaMetadata()))
                    } else {
                        navController.navigate(SearchRoutes.resultRoute(query))
                    }
                }
            }
            com.metrolist.music.arc.SpotifyLinks.Kind.ALBUM -> {
                val album = YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()
                    ?.items?.filterIsInstance<com.metrolist.innertube.models.AlbumItem>()
                    ?.firstOrNull { SongMatch.sameRelease(found.title, found.artist, it.title, it.artists.orEmpty().map { a -> a.name }) }
                withContext(Dispatchers.Main) {
                    if (album != null) navController.navigate("album/${album.browseId}") else navController.navigate(SearchRoutes.resultRoute(query))
                }
            }
            com.metrolist.music.arc.SpotifyLinks.Kind.PLAYLIST -> withContext(Dispatchers.Main) {
                com.metrolist.music.arc.SpotifyImport.show(this@openSpotifyLink, found)
            }
            com.metrolist.music.arc.SpotifyLinks.Kind.OTHER -> withContext(Dispatchers.Main) { navController.navigate(SearchRoutes.resultRoute(query)) }
        }
    }
}
