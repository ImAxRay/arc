/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.settings

import io.github.imaxray.arc.ui.component.ArcSwitch
import io.github.imaxray.arc.arc.ArcSlider
import io.github.imaxray.arc.constants.ShowCachedPlaylistKey
import io.github.imaxray.arc.constants.ShowDownloadedPlaylistKey
import io.github.imaxray.arc.constants.ShowLikedPlaylistKey
import io.github.imaxray.arc.constants.ShowTopPlaylistKey
import io.github.imaxray.arc.constants.ShowUploadedPlaylistKey
import io.github.imaxray.arc.arc.arcScroll
import io.github.imaxray.arc.arc.switchItem
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AddToPlaylistPosition
import io.github.imaxray.arc.constants.AddToPlaylistPositionKey
import io.github.imaxray.arc.constants.ContentCountryKey
import io.github.imaxray.arc.constants.ContentLanguageKey
import io.github.imaxray.arc.constants.CountryCodeToName
import io.github.imaxray.arc.constants.EnableBetterLyricsKey
import io.github.imaxray.arc.constants.EnableKugouKey
import io.github.imaxray.arc.constants.EnableLrcLibKey
import io.github.imaxray.arc.constants.EnablePaxsenixKey
import io.github.imaxray.arc.constants.EnableLastwaveKey
import io.github.imaxray.arc.constants.EnableLyricsPlus
import io.github.imaxray.arc.constants.EnableZemerKey
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HideYoutubeShortsKey
import io.github.imaxray.arc.constants.LanguageCodeToName
import io.github.imaxray.arc.constants.LyricsProviderOrderKey
import io.github.imaxray.arc.constants.ProxyEnabledKey
import io.github.imaxray.arc.constants.ProxyPasswordKey
import io.github.imaxray.arc.constants.ProxyTypeKey
import io.github.imaxray.arc.constants.ProxyUrlKey
import io.github.imaxray.arc.constants.ProxyUsernameKey
import io.github.imaxray.arc.constants.SYSTEM_DEFAULT
import io.github.imaxray.arc.constants.ShowMostStatsPlaylistsKey
import io.github.imaxray.arc.constants.TopSize
import io.github.imaxray.arc.ui.component.EnumDialog
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.Material3SettingsGroup
import io.github.imaxray.arc.ui.component.Material3SettingsItem
import io.github.imaxray.arc.ui.component.DraggableLyricsProviderItem
import io.github.imaxray.arc.ui.component.DraggableLyricsProviderList
import io.github.imaxray.arc.lyrics.LyricsProviderRegistry
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import java.net.Proxy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentSettings(
    navController: NavController,
    section: String? = null,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    // Used only before Android 13
    val (showLikedPlaylist, onShowLikedPlaylistChange) =
        rememberPreference(
            ShowLikedPlaylistKey,
            defaultValue = true,
        )
    val (showDownloadedPlaylist, onShowDownloadedPlaylistChange) =
        rememberPreference(
            ShowDownloadedPlaylistKey,
            defaultValue = true,
        )
    val (showTopPlaylist, onShowTopPlaylistChange) =
        rememberPreference(
            ShowTopPlaylistKey,
            defaultValue = true,
        )
    val (showCachedPlaylist, onShowCachedPlaylistChange) =
        rememberPreference(
            ShowCachedPlaylistKey,
            defaultValue = true,
        )
    val (showUploadedPlaylist, onShowUploadedPlaylistChange) =
        rememberPreference(
            ShowUploadedPlaylistKey,
            defaultValue = true,
        )


    val (contentLanguage, onContentLanguageChange) = rememberPreference(key = ContentLanguageKey, defaultValue = "system")
    val (contentCountry, onContentCountryChange) = rememberPreference(key = ContentCountryKey, defaultValue = "system")
    val (hideExplicit, onHideExplicitChange) = rememberPreference(key = HideExplicitKey, defaultValue = false)
    val (hideVideoSongs, onHideVideoSongsChange) = rememberPreference(key = HideVideoSongsKey, defaultValue = false)
    val (hideYoutubeShorts, onHideYoutubeShortsChange) = rememberPreference(key = HideYoutubeShortsKey, defaultValue = false)
    val (proxyEnabled, onProxyEnabledChange) = rememberPreference(key = ProxyEnabledKey, defaultValue = false)
    val (proxyType, onProxyTypeChange) = rememberEnumPreference(key = ProxyTypeKey, defaultValue = Proxy.Type.HTTP)
    val (proxyUrl, onProxyUrlChange) = rememberPreference(key = ProxyUrlKey, defaultValue = "host:port")
    val (proxyUsername, onProxyUsernameChange) = rememberPreference(key = ProxyUsernameKey, defaultValue = "username")
    val (proxyPassword, onProxyPasswordChange) = rememberPreference(key = ProxyPasswordKey, defaultValue = "password")
    val (enableZemer, onEnableZemerChange) = rememberPreference(key = EnableZemerKey, defaultValue = true)
    val (enableLastwave, onEnableLastwaveChange) = rememberPreference(key = EnableLastwaveKey, defaultValue = true)
    val (enableKugou, onEnableKugouChange) = rememberPreference(key = EnableKugouKey, defaultValue = true)
    val (enableLrclib, onEnableLrclibChange) = rememberPreference(key = EnableLrcLibKey, defaultValue = true)
    val (enableBetterLyrics, onEnableBetterLyricsChange) = rememberPreference(key = EnableBetterLyricsKey, defaultValue = true)
    val (enablePaxsenix, onEnablePaxsenixChange) = rememberPreference(key = EnablePaxsenixKey, defaultValue = true)
    val (enableLyricsPlus, onEnableLyricsPlusChange) = rememberPreference(key = EnableLyricsPlus, defaultValue = true)
    val (lyricsProviderOrder, onLyricsProviderOrderChange) = rememberPreference(
        key = LyricsProviderOrderKey,
        defaultValue = LyricsProviderRegistry.serializeProviderOrder(LyricsProviderRegistry.getDefaultProviderOrder())
    )
    val (lengthTop, onLengthTopChange) = rememberPreference(key = TopSize, defaultValue = "50")
    val (showMostStatsPlaylists, onShowMostStatsPlaylistsChange) =
        rememberPreference(key = ShowMostStatsPlaylistsKey, defaultValue = true)
    val (addToPlaylistPosition, onAddToPlaylistPositionChange) = rememberEnumPreference(
        AddToPlaylistPositionKey,
        AddToPlaylistPosition.BEGINNING,
    )

    LaunchedEffect(showMostStatsPlaylists) {
        if (!showMostStatsPlaylists) {
            database.withTransaction {
                clearPlaylist(io.github.imaxray.arc.db.entities.PlaylistEntity.WEEKLY_MOST_PLAYLIST_ID)
                clearPlaylist(io.github.imaxray.arc.db.entities.PlaylistEntity.MONTHLY_MOST_PLAYLIST_ID)
                delete(
                    io.github.imaxray.arc.db.entities.PlaylistEntity(
                        id = io.github.imaxray.arc.db.entities.PlaylistEntity.WEEKLY_MOST_PLAYLIST_ID,
                        name = "",
                    ),
                )
                delete(
                    io.github.imaxray.arc.db.entities.PlaylistEntity(
                        id = io.github.imaxray.arc.db.entities.PlaylistEntity.MONTHLY_MOST_PLAYLIST_ID,
                        name = "",
                    ),
                )
            }
        }
    }

    val providerDisplayNames =
        mapOf(
            "BetterLyrics" to "Better Lyrics",
            "Lastwave" to "Lastwave Lyrics",
            "Paxsenix" to "Paxsenix",
            "LrcLib" to "LrcLib",
            "KuGou" to "KuGou",
            "LyricsPlus" to "LyricsPlus",
            "Zemer" to "Zemer",
            "YouTubeSubtitle" to "YouTube Subtitles",
            "YouTube" to "YouTube",
        )

    var showProxyConfigurationDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showProxyConfigurationDialog) {
        var expandedDropdown by remember { mutableStateOf(false) }

        var tempProxyUrl by rememberSaveable { mutableStateOf(proxyUrl) }
        var tempProxyUsername by rememberSaveable { mutableStateOf(proxyUsername) }
        var tempProxyPassword by rememberSaveable { mutableStateOf(proxyPassword) }
        var authEnabled by rememberSaveable { mutableStateOf(proxyUsername.isNotBlank() || proxyPassword.isNotBlank()) }
        var tempEnabled by rememberSaveable { mutableStateOf(proxyEnabled) }

        AlertDialog(
            onDismissRequest = { showProxyConfigurationDialog = false },
            title = {
                Text(stringResource(R.string.proxy))
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .arcScroll(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.enable_proxy))
                        ArcSwitch(checked = tempEnabled, onCheckedChange = { tempEnabled = it })
                    }
                    Text(
                        stringResource(R.string.restart_to_take_effect),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ExposedDropdownMenuBox(
                        expanded = expandedDropdown,
                        onExpandedChange = { expandedDropdown = !expandedDropdown },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = proxyType.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.proxy_type)) },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedDropdown)
                            },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = expandedDropdown,
                            onDismissRequest = { expandedDropdown = false }
                        ) {
                            listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS).forEach { type ->
                                DropdownMenuItem(
                                    text = { Text(type.name) },
                                    onClick = {
                                        onProxyTypeChange(type)
                                        expandedDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = tempProxyUrl,
                        onValueChange = { tempProxyUrl = it },
                        label = { Text(stringResource(R.string.proxy_url)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.enable_authentication))
                        ArcSwitch(
                            checked = authEnabled,
                            onCheckedChange = {
                                authEnabled = it
                                if (!it) {
                                    tempProxyUsername = ""
                                    tempProxyPassword = ""
                                }
                            }
                        )
                    }

                    AnimatedVisibility(visible = authEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = tempProxyUsername,
                                onValueChange = { tempProxyUsername = it },
                                label = { Text(stringResource(R.string.proxy_username)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tempProxyPassword,
                                onValueChange = { tempProxyPassword = it },
                                label = { Text(stringResource(R.string.proxy_password)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onProxyEnabledChange(tempEnabled)
                        onProxyUrlChange(tempProxyUrl)
                        onProxyUsernameChange(if (authEnabled) tempProxyUsername else "")
                        onProxyPasswordChange(if (authEnabled) tempProxyPassword else "")
                        showProxyConfigurationDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showProxyConfigurationDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    val videoFilter = if (hideVideoSongs) 2 else if (hideYoutubeShorts) 1 else 0
    var showVideosDialog by rememberSaveable { mutableStateOf(false) }
    if (showVideosDialog) {
        EnumDialog(
            onDismiss = { showVideosDialog = false },
            onSelect = {
                onHideVideoSongsChange(it == 2)
                onHideYoutubeShortsChange(it >= 1)
                showVideosDialog = false
            },
            title = stringResource(R.string.arc_videos),
            current = videoFilter,
            values = listOf(0, 1, 2),
            valueText = { stringResource(videosLabel(it)) }
        )
    }

    var showContentLanguageDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showContentLanguageDialog) {
        EnumDialog(
            onDismiss = { showContentLanguageDialog = false },
            onSelect = {
                onContentLanguageChange(it)
                showContentLanguageDialog = false
            },
            title = stringResource(R.string.content_language),
            current = contentLanguage,
            values = (listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList()),
            valueText = {
                LanguageCodeToName.getOrElse(it) { stringResource(R.string.system_default) }
            }
        )
    }

    var showContentCountryDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showContentCountryDialog) {
        EnumDialog(
            onDismiss = { showContentCountryDialog = false },
            onSelect = {
                onContentCountryChange(it)
                showContentCountryDialog = false
            },
            title = stringResource(R.string.content_country),
            current = contentCountry,
            values = (listOf(SYSTEM_DEFAULT) + CountryCodeToName.keys.toList()),
            valueText = {
                CountryCodeToName.getOrElse(it) { stringResource(R.string.system_default) }
            }
        )
    }

    val autoPlaylists = listOf(
        Triple(R.string.liked, showLikedPlaylist, onShowLikedPlaylistChange),
        Triple(R.string.offline, showDownloadedPlaylist, onShowDownloadedPlaylistChange),
        Triple(R.string.my_top, showTopPlaylist, onShowTopPlaylistChange),
        Triple(R.string.cached_playlist, showCachedPlaylist, onShowCachedPlaylistChange),
        Triple(R.string.uploaded_playlist, showUploadedPlaylist, onShowUploadedPlaylistChange),
        Triple(R.string.arc_weekly_monthly_top, showMostStatsPlaylists, onShowMostStatsPlaylistsChange),
    )
    var showAutoPlaylistsDialog by rememberSaveable { mutableStateOf(false) }
    if (showAutoPlaylistsDialog) {
        AlertDialog(
            onDismissRequest = { showAutoPlaylistsDialog = false },
            title = { Text(stringResource(R.string.auto_playlists)) },
            text = {
                Column {
                    autoPlaylists.forEach { (name, on, set) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { set(!on) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(name), modifier = Modifier.weight(1f))
                            ArcSwitch(checked = on, onCheckedChange = set)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAutoPlaylistsDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    var showAddToPlaylistPositionDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showAddToPlaylistPositionDialog) {
        EnumDialog(
            onDismiss = { showAddToPlaylistPositionDialog = false },
            onSelect = {
                onAddToPlaylistPositionChange(it)
                showAddToPlaylistPositionDialog = false
            },
            title = stringResource(R.string.add_to_playlist_position),
            current = addToPlaylistPosition,
            values = AddToPlaylistPosition.entries,
            valueText = {
                when (it) {
                    AddToPlaylistPosition.BEGINNING -> stringResource(R.string.playlist_position_beginning)
                    AddToPlaylistPosition.END -> stringResource(R.string.playlist_position_end)
                }
            },
            valueDescription = {
                when (it) {
                    AddToPlaylistPosition.BEGINNING -> stringResource(R.string.playlist_position_beginning_desc)
                    AddToPlaylistPosition.END -> stringResource(R.string.playlist_position_end_desc)
                }
            },
        )
    }

    var showTopLengthDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showTopLengthDialog) {
        var tempLength by rememberSaveable { mutableFloatStateOf(lengthTop.toFloat()) }

        AlertDialog(
            onDismissRequest = { showTopLengthDialog = false },
            title = { Text(stringResource(R.string.top_length)) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(tempLength.toInt().toString())
                    ArcSlider(
                        value = tempLength,
                        onValueChange = { tempLength = it },
                        valueRange = 1f..100f,
                        steps = 98
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onLengthTopChange(tempLength.toInt().toString())
                        showTopLengthDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            }
        )
    }

    val providerSwitches = mapOf(
        "LrcLib" to (enableLrclib to onEnableLrclibChange),
        "KuGou" to (enableKugou to onEnableKugouChange),
        "BetterLyrics" to (enableBetterLyrics to onEnableBetterLyricsChange),
        "Paxsenix" to (enablePaxsenix to onEnablePaxsenixChange),
        "LyricsPlus" to (enableLyricsPlus to onEnableLyricsPlusChange),
        "Lastwave" to (enableLastwave to onEnableLastwaveChange),
        "Zemer" to (enableZemer to onEnableZemerChange),
    )
    val providerOrder = LyricsProviderRegistry.deserializeProviderOrder(lyricsProviderOrder)
    val sourcesOn = providerOrder.filter { providerSwitches[it]?.first != false }.map { providerDisplayNames[it] ?: it }
    var showSourcesDialog by rememberSaveable { mutableStateOf(false) }

    if (showSourcesDialog) {
        io.github.imaxray.arc.ui.component.LyricsSourcesDialog(
            onDismiss = { showSourcesDialog = false },
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .arcScroll()
            .padding(horizontal = 16.dp),
    ) {
        if (section == null || section == "region") {
            Material3SettingsGroup(
                title = stringResource(R.string.arc_language),
                icon = R.drawable.language,
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.translate),
                        title = { Text(stringResource(R.string.content_language)) },
                        description = {
                            Text(LanguageCodeToName.getOrElse(contentLanguage) { stringResource(R.string.system_default) })
                        },
                        onClick = { showContentLanguageDialog = true }
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.location_on),
                        title = { Text(stringResource(R.string.content_country)) },
                        description = {
                            Text(CountryCodeToName.getOrElse(contentCountry) { stringResource(R.string.system_default) })
                        },
                        onClick = { showContentCountryDialog = true }
                    ),
                )
            )

            Spacer(modifier = Modifier.height(27.dp))

            Material3SettingsGroup(
                title = stringResource(R.string.arc_filters),
                icon = R.drawable.tune,
                items = listOf(
                    switchItem(R.drawable.explicit, R.string.hide_explicit, null, hideExplicit, onHideExplicitChange),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.slow_motion_video),
                        title = { Text(stringResource(R.string.arc_videos)) },
                        description = { Text(stringResource(videosLabel(videoFilter))) },
                        onClick = { showVideosDialog = true }
                    ),
                )
            )

            Spacer(modifier = Modifier.height(27.dp))

            Material3SettingsGroup(
                title = stringResource(R.string.arc_network),
                icon = R.drawable.wifi_proxy,
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.wifi_proxy),
                        title = { Text(stringResource(R.string.proxy)) },
                        description = {
                            Text(if (proxyEnabled) "${proxyType.name} · $proxyUrl" else stringResource(R.string.arc_off))
                        },
                        onClick = { showProxyConfigurationDialog = true }
                    )
                )
            )

            Spacer(modifier = Modifier.height(27.dp))
        }

        if (section == null || section == "library") {
            HomeSettings()
            Material3SettingsGroup(
                title = stringResource(R.string.playlists),
                icon = R.drawable.queue_music,
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.playlist_add),
                        title = { Text(stringResource(R.string.arc_add_songs_to)) },
                        description = {
                            Text(
                                when (addToPlaylistPosition) {
                                    AddToPlaylistPosition.BEGINNING -> stringResource(R.string.playlist_position_beginning)
                                    AddToPlaylistPosition.END -> stringResource(R.string.playlist_position_end)
                                }
                            )
                        },
                        onClick = { showAddToPlaylistPositionDialog = true },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.playlist_play),
                        title = { Text(stringResource(R.string.auto_playlists)) },
                        description = {
                            val shown = autoPlaylists.filter { it.second }.map { stringResource(it.first) }
                            Text(
                                when {
                                    shown.isEmpty() -> stringResource(R.string.none)
                                    shown.size > 3 -> stringResource(R.string.arc_and_more, shown.take(3).joinToString(", "), shown.size - 3)
                                    else -> shown.joinToString(", ")
                                }
                            )
                        },
                        onClick = { showAutoPlaylistsDialog = true },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.trending_up),
                        title = { Text(stringResource(R.string.top_length)) },
                        description = { Text(lengthTop) },
                        onClick = { showTopLengthDialog = true }
                    ),
                )
            )

            Spacer(modifier = Modifier.height(27.dp))

            LibrarySearchSettings()
        }

        if (section == null || section == "lyrics") {
            Material3SettingsGroup(
                title = stringResource(R.string.lyrics),
                icon = R.drawable.lyrics,
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.lyrics),
                        title = { Text(stringResource(R.string.arc_lyrics_sources)) },
                        description = {
                            Text(
                                if (sourcesOn.size > 3) {
                                    stringResource(R.string.arc_and_more, sourcesOn.take(3).joinToString(", "), sourcesOn.size - 3)
                                } else {
                                    sourcesOn.joinToString(", ")
                                }
                            )
                        },
                        onClick = { showSourcesDialog = true }
                    )
                )
            )

            Spacer(modifier = Modifier.height(27.dp))
        }

    }

    TopAppBar(
        title = {
            Text(
                when (section) {
                    "region" -> stringResource(R.string.arc_settings_region)
                    "library" -> stringResource(R.string.arc_settings_library)
                    "lyrics" -> stringResource(R.string.lyrics)
                    else -> stringResource(R.string.content)
                }
            )
        },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        }
    )
}

private fun videosLabel(filter: Int) = when (filter) {
    2 -> R.string.arc_videos_none
    1 -> R.string.arc_videos_no_shorts
    else -> R.string.arc_videos_all
}
