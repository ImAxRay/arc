package io.github.imaxray.arc.ui.utils

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.ArcSlider
import io.github.imaxray.arc.arc.tapBounce
import io.github.imaxray.arc.db.entities.LyricsEntity
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.ui.component.LyricsPlaybackBar
import io.github.imaxray.arc.ui.component.LyricsStudioDialog
import io.github.imaxray.arc.lyrics.LyricsUtils
import io.github.imaxray.arc.lyrics.formatClockPrecise

private const val SLIDER_MAX_OFFSET = 60_000
private const val MAX_OFFSET = 600_000

/** Shared signal so the live lyrics view shifts its anchor upward into the open space above the offset sheet. */
object LyricsSyncState {
    var offsetDialogOpen by mutableStateOf(false)
}

@Composable
fun ShowOffsetDialog(
    songProvider: () -> SongEntity?,
    onOpenTiming: (() -> Unit)? = null,
) {
    DisposableEffect(Unit) {
        LyricsSyncState.offsetDialogOpen = true
        onDispose { LyricsSyncState.offsetDialogOpen = false }
    }
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val haptics = LocalHapticFeedback.current
    val song = songProvider()
    var lyricsOffset by rememberSaveable { mutableIntStateOf(song?.lyricsOffset ?: 0) }
    var textFieldValue by rememberSaveable { mutableStateOf(lyricsOffset.toString()) }
    var livePositionMs by remember {
        mutableLongStateOf(runCatching { playerConnection?.player?.currentPosition ?: 0L }.getOrDefault(0L))
    }

    LaunchedEffect(song?.id) {
        song?.let {
            lyricsOffset = it.lyricsOffset
            textFieldValue = lyricsOffset.toString()
        }
    }

    LaunchedEffect(lyricsOffset) {
        songProvider()?.let { current ->
            if (current.lyricsOffset != lyricsOffset) {
                database.query {
                    upsert(current.copy(lyricsOffset = lyricsOffset))
                }
            }
        }
    }

    val lyricsEntity by remember(database, song?.id) { database.lyrics(song?.id) }.collectAsStateWithLifecycle(initialValue = null)
    val lines = remember(lyricsEntity?.lyrics) {
        lyricsEntity?.lyrics?.let { LyricsUtils.parseLyrics(it) }.orEmpty()
            .filter { it.text.isNotBlank() && it.time > 0 && !it.isBackground }
    }
    var showStudioDialog by rememberSaveable { mutableStateOf(false) }

    if (showStudioDialog && song != null) {
        LyricsStudioDialog(
            title = song.title,
            initialLyrics = lyricsEntity?.lyrics?.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }.orEmpty(),
            onDismiss = { showStudioDialog = false },
            onSave = { timed ->
                database.query {
                    upsert(LyricsEntity(id = song.id, lyrics = timed, provider = "Manual"))
                    upsert(song.copy(lyricsOffset = 0))
                }
                lyricsOffset = 0
                textFieldValue = "0"
            },
        )
    }

    fun updateOffset(newValue: Int) {
        val clamped = newValue.coerceIn(-MAX_OFFSET, MAX_OFFSET)
        lyricsOffset = clamped
        textFieldValue = clamped.toString()
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                painter = painterResource(R.drawable.fast_forward),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.lyrics_offset),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            // Keep Reset button permanently laid out so toggling offset never shifts sheet height
            IconButton(
                onClick = { updateOffset(0) },
                enabled = lyricsOffset != 0,
                modifier = Modifier.alpha(if (lyricsOffset != 0) 1f else 0.3f),
            ) {
                Icon(
                    painter = painterResource(R.drawable.replay),
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.reset),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        LyricsPlaybackBar(
            seekStepMs = 3_000L,
            preciseClock = true,
            showScrubber = true,
            onPositionUpdate = { livePositionMs = it },
        )

        Spacer(Modifier.height(12.dp))

        if (lines.isNotEmpty()) {
            LiveSyncPreviewAndTap(
                lines = lines,
                livePositionMs = livePositionMs,
                offsetMs = lyricsOffset,
                onApplyOffset = { nextOffset ->
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    updateOffset(nextOffset)
                },
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.lyrics_sync_not_synced_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextField(
                value = textFieldValue,
                onValueChange = { newText ->
                    val sanitized = newText.filter {
                        it.isDigit() || (it == '-' && newText.indexOf('-') == 0)
                    }
                    val limited = if (sanitized.startsWith('-')) sanitized.take(7) else sanitized.take(6)
                    textFieldValue = limited

                    when {
                        limited.isEmpty() -> {
                            lyricsOffset = 0
                            textFieldValue = "0"
                        }
                        limited == "-" -> Unit
                        else -> {
                            limited.toIntOrNull()?.let { parsedValue ->
                                val clampedValue = parsedValue.coerceIn(-MAX_OFFSET, MAX_OFFSET)
                                lyricsOffset = clampedValue
                                if (parsedValue != clampedValue || (clampedValue == 0 && limited.startsWith('-'))) {
                                    textFieldValue = clampedValue.toString()
                                }
                            }
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                modifier = Modifier.widthIn(min = 104.dp, max = 144.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = MaterialTheme.colorScheme.error,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
            )

            Spacer(Modifier.width(4.dp))

            Text(
                text = "ms",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = { updateOffset(lyricsOffset - 50) }) {
                Icon(
                    painter = painterResource(R.drawable.remove),
                    contentDescription = "-50ms",
                )
            }

            ArcSlider(
                value = lyricsOffset.coerceIn(-SLIDER_MAX_OFFSET, SLIDER_MAX_OFFSET).toFloat(),
                onValueChange = { newValue ->
                    val rounded = (newValue / 50f).toInt() * 50
                    updateOffset(rounded)
                },
                valueRange = -SLIDER_MAX_OFFSET.toFloat()..SLIDER_MAX_OFFSET.toFloat(),
                modifier = Modifier.weight(1f),
            )

            IconButton(onClick = { updateOffset(lyricsOffset + 50) }) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = "+50ms",
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 44.dp),
        ) {
            Text(
                text = "-${SLIDER_MAX_OFFSET / 1000}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "+${SLIDER_MAX_OFFSET / 1000}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (song != null) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = {
                    if (onOpenTiming != null) {
                        onOpenTiming()
                    } else {
                        showStudioDialog = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.timer),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.lyrics_time_individual))
            }
        }
    }
}

/**
 * Fixed-height live preview (current active line + next upcoming phrase) paired with a
 * tap-to-sync button that locks the offset the instant the user hears the target phrase.
 */
@Composable
private fun LiveSyncPreviewAndTap(
    lines: List<io.github.imaxray.arc.lyrics.LyricsEntry>,
    livePositionMs: Long,
    offsetMs: Int,
    onApplyOffset: (Int) -> Unit,
) {
    val effectivePos = livePositionMs + offsetMs
    val activeIdx = remember(lines, effectivePos) {
        lines.indexOfLast { it.time <= effectivePos }
    }
    val nextLiveIdx = (activeIdx + 1).takeIf { it in lines.indices }

    var manualTarget by remember(lines) { mutableStateOf<Int?>(null) }
    val autoTarget = remember(lines, effectivePos) {
        lines.indexOfFirst { it.time > effectivePos + 800L }.takeIf { it >= 0 } ?: lines.lastIndex
    }
    val targetIdx = (manualTarget ?: autoTarget).coerceIn(0, lines.lastIndex)
    val targetLine = lines[targetIdx]

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.lyrics_sync_now_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(38.dp),
                )
                Text(
                    text = lines.getOrNull(activeIdx)?.text ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 22.dp),
            ) {
                Text(
                    text = stringResource(R.string.lyrics_sync_next_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(38.dp),
                )
                Text(
                    text = nextLiveIdx?.let { lines[it].text } ?: stringResource(R.string.lyrics_sync_waiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.lyrics_tap_sync_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = formatClockPrecise(targetLine.time),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.primary,
        )
    }

    Spacer(Modifier.height(6.dp))

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .tapBounce()
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable {
                onApplyOffset((targetLine.time - livePositionMs).toInt())
                manualTarget = (targetIdx + 1).coerceAtMost(lines.lastIndex)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = targetLine.text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextButton(
            onClick = { manualTarget = (targetIdx - 1).coerceAtLeast(0) },
            enabled = targetIdx > 0,
        ) {
            Text(stringResource(R.string.lyrics_sync_earlier))
        }
        TextButton(
            onClick = { manualTarget = null },
            enabled = manualTarget != null,
        ) {
            Text(stringResource(R.string.lyrics_sync_auto))
        }
        TextButton(
            onClick = { manualTarget = (targetIdx + 1).coerceAtMost(lines.lastIndex) },
            enabled = targetIdx < lines.lastIndex,
        ) {
            Text(stringResource(R.string.lyrics_sync_later))
        }
    }
}
