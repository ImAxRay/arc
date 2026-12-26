/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.library

import io.github.imaxray.arc.arc.LocalPageColumns
import io.github.imaxray.arc.arc.columnRows
import io.github.imaxray.arc.models.toMediaMetadata
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import io.github.imaxray.arc.ui.menu.SelectionSongMenu
import io.github.imaxray.arc.arc.selectableSong
import io.github.imaxray.arc.arc.DeviceMusic
import io.github.imaxray.arc.arc.rememberSongSelection
import io.github.imaxray.arc.arc.SongSelectionBar
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.CONTENT_TYPE_HEADER
import io.github.imaxray.arc.constants.CONTENT_TYPE_SONG
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.SongFilter
import io.github.imaxray.arc.constants.SongFilterKey
import io.github.imaxray.arc.constants.SongSortDescendingKey
import io.github.imaxray.arc.constants.SongSortType
import io.github.imaxray.arc.arc.LengthFilterChip
import io.github.imaxray.arc.arc.byLength
import androidx.compose.runtime.produceState
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.arc.SongTriage
import io.github.imaxray.arc.arc.TriageBanner
import io.github.imaxray.arc.arc.ArcDeviceGroupKey
import io.github.imaxray.arc.arc.DeviceGroup
import io.github.imaxray.arc.arc.sizeBand
import io.github.imaxray.arc.arc.ListSectionHeader
import io.github.imaxray.arc.arc.listRail
import io.github.imaxray.arc.arc.railClearance
import io.github.imaxray.arc.arc.rememberSongSections
import io.github.imaxray.arc.library.ListRow
import io.github.imaxray.arc.library.ListSections
import io.github.imaxray.arc.library.Sectioned
import io.github.imaxray.arc.arc.WarmVisibleSongs
import io.github.imaxray.arc.constants.SongSortTypeKey
import io.github.imaxray.arc.constants.YtmSyncKey
import io.github.imaxray.arc.extensions.fileNameAndSize
import io.github.imaxray.arc.extensions.matchesNormalizedQuery
import io.github.imaxray.arc.extensions.normalizeForSearch
import io.github.imaxray.arc.extensions.toMediaItem
import io.github.imaxray.arc.playback.queues.ListQueue
import io.github.imaxray.arc.ui.component.ChipsRow
import io.github.imaxray.arc.ui.component.withoutEmpty
import io.github.imaxray.arc.ui.component.CountSearchHeader
import io.github.imaxray.arc.ui.component.arcChipColors
import androidx.compose.foundation.shape.CircleShape
import io.github.imaxray.arc.ui.component.DefaultDialog
import io.github.imaxray.arc.ui.component.HideOnScrollFAB
import io.github.imaxray.arc.ui.component.ScrollToTopButton
import io.github.imaxray.arc.ui.component.LibrarySearchEmptyPlaceholder
import io.github.imaxray.arc.ui.component.LocalMenuState
import io.github.imaxray.arc.ui.component.SongListItem
import io.github.imaxray.arc.ui.component.SortHeader
import io.github.imaxray.arc.ui.menu.SongMenu
import io.github.imaxray.arc.ui.utils.isScrollingUp
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import androidx.datastore.preferences.core.intPreferencesKey
import io.github.imaxray.arc.viewmodels.LibrarySongsViewModel
import timber.log.Timber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibrarySongsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibrarySongsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val uploadUnsupportedFormatStr = stringResource(R.string.upload_unsupported_format)
    val uploadFileTooLargeStr = stringResource(R.string.upload_file_too_large)
    val uploadFailedStr = stringResource(R.string.upload_failed)
    val uploadCompleteStr = stringResource(R.string.upload_complete)
    val queueAllSongsStr = stringResource(R.string.queue_all_songs)
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            SongSortTypeKey,
            SongSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)

    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    val lengthRule by rememberPreference(io.github.imaxray.arc.arc.ArcSongLengthKey, 0)

    val loadedSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val songs = loadedSongs.orEmpty()
    val newEntries by io.github.imaxray.arc.arc.NewSongs.entries.collectAsStateWithLifecycle()
    val unread = remember(newEntries) { io.github.imaxray.arc.arc.NewSongs.unread(newEntries) }
    val dotted = remember(newEntries) { io.github.imaxray.arc.arc.NewSongs.dotted(newEntries) }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val debouncedSearchQuery by viewModel.debouncedSearchQuery.collectAsStateWithLifecycle()
    val normalizedQuery = remember(debouncedSearchQuery) { debouncedSearchQuery.normalizeForSearch() }

    var filter by rememberEnumPreference(SongFilterKey, SongFilter.LIBRARY)

    val filled by viewModel.filledFilters.collectAsStateWithLifecycle()
    // Without access to the phone's files nobody knows whether there are any, and this chip is what asks for it.
    val filledFilters = if (DeviceMusic.hasAccess(context)) filled else filled + SongFilter.DEVICE

    // Upload state
    var showUploadDialog by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var currentUploadIndex by remember { mutableIntStateOf(0) }
    var totalUploads by remember { mutableIntStateOf(0) }
    var currentFileName by remember { mutableStateOf("") }
    var isUploading by remember { mutableStateOf(false) }
    var uploadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val deviceAccessLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.syncDeviceSongs()
        }
    LaunchedEffect(filter, dotted) {
        if (filter == SongFilter.RECENT && dotted) {
            withContext(Dispatchers.IO) { io.github.imaxray.arc.arc.NewSongs.checkAll(context) }
        }
    }
    LaunchedEffect(filter) {
        if (filter == SongFilter.DEVICE) {
            if (DeviceMusic.hasAccess(context)) viewModel.syncDeviceSongs() else deviceAccessLauncher.launch(DeviceMusic.permission)
        }
        if (filter == SongFilter.DRIVE) viewModel.syncDriveSongs()
        if (filter == SongFilter.UNTITLED) viewModel.syncUntitledSongs()
    }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris: List<Uri> ->
            if (uris.isNotEmpty()) {
                uris.forEach { uri ->
                    try {
                        val takeFlags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                    } catch (e: SecurityException) {
                        Timber.w(e, "Could not take persistable permission")
                    }
                }
                uploadJob =
                    scope.launch {
                        isUploading = true
                        showUploadDialog = true
                        totalUploads = uris.size
                        var successCount = 0

                        uris.forEachIndexed { index, uri ->
                            currentUploadIndex = index + 1
                            uploadProgress = 0f

                            try {
                                val (fileName, contentLength) =
                                    withContext(Dispatchers.IO) {
                                        context.contentResolver.fileNameAndSize(uri)
                                    }
                                currentFileName = fileName

                                if (fileName.substringAfterLast('.', "").lowercase() !in YouTube.SUPPORTED_UPLOAD_TYPES) {
                                    Toast.makeText(context, uploadUnsupportedFormatStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }
                                if (contentLength >= YouTube.MAX_UPLOAD_SIZE) {
                                    Toast.makeText(context, uploadFileTooLargeStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }
                                if (contentLength <= 0) {
                                    Toast.makeText(context, uploadFailedStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }

                                val result =
                                    YouTube.uploadSong(
                                        filename = fileName,
                                        contentLength = contentLength,
                                        content = { checkNotNull(context.contentResolver.openInputStream(uri)) },
                                        onProgress = { progress -> uploadProgress = progress },
                                    )

                                if (result.getOrThrow()) successCount++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast
                                    .makeText(
                                        context,
                                        uploadFailedStr + ": ${e.message}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }
                        }

                        isUploading = false

                        if (successCount > 0) {
                            // Show completion briefly
                            uploadProgress = 1f
                            currentFileName = uploadCompleteStr
                            kotlinx.coroutines.delay(1000)

                            // Show toast on main thread
                            withContext(Dispatchers.Main) {
                                Toast
                                    .makeText(
                                        context,
                                        uploadCompleteStr,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }

                            showUploadDialog = false

                            // Refresh uploaded songs
                            viewModel.syncUploadedSongs()
                        } else {
                            showUploadDialog = false
                        }
                    }
            }
        }

    LaunchedEffect(Unit) {
        if (ytmSync) {
            when (filter) {
                SongFilter.LIBRARY -> viewModel.syncLibrarySongs()
                SongFilter.UPLOADED -> viewModel.syncUploadedSongs()
                else -> return@LaunchedEffect
            }
        }
    }

    val lazyListState = rememberLazyListState()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsStateWithLifecycle()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            lazyListState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val searchable by viewModel.searchableSongs.collectAsStateWithLifecycle()
    val searching = normalizedQuery.isNotBlank()
    // a search looks through all the user's songs, past the chip and the length rule
    val filteredSongs =
        remember(searching, searchable, songs, hideExplicit, normalizedQuery, lengthRule) {
            (if (searching) searchable else songs)
                .let { list -> if (hideExplicit) list.filter { !it.song.explicit } else list }
                .filter { song ->
                    val artistNames = song.artists.map { it.name }.toTypedArray()
                    matchesNormalizedQuery(normalizedQuery, song.song.title, song.album?.title, *artistNames)
                }.let { if (searching) it else it.byLength(lengthRule) }
        }
    // The last count for this chip stands in while its songs load, so the header never reads 0 on the way in.
    var savedCount by androidx.compose.runtime.key(filter) { rememberPreference(intPreferencesKey("arcSongCount_${filter.name}"), -1) }
    val loaded = loadedSongs != null
    val shownCount = if (loaded || searching || savedCount < 0) filteredSongs.size else savedCount
    LaunchedEffect(loaded, searching, filteredSongs.size) {
        if (loaded && !searching && savedCount != filteredSongs.size) savedCount = filteredSongs.size
    }

    // Upload progress dialog
    if (showUploadDialog) {
        DefaultDialog(
            onDismiss = {
                if (isUploading) {
                    uploadJob?.cancel()
                    isUploading = false
                }
                showUploadDialog = false
            },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.upload),
                    contentDescription = null,
                )
            },
            title = { Text(stringResource(R.string.uploading)) },
            buttons = {
                TextButton(
                    onClick = {
                        if (isUploading) {
                            uploadJob?.cancel()
                            isUploading = false
                        }
                        showUploadDialog = false
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            Text(
                text = stringResource(R.string.upload_progress, currentUploadIndex, totalUploads),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = currentFileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { uploadProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val selection = rememberSongSelection()
    val database = LocalDatabase.current
    val ownFiles = filter == SongFilter.DEVICE || filter == SongFilter.DRIVE
    val sortCounts by produceState(0 to 0, filter, songs) {
        value = if (ownFiles) SongTriage.unsorted(context, database).size to SongTriage.leftOut(context, database).size else 0 to 0
    }
    val (toSort, leftOut) = sortCounts
    val (groupName, onGroupChange) = rememberPreference(ArcDeviceGroupKey, "")
    val group = if (filter == SongFilter.DEVICE) DeviceGroup.entries.firstOrNull { it.name == groupName } else null
    val facts by produceState(emptyMap<String, DeviceMusic.Facts>(), group != null, songs) {
        value = if (group != null) withContext(Dispatchers.IO) { DeviceMusic.facts(context) } else emptyMap()
    }
    val pageColumns = LocalPageColumns.current
    val sectioned = when {
        searching -> remember(filteredSongs) { Sectioned.plain(filteredSongs) }
        filter == SongFilter.RECENT -> remember(filteredSongs, newEntries) {
            ListSections.byDate(filteredSongs, java.time.LocalDate.now(), java.util.Locale.getDefault(), "—") { song ->
                newEntries[song.id]?.seen?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime() }
            }
        }
        group != null -> remember(filteredSongs, group, facts) {
            when (group) {
                DeviceGroup.FOLDER -> ListSections.by(filteredSongs.sortedBy { facts[it.id]?.folder.orEmpty().lowercase() }, { facts[it.id]?.folder ?: "—" }, { it }, { it.take(3) })
                DeviceGroup.FORMAT -> ListSections.by(filteredSongs.sortedBy { facts[it.id]?.format.orEmpty() }, { facts[it.id]?.format ?: "—" }, { it }, { it.take(4) })
                DeviceGroup.SIZE -> ListSections.by(filteredSongs.sortedByDescending { facts[it.id]?.bytes ?: 0L }, { sizeBand(facts[it.id]?.bytes ?: 0L) }, { it }, { it.removeSuffix(" +").substringBefore(" MB").substringBefore('–') })
            }
        }
        else -> rememberSongSections(
            filteredSongs,
            sortType,
            sortDescending,
            date = { if (filter == SongFilter.DOWNLOADED || filter == SongFilter.UPLOADED) it.song.dateDownload else it.song.inLibrary },
            song = { it },
        )
    }
    val shownSongs = sectioned.items
    var groupMenu by remember { mutableStateOf(false) }
    val lines = remember(sectioned, pageColumns) { sectioned.lines(pageColumns) }
    WarmVisibleSongs(lazyListState, all = remember(shownSongs) { shownSongs.map { it.id } }) { index ->
        val row = index as Int - (lazyListState.layoutInfo.totalItemsCount - lines.size)
        (lines.getOrNull(row)?.firstOrNull() as? ListRow.Item)?.value?.id
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        val listInsets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
        LazyColumn(
            state = lazyListState,
            contentPadding = listInsets,
            modifier = Modifier.listRail(lazyListState, listInsets, sectioned),
        ) {
            item(
                key = "filter",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                Row {
                    Spacer(Modifier.width(12.dp))
                    FilterChip(
                        label = { Text(stringResource(R.string.songs)) },
                        selected = true,
                        colors = arcChipColors(),
                        onClick = onDeselect,
                        border = null,
                        shape = CircleShape,
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = "",
                            )
                        },
                    )
                    ChipsRow(
                        chips =
                            listOf(
                                SongFilter.LIBRARY to stringResource(R.string.filter_library),
                                SongFilter.UPLOADED to stringResource(R.string.filter_uploaded),
                                SongFilter.DOWNLOADED to stringResource(R.string.filter_downloaded),
                                SongFilter.RECENT to stringResource(R.string.filter_recent),
                                SongFilter.DEVICE to stringResource(R.string.filter_on_device),
                                SongFilter.DRIVE to stringResource(R.string.arc_drive),
                                SongFilter.UNTITLED to stringResource(R.string.arc_untitled),
                            ).withoutEmpty(filledFilters, filter),
                        currentValue = filter,
                        onValueUpdate = {
                            filter = if (filter == it) SongFilter.LIBRARY else it
                        },
                        marked = if (dotted) setOf(SongFilter.RECENT) else emptySet(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(
                key = "count",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                CountSearchHeader(
                    count = shownCount,
                    label = pluralStringResource(R.plurals.arc_song_word, shownCount),
                    isSearchActive = isSearchActive,
                    searchQuery = searchQuery,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onOpen = { isSearchActive = true },
                    onBack = {
                        isSearchActive = false
                        viewModel.updateSearchQuery("")
                    },
                    keyboardController = keyboardController,
                ) {
                    if (filter != SongFilter.UPLOADED && filteredSongs.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                playerConnection.playQueue(
                                    ListQueue(title = queueAllSongsStr, items = filteredSongs.shuffled().map { it.toMediaItem() }),
                                )
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.shuffle),
                                contentDescription = stringResource(R.string.shuffle),
                            )
                        }
                    }
                }
            }

            item(
                key = "header",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp),
                ) {
                    SortHeader(
                        sortType = sortType,
                        sortDescending = sortDescending,
                        onSortTypeChange = onSortTypeChange,
                        onSortDescendingChange = onSortDescendingChange,
                        sortTypeText = { sortType ->
                            when (sortType) {
                                SongSortType.CREATE_DATE -> R.string.sort_by_create_date
                                SongSortType.NAME -> R.string.sort_by_name
                                SongSortType.ARTIST -> R.string.sort_by_artist
                                SongSortType.PLAY_TIME -> R.string.sort_by_play_time
                            }
                        },
                    )

                    LengthFilterChip(Modifier.padding(start = 8.dp))

                    if (filter == SongFilter.DEVICE) {
                        Box {
                            FilterChip(
                                selected = group != null,
                                onClick = { groupMenu = true },
                                colors = arcChipColors(),
                                border = null,
                                shape = CircleShape,
                                label = { Text(group?.let { stringResource(it.label) } ?: stringResource(R.string.arc_group)) },
                                modifier = Modifier.padding(start = 8.dp),
                            )
                            androidx.compose.material3.DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(R.string.arc_group_none)) },
                                    onClick = { onGroupChange(""); groupMenu = false },
                                )
                                DeviceGroup.entries.forEach { g ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(stringResource(g.label)) },
                                        onClick = { onGroupChange(g.name); groupMenu = false },
                                    )
                                }
                            }
                        }
                    }

                }
            }

            if (toSort > 0 || leftOut > 0) {
                item(key = "triage", contentType = CONTENT_TYPE_HEADER) {
                    TriageBanner(
                        count = toSort,
                        leftOut = leftOut,
                        onClick = { navController.navigate("arc/triage") },
                        onLeftOut = { navController.navigate("arc/left_out") },
                    )
                }
            }

            if (filteredSongs.isEmpty() && searchQuery.isNotBlank()) {
                item(
                    key = "empty_search_result",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    LibrarySearchEmptyPlaceholder(modifier = Modifier.animateItem())
                }
            }

            columnRows(
                sectioned,
                pageColumns,
                key = { row -> when (row) { is ListRow.Header -> "section_${row.section.start}_${row.section.name}"; is ListRow.Item -> "${row.value.id}_${row.index}" } },
                contentType = { row -> if (row is ListRow.Header) CONTENT_TYPE_HEADER else CONTENT_TYPE_SONG },
            ) { row ->
                if (row is ListRow.Header) {
                    ListSectionHeader(row.section.name, Modifier.railClearance(sectioned).animateItem())
                    return@columnRows
                }
                val song = (row as ListRow.Item).value
                val index = row.index
                SongListItem(
                    song = song,
                    showInLibraryIcon = true,
                    isActive = song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    showLikedIcon = true,
                    showDownloadIcon = filter != SongFilter.DOWNLOADED,
                    trailingContent = {
                        IconButton(
                            onClick = {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .railClearance(sectioned)
                            .fillMaxWidth()
                            .background(
                                when {
                                    song.id in selection.ids -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                    song.id in unread -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                },
                            )
                            .selectableSong(song.id, selection) {
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = queueAllSongsStr,
                                            items = shownSongs.map { it.toMediaItem() },
                                            startIndex = index,
                                        ),
                                    )
                                }
                            }.animateItem(),
                )
            }
        }

        // Uploading has no other place to live, so it keeps the floating button; shuffle sits in the header.
        HideOnScrollFAB(
            visible = !selection.active && filter == SongFilter.UPLOADED,
            lazyListState = lazyListState,
            icon = R.drawable.upload,
            onClick = {
                filePickerLauncher.launch(
                    arrayOf(
                        "audio/mpeg",
                        "audio/mp4",
                        "audio/x-m4a",
                        "audio/flac",
                        "audio/ogg",
                        "audio/x-ms-wma",
                    ),
                )
            },
        )
        ScrollToTopButton(lazyListState, visible = !selection.active, raised = filter == SongFilter.UPLOADED)

        SongSelectionBar(
            selection = selection,
            ownFiles = ownFiles,
            all = { filteredSongs.map { it.id } },
            picked = { filteredSongs.filter { it.id in selection.ids }.map { it.toMediaMetadata() } },
            onMore = {
                menuState.show {
                    SelectionSongMenu(
                        songSelection = filteredSongs.filter { it.id in selection.ids },
                        onDismiss = menuState::dismiss,
                        clearAction = selection::clear,
                        compact = true,
                    )
                }
            },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)),
        )
    }
}
