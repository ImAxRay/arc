/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.menu

import io.github.imaxray.arc.arc.EqPresetSlider
import io.github.imaxray.arc.arc.dislikeMenuItem
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import io.github.imaxray.arc.arc.ArcPalette
import io.github.imaxray.arc.arc.ArcType
import io.github.imaxray.arc.arc.LiquidField
import io.github.imaxray.arc.arc.liquidFloat
import io.github.imaxray.arc.arc.rememberLiquidField
import io.github.imaxray.arc.arc.tapBounce
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import io.github.imaxray.arc.LocalNavController
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalDownloadUtil
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.ListItemHeight
import io.github.imaxray.arc.constants.VarispeedKey
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.playback.ExoDownloadService
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SpeedDialItem
import io.github.imaxray.arc.ui.component.BottomSheetState
import io.github.imaxray.arc.ui.component.ListDialog
import io.github.imaxray.arc.ui.component.Material3MenuGroup
import io.github.imaxray.arc.ui.component.Material3MenuItemData
import io.github.imaxray.arc.ui.component.NewAction
import io.github.imaxray.arc.ui.component.NewActionGrid
import io.github.imaxray.arc.ui.component.VolumeSlider
import io.github.imaxray.arc.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

@Composable
fun PlayerMenu(
    mediaMetadata: MediaMetadata?,
    playerBottomSheetState: BottomSheetState,
    isQueueTrigger: Boolean? = false,
    onShowDetailsDialog: () -> Unit,
    onDismiss: () -> Unit,
    onSleepTimer: (() -> Unit)? = null,
    onLyrics: (() -> Unit)? = null,
    playerLayout: Int? = null,
    onPlayerLayout: ((Int) -> Unit)? = null,
) {
    mediaMetadata ?: return
    val navController = LocalNavController.current
    val context = LocalContext.current
    // outlives the menu, which closes before a Drive file has finished downloading
    val shareScope = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycleScope
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val playerVolume = playerConnection.service.playerVolume.collectAsStateWithLifecycle()

    // Cast state for volume control - safely access castConnectionHandler to prevent crashes
    val castHandler =
        remember(playerConnection) {
            try {
                playerConnection.service.castConnectionHandler
            } catch (e: Exception) {
                null
            }
        }
    val isCasting by castHandler?.isCasting?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val castVolume by castHandler?.castVolume?.collectAsStateWithLifecycle() ?: remember { mutableFloatStateOf(1f) }
    val castDeviceName by castHandler?.castDeviceName?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) }

    val varispeedMode by rememberPreference(VarispeedKey, defaultValue = false)

    val librarySong by remember(database, mediaMetadata.id) { database.song(mediaMetadata.id) }.collectAsStateWithLifecycle(initialValue = null)
    val coroutineScope = rememberCoroutineScope()
    val downloadUtil = LocalDownloadUtil.current

    val download by downloadUtil
        .getDownload(mediaMetadata.id)
        .collectAsStateWithLifecycle(initialValue = null)

    val isPinned by database.speedDialDao.isPinned(mediaMetadata.id).collectAsStateWithLifecycle(initialValue = false)

    val artists =
        remember(mediaMetadata.artists) {
            mediaMetadata.artists.filter { it.name.isNotBlank() }
        }

    fun openArtist(artist: MediaMetadata.Artist) {
        val directId = artist.id
        if (directId != null) {
            navController.navigate("artist/$directId")
            playerBottomSheetState.collapseSoft()
            onDismiss()
        } else {
            coroutineScope.launch {
                val localId = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    database.artistByName(artist.name)?.id ?: run {
                        database.withTransaction { insert(mediaMetadata) }
                        database.artistByName(artist.name)?.id
                    }
                }
                if (localId != null) {
                    navController.navigate("artist/$localId")
                    playerBottomSheetState.collapseSoft()
                    onDismiss()
                }
            }
        }
    }

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsStateWithLifecycle(initialValue = io.github.imaxray.arc.listentogether.RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == io.github.imaxray.arc.listentogether.RoomRole.GUEST
    val pendingSuggestions by listenTogetherManager?.pendingSuggestions?.collectAsStateWithLifecycle(initialValue = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    val systemEqLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    var showSetArtistDialog by remember { mutableStateOf(false) }
    var showAlbumTransitionsDialog by remember { mutableStateOf(false) }
    val globalCrossfadeSeconds by rememberPreference(io.github.imaxray.arc.constants.CrossfadeDurationKey, 5f)
    val albumTransition = io.github.imaxray.arc.arc.rememberAlbumTransition(mediaMetadata.album?.id, mediaMetadata.album?.title)
    if (showAlbumTransitionsDialog && mediaMetadata.album != null) {
        io.github.imaxray.arc.arc.AlbumCrossfadeDialog(
            albumId = mediaMetadata.album.id,
            albumTitle = mediaMetadata.album.title,
            onDismiss = {
                showAlbumTransitionsDialog = false
                onDismiss()
            },
        )
    }
    if (showSetArtistDialog) {
        io.github.imaxray.arc.arc.SetArtistDialog(
            songIds = listOf(mediaMetadata.id),
            initial = mediaMetadata.artists.joinToString { it.name },
            prepare = { insert(mediaMetadata) },
            onDismiss = { showSetArtistDialog = false },
            onDone = {
                showSetArtistDialog = false
                onDismiss()
            },
        )
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = {
            database.withTransaction {
                insert(mediaMetadata)
            }
            listOf(mediaMetadata.id)
        },
        onGetSongIds = { listOf(mediaMetadata.id) },
        onDismiss = {
            showChoosePlaylistDialog = false
            onDismiss()
        },
    )

    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSelectArtistDialog) {
        ListDialog(
            onDismiss = { showSelectArtistDialog = false },
        ) {
            items(artists) { artist ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier =
                        Modifier
                            .fillParentMaxWidth()
                            .height(ListItemHeight)
                            .clickable {
                                showSelectArtistDialog = false
                                openArtist(artist)
                            }.padding(horizontal = 24.dp),
                ) {
                    Text(
                        text = artist.name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    var showPitchTempoDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showPitchTempoDialog) {
        TempoPitchDialog(
            onDismiss = {
                showPitchTempoDialog = false
                onDismiss()
            },
        )
    }

    var showSpeedDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSpeedDialog) {
        SpeedDialog(
            onDismiss = {
                showSpeedDialog = false
                onDismiss()
            },
        )
    }

    val liquidField = rememberLiquidField(activeWhilePlayerExpanded = true)
    val menuTileCorner = io.github.imaxray.arc.arc.LocalArcCorners.current.tileDp

    if (isQueueTrigger != true) {
        Surface(
            shape = RoundedCornerShape(menuTileCorner + 4.dp),
            color = ArcPalette.Chalk.copy(alpha = 0.065f),
            border = BorderStroke(1.dp, ArcPalette.Chalk.copy(alpha = 0.12f)),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .liquidFloat(liquidField, seed = "volume_eq", weight = 0.55f)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .padding(horizontal = 4.dp)
                    .padding(top = 10.dp, bottom = 4.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (isCasting && castDeviceName != null) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.cast),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.casting_to, castDeviceName ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val menuContext = androidx.compose.ui.platform.LocalContext.current
                    var deviceVolume by remember { mutableFloatStateOf(io.github.imaxray.arc.arc.DeviceVolume.read(menuContext)) }
                    VolumeSlider(
                        value = if (isCasting) castVolume else deviceVolume,
                        onValueChange = { volume ->
                            if (isCasting) {
                                castHandler?.setVolume(volume)
                            } else {
                                playerConnection.service.playerVolume.value = 1f
                                deviceVolume = volume
                                io.github.imaxray.arc.arc.DeviceVolume.write(menuContext, volume)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                EqPresetSlider(
                    playerConnection,
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    onOpenEqualizer = {
                        navController.navigate("equalizer")
                        onDismiss()
                    },
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    LazyColumn(
        contentPadding =
            PaddingValues(
                start = 0.dp,
                top = 4.dp,
                end = 0.dp,
                bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
            ),
    ) {
        item {
            val startingRadioText = stringResource(R.string.starting_radio)
            val ownFile = io.github.imaxray.arc.arc.isOwnFile(mediaMetadata.id)
            val downloadState = download?.state
            val isDownloaded = downloadState == Download.STATE_COMPLETED
            val isDownloading = downloadState == Download.STATE_QUEUED || downloadState == Download.STATE_DOWNLOADING
            val quickTiles =
                listOfNotNull(
                    if (!isListenTogetherGuest) {
                        PlayerQuickTile(
                            icon = { Icon(painterResource(R.drawable.radio), null, Modifier.size(22.dp)) },
                            label = stringResource(R.string.arc_tile_radio),
                            onClick = {
                                Toast.makeText(context, startingRadioText, Toast.LENGTH_SHORT).show()
                                playerConnection.startRadioSeamlessly()
                                onDismiss()
                            },
                        )
                    } else {
                        null
                    },
                    PlayerQuickTile(
                        icon = { Icon(painterResource(R.drawable.playlist_add), null, Modifier.size(22.dp)) },
                        label = stringResource(R.string.arc_tile_playlist),
                        onClick = { showChoosePlaylistDialog = true },
                    ),
                    PlayerQuickTile(
                        icon = {
                            if (isDownloading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(painterResource(if (isDownloaded) R.drawable.offline else R.drawable.download), null, Modifier.size(22.dp))
                            }
                        },
                        label =
                            stringResource(
                                when (downloadState) {
                                    Download.STATE_COMPLETED -> R.string.arc_tile_downloaded
                                    Download.STATE_QUEUED, Download.STATE_DOWNLOADING -> R.string.downloading
                                    else -> R.string.action_download
                                },
                            ),
                        selected = isDownloaded,
                        onClick = {
                            when (downloadState) {
                                Download.STATE_COMPLETED, Download.STATE_QUEUED, Download.STATE_DOWNLOADING ->
                                    DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                                else -> downloadUtil.download(mediaMetadata)
                            }
                        },
                    ),
                    PlayerQuickTile(
                        icon = { Icon(painterResource(R.drawable.share), null, Modifier.size(22.dp)) },
                        label = stringResource(R.string.share),
                        onClick = {
                            if (ownFile) {
                                Toast.makeText(context, R.string.arc_share_file_preparing, Toast.LENGTH_SHORT).show()
                                shareScope.launch {
                                    runCatching { io.github.imaxray.arc.arc.shareSongFile(context, mediaMetadata.id, listOfNotNull(mediaMetadata.artists.firstOrNull()?.name, mediaMetadata.title).joinToString(" - ")) }
                                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                                }
                            } else {
                                val send =
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${mediaMetadata.id}")
                                    }
                                context.startActivity(Intent.createChooser(send, null))
                            }
                            onDismiss()
                        },
                    ),
                )
            PlayerQuickTileGrid(
                tiles = quickTiles,
                liquidField = liquidField,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        item {
            // Check if this is a podcast episode (album ID doesn't start with MPREb_)
            val isPodcast = mediaMetadata.album?.let { !it.id.startsWith("MPREb_") } ?: false
            val showArtist = artists.isNotEmpty() && !isPodcast
            val album = mediaMetadata.album
            if (showArtist || album != null) {
                MenuSectionLabel(stringResource(R.string.arc_menu_go_to))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                ) {
                    if (showArtist) {
                        GoToButton(R.drawable.artist, stringResource(R.string.arc_menu_artist), artists.joinToString { it.name }, Modifier.weight(1f)) {
                            if (artists.size == 1) {
                                openArtist(artists[0])
                            } else {
                                showSelectArtistDialog = true
                            }
                        }
                    }
                    if (album != null) {
                        GoToButton(
                            if (isPodcast) R.drawable.mic else R.drawable.album,
                            stringResource(if (isPodcast) R.string.view_podcast else R.string.arc_menu_album),
                            album.title,
                            Modifier.weight(1f),
                        ) {
                            navController.navigate(if (isPodcast) "online_podcast/${album.id}" else "album/${album.id}")
                            playerBottomSheetState.collapseSoft()
                            onDismiss()
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        item {
            var showMore by remember { mutableStateOf(false) }
            val rowIcon: @Composable (Int) -> Unit = { icon ->
                Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
            }
            MenuSectionLabel(stringResource(R.string.arc_menu_this_song))
            Material3MenuGroup(
                items =
                    buildList {
                        onSleepTimer?.let { open ->
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.sleep_timer)) },
                                    icon = { rowIcon(R.drawable.bedtime) },
                                    onClick = {
                                        onDismiss()
                                        open()
                                    },
                                ),
                            )
                        }
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(if (isPinned) R.string.unpin_from_speed_dial else R.string.pin_to_speed_dial)) },
                                icon = { rowIcon(R.drawable.ic_push_pin) },
                                onClick = {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        if (isPinned) {
                                            database.speedDialDao.delete(mediaMetadata.id)
                                        } else {
                                            database.speedDialDao.insert(SpeedDialItem.fromYTItem(mediaMetadata.toYTItem()))
                                        }
                                    }
                                    onDismiss()
                                },
                            ),
                        )
                        add(dislikeMenuItem(mediaMetadata.id) { onDismiss() })
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.details)) },
                                icon = { rowIcon(R.drawable.info) },
                                onClick = {
                                    onShowDetailsDialog()
                                    onDismiss()
                                },
                            ),
                        )
                        if (isListenTogetherGuest) {
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.resync)) },
                                    icon = { rowIcon(R.drawable.replay) },
                                    onClick = {
                                        listenTogetherManager.requestSync()
                                        onDismiss()
                                    },
                                ),
                            )
                        }
                        if (!showMore) {
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.arc_menu_more)) },
                                    description = { Text(text = stringResource(R.string.arc_menu_more_desc)) },
                                    icon = { rowIcon(R.drawable.more_horiz) },
                                    onClick = { showMore = true },
                                ),
                            )
                        } else {
                            val isInLibrary = librarySong?.song?.inLibrary != null
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(if (isInLibrary) R.string.remove_from_library else R.string.add_to_library)) },
                                    icon = { rowIcon(if (isInLibrary) R.drawable.library_add_check else R.drawable.library_add) },
                                    onClick = {
                                        playerConnection.toggleLibrary()
                                        onDismiss()
                                    },
                                ),
                            )
                            if (isQueueTrigger != true) {
                                add(
                                    Material3MenuItemData(
                                        title = { Text(text = stringResource(R.string.tempo_and_pitch)) },
                                        icon = { rowIcon(R.drawable.tune) },
                                        onClick = {
                                            if (!varispeedMode) showPitchTempoDialog = true
                                            else showSpeedDialog = true
                                        },
                                    ),
                                )
                            }
                            if (mediaMetadata.album != null) {
                                add(
                                    Material3MenuItemData(
                                        title = { Text(text = stringResource(R.string.arc_album_transitions)) },
                                        description = { Text(text = io.github.imaxray.arc.arc.albumTransitionLabel(albumTransition, globalCrossfadeSeconds)) },
                                        icon = { rowIcon(R.drawable.linear_scale) },
                                        onClick = { showAlbumTransitionsDialog = true },
                                    ),
                                )
                            }
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.arc_set_artist)) },
                                    description = { Text(text = stringResource(R.string.arc_set_artist_desc)) },
                                    icon = { rowIcon(R.drawable.person) },
                                    onClick = { showSetArtistDialog = true },
                                ),
                            )
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.listen_together)) },
                                    icon = {
                                        Box {
                                            rowIcon(R.drawable.group)
                                            if (pendingSuggestions.isNotEmpty()) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier =
                                                        Modifier
                                                            .offset(x = 8.dp, y = (-6).dp)
                                                            .align(Alignment.TopEnd),
                                                ) {
                                                    Text(
                                                        text = pendingSuggestions.size.toString(),
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        navController.navigate("listen_together_from_topbar")
                                        playerBottomSheetState.collapseSoft()
                                        onDismiss()
                                    },
                                ),
                            )
                            if (!io.github.imaxray.arc.arc.isOwnFile(mediaMetadata.id)) {
                                add(
                                    Material3MenuItemData(
                                        title = { Text(text = stringResource(R.string.copy_link)) },
                                        icon = { rowIcon(R.drawable.link) },
                                        onClick = {
                                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Song Link", "https://music.youtube.com/watch?v=${mediaMetadata.id}"))
                                            Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        },
                                    ),
                                )
                            }
                            if (isQueueTrigger != true) {
                                add(
                                    Material3MenuItemData(
                                        title = { Text(text = stringResource(R.string.system_equalizer)) },
                                        icon = { rowIcon(R.drawable.graphic_eq) },
                                        onClick = {
                                            val audioSessionId = playerConnection.player.audioSessionId
                                            if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
                                                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                                                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                                                }
                                                if (intent.resolveActivity(context.packageManager) != null) {
                                                    systemEqLauncher.launch(intent)
                                                }
                                            }
                                            onDismiss()
                                        },
                                    ),
                                )
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun MenuSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = ArcType.CapsLabel,
        color = ArcPalette.Chalk.copy(alpha = 0.65f),
        modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
    )
}

private class PlayerQuickTile(
    val icon: @Composable () -> Unit,
    val label: String,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun PlayerQuickTileGrid(
    tiles: List<PlayerQuickTile>,
    liquidField: LiquidField? = null,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(io.github.imaxray.arc.arc.LocalArcCorners.current.tileDp + 2.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        tiles.chunked(2).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                row.forEach { tile ->
                    Surface(
                        onClick = tile.onClick,
                        shape = tileShape,
                        color = if (tile.selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else ArcPalette.Chalk.copy(alpha = 0.065f),
                        contentColor = if (tile.selected) MaterialTheme.colorScheme.primary else ArcPalette.Chalk,
                        border =
                            BorderStroke(
                                width = 1.dp,
                                color = if (tile.selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f) else ArcPalette.Chalk.copy(alpha = 0.12f),
                            ),
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(52.dp)
                                .liquidFloat(liquidField, seed = tile.label, weight = 0.7f)
                                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                                .tapBounce(tick = false),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            tile.icon()
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = tile.label,
                                style = ArcType.RowTitle.copy(fontSize = 14.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (row.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GoToButton(icon: Int, title: String, subtitle: String, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val tileShape = RoundedCornerShape(io.github.imaxray.arc.arc.LocalArcCorners.current.tileDp + 2.dp)
    Surface(
        onClick = onClick,
        shape = tileShape,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else ArcPalette.Chalk.copy(alpha = 0.065f),
        contentColor = if (selected) MaterialTheme.colorScheme.primary else ArcPalette.Chalk,
        border =
            BorderStroke(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f) else ArcPalette.Chalk.copy(alpha = 0.12f),
            ),
        modifier = modifier.tapBounce(tick = false),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Icon(painter = painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(text = title.uppercase(), style = ArcType.CapsLabel, color = ArcPalette.Chalk.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = subtitle,
                    style = ArcType.RowTitle.copy(fontSize = 14.sp),
                    color = if (selected) MaterialTheme.colorScheme.primary else ArcPalette.Chalk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
