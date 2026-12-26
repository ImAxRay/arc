/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc

import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import io.github.imaxray.arc.arc.ArcLineSignals
import io.github.imaxray.arc.playback.PlayerConnection
import io.github.imaxray.arc.ui.theme.ColorSaver
import io.github.imaxray.arc.ui.theme.extractThemeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The theme's seed colour: the playing song's cover colour while dynamic theme is on, else the chosen colour. */
@Composable
internal fun rememberCoverThemeColor(
    playerConnection: PlayerConnection?,
    enableDynamicTheme: Boolean,
    selectedThemeColor: Color,
): Color {
    val context = LocalContext.current
    var themeColor by rememberSaveable(stateSaver = ColorSaver) {
        mutableStateOf(selectedThemeColor)
    }

    val themeColorCache = remember { mutableMapOf<String, Color>() }

    LaunchedEffect(selectedThemeColor) {
        if (!enableDynamicTheme) {
            themeColor = selectedThemeColor
        }
    }

    LaunchedEffect(playerConnection, enableDynamicTheme, selectedThemeColor) {
        val playerConnection = playerConnection
        if (!enableDynamicTheme || playerConnection == null) {
            themeColor = selectedThemeColor
            return@LaunchedEffect
        }

        playerConnection.service.currentMediaMetadata
            .distinctUntilChanged { old, new -> old?.id == new?.id && old?.thumbnailUrl == new?.thumbnailUrl }
            .collectLatest { song ->
                if (song?.thumbnailUrl != null) {
                    val cached = themeColorCache[song.thumbnailUrl]
                    if (cached != null) {
                        awaitCalmMoment()
                        themeColor = cached
                        return@collectLatest
                    }
                    withContext(Dispatchers.IO) {
                        try {
                            val result =
                                context.imageLoader.execute(
                                    ImageRequest
                                        .Builder(context)
                                        .data(song.thumbnailUrl)
                                        .allowHardware(false)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .networkCachePolicy(CachePolicy.ENABLED)
                                        .crossfade(false)
                                        .build(),
                                )
                            // a cover that failed to load is tried again next time instead of pinning the theme colour
                            val extractedColor = result.image?.toBitmap()?.extractThemeColor()
                            if (extractedColor != null) themeColorCache[song.thumbnailUrl] = extractedColor
                            awaitCalmMoment()
                            themeColor = extractedColor ?: selectedThemeColor
                        } catch (e: Exception) {
                            awaitCalmMoment()
                            themeColor = selectedThemeColor
                        }
                    }
                } else {
                    themeColor = selectedThemeColor
                }
            }
    }

    return themeColor
}

/**
 * New colours rebuild every screen, also the ones hidden behind the open player, which showed as a stutter in the middle
 * of a cover swipe. So they wait for the swipe to end, or for the player to close.
 */
private suspend fun awaitCalmMoment() {
    withFrameNanos { }
    withTimeoutOrNull(SWIPE_SETTLE_MS) { snapshotFlow { ArcLineSignals.playerExpanded }.first { !it } }
}

private const val SWIPE_SETTLE_MS = 900L
