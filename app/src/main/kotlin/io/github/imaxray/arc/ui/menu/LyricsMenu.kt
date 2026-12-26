/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.menu

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AiProviderKey
import io.github.imaxray.arc.constants.DeeplApiKey
import io.github.imaxray.arc.constants.OpenRouterApiKey
import io.github.imaxray.arc.constants.ShowIntervalIndicatorKey
import io.github.imaxray.arc.db.entities.LyricsEntity
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.arc.NameOffers
import io.github.imaxray.arc.lyrics.LyricsSearches
import io.github.imaxray.arc.lyrics.LyricsTranslationHelper
import io.github.imaxray.arc.lyrics.LyricsWebImportBlockedException
import io.github.imaxray.arc.lyrics.LyricsWebImporter
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.ui.component.DefaultDialog
import io.github.imaxray.arc.ui.component.ListDialog
import io.github.imaxray.arc.ui.component.LyricsPlaybackBar
import io.github.imaxray.arc.ui.component.LyricsProviderDisplayNames
import io.github.imaxray.arc.ui.component.LyricsSourcesDialog
import io.github.imaxray.arc.ui.component.LyricsStudioDialog
import io.github.imaxray.arc.ui.component.Material3MenuGroup
import io.github.imaxray.arc.ui.component.Material3MenuItemData
import io.github.imaxray.arc.ui.component.NewAction
import io.github.imaxray.arc.ui.component.NewActionGrid
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.LyricsMenuViewModel
import io.github.imaxray.arc.lyrics.LyricsSyncKind
import io.github.imaxray.arc.lyrics.LyricsUtils
import io.github.imaxray.arc.lyrics.detectLyricsSyncKind
import io.github.imaxray.arc.lyrics.readableLyricsPreview
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsMenu(
    lyricsProvider: () -> LyricsEntity?,
    songProvider: () -> SongEntity?,
    mediaMetadataProvider: () -> MediaMetadata,
    onDismiss: () -> Unit,
    onShowOffsetDialog: () -> Unit = {},
    viewModel: LyricsMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()

    val openRouterApiKey by rememberPreference(OpenRouterApiKey, "")
    val deeplApiKey by rememberPreference(DeeplApiKey, "")
    val aiProvider by rememberPreference(AiProviderKey, "OpenRouter")
    var showIntervalIndicator by rememberPreference(ShowIntervalIndicatorKey, true)

    val hasApiKey = if (aiProvider == "DeepL") deeplApiKey.isNotBlank() else openRouterApiKey.isNotBlank()

    // Observe the authoritative translation-active state from the singleton; this persists
    // correctly across menu open/close cycles and avoids the lyricsProvider() race condition.
    val hasTranslations by LyricsTranslationHelper.hasActiveTranslations.collectAsStateWithLifecycle()

    var showStudioDialog by rememberSaveable { mutableStateOf(false) }
    var studioStartInText by rememberSaveable { mutableStateOf(false) }
    var showSourcesDialog by rememberSaveable { mutableStateOf(false) }
    var showImportUrlDialog by rememberSaveable { mutableStateOf(false) }
    var draftLyrics by rememberSaveable { mutableStateOf("") }
    var draftProvider by rememberSaveable { mutableStateOf<String?>(null) }

    val currentLyricsText = lyricsProvider()?.lyrics?.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }.orEmpty()

    fun saveLyrics(text: String, providerOverride: String? = null, resetOffset: Boolean = false) {
        val metadata = mediaMetadataProvider()
        val chosenProvider = providerOverride ?: draftProvider ?: lyricsProvider()?.provider ?: "Manual"
        database.query {
            upsert(
                LyricsEntity(
                    id = metadata.id,
                    lyrics = text,
                    provider = chosenProvider,
                ),
            )
            if (resetOffset) {
                songProvider()?.let { song ->
                    if (song.lyricsOffset != 0) {
                        upsert(song.copy(lyricsOffset = 0))
                    }
                }
            }
        }
        draftProvider = null
    }

    if (showStudioDialog) {
        LyricsStudioDialog(
            title = mediaMetadataProvider().title,
            initialLyrics = draftLyrics,
            startInTextMode = studioStartInText,
            onDismiss = { showStudioDialog = false },
            onSave = { edited ->
                saveLyrics(
                    text = edited,
                    providerOverride = draftProvider ?: lyricsProvider()?.provider ?: "Manual",
                    resetOffset = detectLyricsSyncKind(edited) != LyricsSyncKind.PLAIN,
                )
            },
        )
    }

    if (showSourcesDialog) {
        LyricsSourcesDialog(onDismiss = { showSourcesDialog = false })
    }

    var showSearchDialog by rememberSaveable { mutableStateOf(false) }
    var showSearchResultDialog by rememberSaveable { mutableStateOf(false) }

    // The song the search was opened for: another one may start before a result is picked.
    var searches by rememberSaveable { mutableIntStateOf(0) }
    val searchMediaMetadata = rememberSaveable(searches) { mediaMetadataProvider() }
    val (titleField, onTitleFieldChange) =
        rememberSaveable(searches, stateSaver = TextFieldValue.Saver) {
            val song = mediaMetadataProvider()
            val named = songProvider()?.takeIf { it.id == song.id }?.title
            mutableStateOf(TextFieldValue(text = LyricsSearches.last(song.id)?.title ?: named ?: song.title))
        }
    val (artistField, onArtistFieldChange) =
        rememberSaveable(searches, stateSaver = TextFieldValue.Saver) {
            val song = mediaMetadataProvider()
            mutableStateOf(TextFieldValue(text = LyricsSearches.last(song.id)?.artist ?: song.artists.joinToString { it.name }))
        }

    val isNetworkAvailable by viewModel.isNetworkAvailable.collectAsStateWithLifecycle()

    fun launchOnlineSearch(title: String, artist: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(SearchManager.QUERY, "$artist $title lyrics")
                },
            )
        } catch (_: Exception) {
        }
    }

    if (showImportUrlDialog) {
        var urlText by rememberSaveable { mutableStateOf("") }
        var isFetching by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var wasBlocked by remember { mutableStateOf(false) }

        DefaultDialog(
            onDismiss = { if (!isFetching) showImportUrlDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.link),
                    contentDescription = null,
                )
            },
            title = { Text(stringResource(R.string.lyrics_import_from_link)) },
            buttons = {
                TextButton(
                    onClick = { showImportUrlDialog = false },
                    enabled = !isFetching,
                ) {
                    Text(stringResource(android.R.string.cancel))
                }

                Spacer(Modifier.width(8.dp))

                Button(
                    enabled = urlText.isNotBlank() && !isFetching,
                    onClick = {
                        isFetching = true
                        errorMessage = null
                        wasBlocked = false
                        scope.launch {
                            val result = LyricsWebImporter.importFromUrl(urlText)
                            isFetching = false
                            result.onSuccess { imported ->
                                draftLyrics = imported.lyrics
                                draftProvider = imported.sourceLabel
                                showImportUrlDialog = false
                                studioStartInText = false
                                showStudioDialog = true
                            }.onFailure { err ->
                                wasBlocked = err is LyricsWebImportBlockedException
                                errorMessage = if (wasBlocked) {
                                    context.getString(R.string.lyrics_import_blocked)
                                } else {
                                    context.getString(
                                        R.string.lyrics_import_failed,
                                        err.message ?: "unknown error",
                                    )
                                }
                            }
                        }
                    },
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.lyrics_import_fetching))
                    } else {
                        Text(stringResource(R.string.lyrics_import_fetch))
                    }
                }
            },
        ) {
            OutlinedTextField(
                value = urlText,
                onValueChange = {
                    urlText = it
                    errorMessage = null
                },
                singleLine = true,
                label = { Text(stringResource(R.string.lyrics_import_url_label)) },
                placeholder = { Text(stringResource(R.string.lyrics_import_url_placeholder)) },
                modifier = Modifier.fillMaxWidth(),
            )

            errorMessage?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (wasBlocked) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val target = urlText.trim().let {
                                    if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
                                }
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, target.toUri()))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.lyrics_import_open_browser))
                        }
                        FilledTonalButton(
                            onClick = {
                                draftLyrics = currentLyricsText
                                draftProvider = null
                                showImportUrlDialog = false
                                studioStartInText = true
                                showStudioDialog = true
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.edit))
                        }
                    }
                }
            }
        }
    }

    if (showSearchDialog) {
        DefaultDialog(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            onDismiss = { showSearchDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null,
                )
            },
            title = { Text(stringResource(R.string.search_lyrics)) },
            buttons = {
                TextButton(
                    onClick = { showSearchDialog = false },
                ) {
                    Text(stringResource(android.R.string.cancel))
                }

                Spacer(Modifier.width(8.dp))

                Button(
                    onClick = {
                        LyricsSearches.note(searchMediaMetadata.id, titleField.text, artistField.text)
                        viewModel.search(
                            searchMediaMetadata.id,
                            titleField.text,
                            artistField.text,
                            searchMediaMetadata.duration,
                            searchMediaMetadata.album?.title,
                        )
                        showSearchDialog = false
                        showSearchResultDialog = true

                        if (!isNetworkAvailable) {
                            Toast.makeText(context, context.getString(R.string.error_no_internet), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text(stringResource(R.string.lyrics_search_providers))
                }
            },
        ) {
            OutlinedTextField(
                value = titleField,
                onValueChange = onTitleFieldChange,
                singleLine = true,
                label = { Text(stringResource(R.string.song_title)) },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = artistField,
                onValueChange = onArtistFieldChange,
                singleLine = true,
                label = { Text(stringResource(R.string.song_artists)) },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = {
                        showSearchDialog = false
                        showImportUrlDialog = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.lyrics_import_from_link),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = {
                        showSearchDialog = false
                        launchOnlineSearch(titleField.text, artistField.text)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.search_online),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showSearchResultDialog) {
        val results by viewModel.results.collectAsStateWithLifecycle()
        val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
        var expandedItemIndex by rememberSaveable { mutableIntStateOf(-1) }

        ListDialog(
            onDismiss = {
                viewModel.cancelSearch()
                showSearchResultDialog = false
            },
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = titleField.text.ifBlank { searchMediaMetadata.title },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isLoading) {
                                stringResource(R.string.lyrics_results_searching)
                            } else {
                                stringResource(R.string.lyrics_results_count, results.size)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.cancelSearch()
                            showSearchResultDialog = false
                            showSourcesDialog = true
                        },
                    ) {
                        Text(stringResource(R.string.arc_lyrics_sources))
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            itemsIndexed(results) { index, result ->
                val syncKind = remember(result.lyrics) { detectLyricsSyncKind(result.lyrics) }
                val cleanPreview = remember(result.lyrics) { readableLyricsPreview(result.lyrics) }
                val providerLabel = LyricsProviderDisplayNames[result.providerName] ?: result.providerName
                val badgeText = when (syncKind) {
                    LyricsSyncKind.WORD_SYNCED -> stringResource(R.string.lyrics_badge_word_synced)
                    LyricsSyncKind.LINE_SYNCED -> stringResource(R.string.lyrics_badge_synced)
                    LyricsSyncKind.PLAIN -> stringResource(R.string.lyrics_badge_plain)
                }
                val badgeContainer = when (syncKind) {
                    LyricsSyncKind.WORD_SYNCED -> MaterialTheme.colorScheme.primaryContainer
                    LyricsSyncKind.LINE_SYNCED -> MaterialTheme.colorScheme.tertiaryContainer
                    LyricsSyncKind.PLAIN -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val badgeContent = when (syncKind) {
                    LyricsSyncKind.WORD_SYNCED -> MaterialTheme.colorScheme.onPrimaryContainer
                    LyricsSyncKind.LINE_SYNCED -> MaterialTheme.colorScheme.onTertiaryContainer
                    LyricsSyncKind.PLAIN -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .animateContentSize(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSearchResultDialog = false
                                onDismiss()
                                viewModel.cancelSearch()
                                val songId = searchMediaMetadata.id
                                val named = songProvider()?.takeIf { it.id == songId }?.title ?: searchMediaMetadata.title
                                NameOffers.current = titleField.text.trim().takeIf { it.isNotEmpty() && it != named }
                                    ?.let { NameOffers.Offer(songId, it) }
                                database.query {
                                    upsert(
                                        LyricsEntity(
                                            id = searchMediaMetadata.id,
                                            lyrics = result.lyrics,
                                            provider = result.providerName,
                                        ),
                                    )
                                }
                            }
                            .padding(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(bottom = 6.dp),
                            ) {
                                Text(
                                    text = providerLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = badgeContainer,
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeContent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }

                            Text(
                                text = cleanPreview.ifBlank { result.lyrics },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (index == expandedItemIndex) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        IconButton(
                            onClick = {
                                expandedItemIndex = if (expandedItemIndex == index) -1 else index
                            },
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (index == expandedItemIndex) R.drawable.expand_less else R.drawable.expand_more,
                                ),
                                contentDescription = null,
                            )
                        }
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (!isLoading && results.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.lyrics_not_found),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            viewModel.cancelSearch()
                            showSearchResultDialog = false
                            showImportUrlDialog = true
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.lyrics_import_from_link),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.cancelSearch()
                            showSearchResultDialog = false
                            launchOnlineSearch(titleField.text, artistField.text)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.search_online),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    var isChecked by remember { mutableStateOf(songProvider()?.romanizeLyrics ?: true) }
    var lyricsOffset by rememberSaveable { mutableIntStateOf(songProvider()?.lyricsOffset ?: 0) }

    LaunchedEffect(songProvider()) {
        isChecked = songProvider()?.romanizeLyrics ?: true
        lyricsOffset = songProvider()?.lyricsOffset ?: 0
    }

    val currentProviderRaw = lyricsProvider()?.provider
    val currentProviderDisplay = currentProviderRaw
        ?.takeIf { it.isNotBlank() && it != "Unknown" }
        ?.let { LyricsProviderDisplayNames[it] ?: it }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 0.dp,
            top = 0.dp,
            end = 0.dp,
            bottom = 16.dp,
        ),
    ) {
        item {
            LyricsPlaybackBar(
                title = mediaMetadataProvider().title,
                seekStepMs = 3_000L,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        item {
            NewActionGrid(
                actions = listOf(
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.edit),
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        text = stringResource(R.string.edit),
                        onClick = {
                            draftLyrics = currentLyricsText
                            draftProvider = null
                            studioStartInText = false
                            showStudioDialog = true
                        },
                    ),
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        text = stringResource(R.string.search),
                        onClick = {
                            searches++
                            showSearchDialog = true
                        },
                    ),
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.cached),
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        text = stringResource(R.string.refetch),
                        onClick = {
                            onDismiss()
                            viewModel.refetchLyrics(mediaMetadataProvider(), lyricsProvider())
                        },
                    ),
                ),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
                columns = 3,
            )
            Spacer(Modifier.height(8.dp))
        }

        item {
            Material3MenuGroup(
                items = buildList {
                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.lyrics_offset)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.fast_forward),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                onDismiss()
                                onShowOffsetDialog()
                            },
                            trailingContent = {
                                Text(
                                    text = "${if (lyricsOffset >= 0) "+" else ""}${lyricsOffset}ms",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        ),
                    )

                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.arc_lyrics_sources)) },
                            description = currentProviderDisplay?.let { provider ->
                                { Text(stringResource(R.string.lyrics_from_provider, provider)) }
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.lyrics),
                                    contentDescription = null,
                                )
                            },
                            onClick = { showSourcesDialog = true },
                        ),
                    )

                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.lyrics_import_from_link)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.link),
                                    contentDescription = null,
                                )
                            },
                            onClick = { showImportUrlDialog = true },
                        ),
                    )

                    if (currentLyricsText.isNotBlank()) {
                        add(
                            Material3MenuItemData(
                                title = { Text(stringResource(R.string.copy)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.content_copy),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    val plainLyrics =
                                        if (currentLyricsText.startsWith("[")) {
                                            LyricsUtils.parseLyrics(currentLyricsText)
                                                .joinToString("\n") { it.text }
                                        } else {
                                            currentLyricsText
                                        }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Lyrics", plainLyrics))
                                    Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                                },
                            ),
                        )
                    }

                    if (hasApiKey) {
                        add(
                            Material3MenuItemData(
                                title = { Text(stringResource(R.string.ai_lyrics_translation)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.translate),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    if (hasTranslations) {
                                        lyricsProvider()?.let { lyrics ->
                                            val clearedLyrics = LyricsTranslationHelper.clearTranslations(lyrics)
                                            database.query { upsert(clearedLyrics) }
                                            LyricsTranslationHelper.triggerClearTranslations()
                                        }
                                    } else {
                                        LyricsTranslationHelper.triggerManualTranslation()
                                    }
                                },
                                trailingContent = {
                                    Switch(
                                        checked = hasTranslations,
                                        onCheckedChange = { newCheckedState ->
                                            if (newCheckedState) {
                                                LyricsTranslationHelper.triggerManualTranslation()
                                            } else {
                                                lyricsProvider()?.let { lyrics ->
                                                    val clearedLyrics = LyricsTranslationHelper.clearTranslations(lyrics)
                                                    database.query { upsert(clearedLyrics) }
                                                    LyricsTranslationHelper.triggerClearTranslations()
                                                }
                                            }
                                        },
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (hasTranslations) R.drawable.check else R.drawable.close,
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize),
                                            )
                                        },
                                        colors = SwitchDefaults.colors(
                                            uncheckedThumbColor = MaterialTheme.colorScheme.primaryContainer,
                                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                                        ),
                                    )
                                },
                            ),
                        )
                    }

                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.show_interval_indicator)) },
                            description = { Text(stringResource(R.string.show_interval_indicator_desc)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.lyrics),
                                    contentDescription = null,
                                )
                            },
                            onClick = { showIntervalIndicator = !showIntervalIndicator },
                            trailingContent = {
                                Switch(
                                    checked = showIntervalIndicator,
                                    onCheckedChange = { showIntervalIndicator = it },
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showIntervalIndicator) R.drawable.check else R.drawable.close,
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        uncheckedThumbColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    ),
                                )
                            },
                        ),
                    )

                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.romanize_current_track)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.language_korean_latin),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                isChecked = !isChecked
                                songProvider()?.let { song ->
                                    database.query { upsert(song.copy(romanizeLyrics = isChecked)) }
                                }
                            },
                            trailingContent = {
                                Switch(
                                    checked = isChecked,
                                    onCheckedChange = { newCheckedState ->
                                        isChecked = newCheckedState
                                        songProvider()?.let { song ->
                                            database.query { upsert(song.copy(romanizeLyrics = newCheckedState)) }
                                        }
                                    },
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (isChecked) R.drawable.check else R.drawable.close,
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        uncheckedThumbColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    ),
                                )
                            },
                        ),
                    )
                },
            )
        }
    }
}
