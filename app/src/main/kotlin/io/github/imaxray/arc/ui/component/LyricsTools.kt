package io.github.imaxray.arc.ui.component

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.tapBounce
import io.github.imaxray.arc.constants.EnableBetterLyricsKey
import io.github.imaxray.arc.constants.EnableKugouKey
import io.github.imaxray.arc.constants.EnableLrcLibKey
import io.github.imaxray.arc.constants.EnableLastwaveKey
import io.github.imaxray.arc.constants.EnableLyricsPlus
import io.github.imaxray.arc.constants.EnablePaxsenixKey
import io.github.imaxray.arc.constants.EnableZemerKey
import io.github.imaxray.arc.constants.LyricsProviderOrderKey
import io.github.imaxray.arc.lyrics.LyricsProviderRegistry
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.lyrics.LyricsEffect
import io.github.imaxray.arc.lyrics.LyricsSyncKind
import io.github.imaxray.arc.lyrics.TimingBlock
import io.github.imaxray.arc.lyrics.computeUndoRewindTargetMs
import io.github.imaxray.arc.lyrics.detectLyricsSyncKind
import io.github.imaxray.arc.lyrics.formatClockPrecise
import io.github.imaxray.arc.lyrics.formatWordTimestamp
import io.github.imaxray.arc.lyrics.insertInlineTag
import io.github.imaxray.arc.lyrics.insertInstrumentalBreak
import io.github.imaxray.arc.lyrics.lyricsEdited
import io.github.imaxray.arc.lyrics.lyricsHeaderLines
import io.github.imaxray.arc.lyrics.parseTimingBlocks
import io.github.imaxray.arc.lyrics.serializeTimingBlocks
import io.github.imaxray.arc.lyrics.shouldRewindToRetryCurrentLine
import io.github.imaxray.arc.lyrics.stampLineWithTime
import io.github.imaxray.arc.lyrics.stripAllTimestamps
import io.github.imaxray.arc.lyrics.toggleLineEffectTag

private enum class LyricsEditorMode { BLOCKS, TEXT }

/**
 * Unified lyrics studio with one consistent header + playback bar across Block/Timing mode
 * (default) and raw TXT mode (for pasting or advanced markup edits).
 * While open, pauses playback at the end of the current track instead of advancing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LyricsStudioDialog(
    title: String,
    initialLyrics: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    startInTextMode: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current
    val haptics = LocalHapticFeedback.current

    // Keep the current track locked while editing so neither track-end nor crossfade advances to the next song.
    DisposableEffect(playerConnection) {
        playerConnection?.service?.setHoldCurrentTrack(true)
        onDispose {
            playerConnection?.service?.setHoldCurrentTrack(false)
        }
    }

    var mode by rememberSaveable(initialLyrics, startInTextMode) {
        mutableStateOf(
            if (startInTextMode || initialLyrics.isBlank()) LyricsEditorMode.TEXT else LyricsEditorMode.BLOCKS,
        )
    }
    var textValue by remember(initialLyrics) {
        mutableStateOf(TextFieldValue(initialLyrics))
    }
    val blocks = remember(initialLyrics) {
        mutableStateListOf<TimingBlock>().apply { addAll(parseTimingBlocks(initialLyrics)) }
    }
    var header by remember(initialLyrics) { mutableStateOf(lyricsHeaderLines(initialLyrics)) }
    var nextIndex by remember(initialLyrics) {
        val firstUntimed = blocks.indexOfFirst { it.timeMs == null }
        mutableIntStateOf(if (firstUntimed >= 0) firstUntimed else 0)
    }
    var lastStampedIndex by remember(initialLyrics) { mutableIntStateOf(-1) }
    var lastStampedWallMs by remember(initialLyrics) { mutableLongStateOf(0L) }
    var lastRetryWallMs by remember(initialLyrics) { mutableLongStateOf(0L) }
    var selectedIndices by remember(initialLyrics) { mutableStateOf<Set<Int>>(emptySet()) }
    var armedEffect by rememberSaveable { mutableStateOf(LyricsEffect.SHOUT) }
    var showEffectPicker by remember { mutableStateOf(false) }
    var editingLineIndex by remember { mutableStateOf<Int?>(null) }
    var showEffectsGuide by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    // what "Start over" cleared, until the next stamp, so the button can undo it
    var startOverBackup by remember(initialLyrics) { mutableStateOf<List<TimingBlock>?>(null) }

    var livePositionMs by remember {
        mutableLongStateOf(runCatching { playerConnection?.player?.currentPosition ?: 0L }.getOrDefault(0L))
    }
    val listState = rememberLazyListState()

    val timedCount = blocks.count { !it.isBreak && it.timeMs != null }
    val totalLines = blocks.count { !it.isBreak }
    val lineCount = remember(textValue.text) { textValue.text.lines().count { it.isNotBlank() } }
    val syncKind = remember(textValue.text) { detectLyricsSyncKind(textValue.text) }

    LaunchedEffect(nextIndex, blocks.size, mode) {
        if (mode == LyricsEditorMode.BLOCKS && selectedIndices.isEmpty() && blocks.isNotEmpty() && nextIndex in blocks.indices) {
            listState.animateScrollToItem((nextIndex - 1).coerceAtLeast(0))
        }
    }

    fun switchMode(target: LyricsEditorMode) {
        if (target == mode) return
        startOverBackup = null
        if (target == LyricsEditorMode.TEXT) {
            val serialized = serializeTimingBlocks(blocks, header)
            textValue = TextFieldValue(serialized, TextRange(serialized.length))
            selectedIndices = emptySet()
        } else {
            val parsed = parseTimingBlocks(textValue.text)
            header = lyricsHeaderLines(textValue.text)
            blocks.clear()
            blocks.addAll(parsed)
            val firstUntimed = blocks.indexOfFirst { it.timeMs == null }
            nextIndex = if (firstUntimed >= 0) firstUntimed else 0
            lastStampedIndex = -1
            selectedIndices = emptySet()
        }
        mode = target
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun currentSerializedLyrics(): String =
        if (mode == LyricsEditorMode.BLOCKS) serializeTimingBlocks(blocks, header) else textValue.text

    fun requestClose() {
        if (lyricsEdited(initialLyrics, currentSerializedLyrics())) confirmDiscard = true else onDismiss()
    }

    fun applyTextEdit(transform: (String, Int) -> Pair<String, Int>) {
        val (updated, newCursor) = transform(textValue.text, textValue.selection.start)
        textValue = TextFieldValue(updated, TextRange(newCursor.coerceIn(0, updated.length)))
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun stampNext() {
        if (nextIndex !in blocks.indices) return
        val nowMs = runCatching { playerConnection?.player?.currentPosition ?: livePositionMs }.getOrDefault(livePositionMs)
        blocks[nextIndex] = blocks[nextIndex].copy(timeMs = nowMs, freshlyStamped = true)
        startOverBackup = null
        lastStampedIndex = nextIndex
        lastStampedWallMs = SystemClock.elapsedRealtime()
        lastRetryWallMs = 0L
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        nextIndex = (nextIndex + 1).coerceAtMost(blocks.size)
    }

    fun undoLast() {
        if (blocks.isEmpty()) return
        val wallNow = SystemClock.elapsedRealtime()
        val nowMs = runCatching { playerConnection?.player?.currentPosition ?: livePositionMs }.getOrDefault(livePositionMs)
        val msSinceStamp = if (lastStampedWallMs > 0L) wallNow - lastStampedWallMs else Long.MAX_VALUE
        val justRetried = lastRetryWallMs > 0L && (wallNow - lastRetryWallMs) < 2_500L

        if (shouldRewindToRetryCurrentLine(blocks, nextIndex, nowMs, lastStampedIndex, msSinceStamp, justRetried)) {
            // User missed the upcoming verse/line intro: rewind to the last checkpoint without losing previous lines.
            val rewindTarget = computeUndoRewindTargetMs(blocks, nextIndex, blocks.getOrNull(nextIndex)?.timeMs, nowMs)
            playerConnection?.seekTo(rewindTarget)
            livePositionMs = rewindTarget
            lastRetryWallMs = wallNow
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            return
        }

        if (nextIndex <= 0) return
        val prev = (nextIndex - 1).coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val undoneTime = blocks[prev].timeMs
        val rewindTarget = computeUndoRewindTargetMs(blocks, prev, undoneTime, nowMs)
        if (blocks[prev].isBreak) {
            blocks.removeAt(prev)
        } else {
            // Preserve the line's original reference timestamp so the user keeps their visual cue.
            blocks[prev] = blocks[prev].withUndoRestored()
        }
        nextIndex = prev
        lastStampedIndex = -1
        lastRetryWallMs = wallNow
        playerConnection?.seekTo(rewindTarget)
        livePositionMs = rewindTarget
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun insertBreak() {
        val nowMs = runCatching { playerConnection?.player?.currentPosition ?: livePositionMs }.getOrDefault(livePositionMs)
        val insertAt = nextIndex.coerceIn(0, blocks.size)
        blocks.add(insertAt, TimingBlock(text = "", timeMs = nowMs, isBreak = true, originalTimeMs = null, freshlyStamped = true))
        lastStampedIndex = insertAt
        lastStampedWallMs = SystemClock.elapsedRealtime()
        lastRetryWallMs = 0L
        nextIndex = (insertAt + 1).coerceAtMost(blocks.size)
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun activeEffectTargetIndex(): Int? {
        if (blocks.isEmpty()) return null
        val candidate = when {
            lastStampedIndex in blocks.indices && !blocks[lastStampedIndex].isBreak -> lastStampedIndex
            nextIndex in blocks.indices && !blocks[nextIndex].isBreak -> nextIndex
            (nextIndex - 1) in blocks.indices && !blocks[nextIndex - 1].isBreak -> nextIndex - 1
            else -> null
        }
        return candidate
    }

    fun applyArmedEffectToTarget(effect: LyricsEffect = armedEffect) {
        val target = activeEffectTargetIndex() ?: return
        blocks[target] = blocks[target].withEffectToggled(effect)
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    fun toggleEffectOnSelection(effect: LyricsEffect) {
        val targets = selectedIndices.filter { it in blocks.indices && !blocks[it].isBreak }
        if (targets.isEmpty()) return
        val allHave = targets.all { effect in blocks[it].effects() }
        targets.forEach { idx ->
            blocks[idx] = blocks[idx].withEffectSet(effect, enabled = !allHave)
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun shiftSelectedTimes(deltaMs: Long) {
        val targets = selectedIndices.filter { it in blocks.indices }
        if (targets.isEmpty()) return
        targets.forEach { idx ->
            blocks[idx] = blocks[idx].withTimeShifted(deltaMs)
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    if (showEffectPicker) {
        AlertDialog(
            onDismissRequest = { showEffectPicker = false },
            title = { Text(stringResource(R.string.lyrics_effect_picker_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Row 1: Vocal emphasis styles (Shout / Ad-lib)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EffectPreviewCard(
                            effect = LyricsEffect.SHOUT,
                            selected = armedEffect == LyricsEffect.SHOUT,
                            onClick = {
                                armedEffect = LyricsEffect.SHOUT
                                showEffectPicker = false
                                applyArmedEffectToTarget(LyricsEffect.SHOUT)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        EffectPreviewCard(
                            effect = LyricsEffect.BG,
                            selected = armedEffect == LyricsEffect.BG,
                            onClick = {
                                armedEffect = LyricsEffect.BG
                                showEffectPicker = false
                                applyArmedEffectToTarget(LyricsEffect.BG)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Row 2: Singer alignment styles (Left / Center / Right)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EffectPreviewCard(
                            effect = LyricsEffect.V1,
                            selected = armedEffect == LyricsEffect.V1,
                            onClick = {
                                armedEffect = LyricsEffect.V1
                                showEffectPicker = false
                                applyArmedEffectToTarget(LyricsEffect.V1)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        EffectPreviewCard(
                            effect = LyricsEffect.ALL,
                            selected = armedEffect == LyricsEffect.ALL,
                            onClick = {
                                armedEffect = LyricsEffect.ALL
                                showEffectPicker = false
                                applyArmedEffectToTarget(LyricsEffect.ALL)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        EffectPreviewCard(
                            effect = LyricsEffect.V2,
                            selected = armedEffect == LyricsEffect.V2,
                            onClick = {
                                armedEffect = LyricsEffect.V2
                                showEffectPicker = false
                                applyArmedEffectToTarget(LyricsEffect.V2)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        onClick = {
                            val target = activeEffectTargetIndex()
                            if (target != null) {
                                blocks[target] = blocks[target].withEffectsCleared()
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            showEffectPicker = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.lyrics_clear_effects))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEffectPicker = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    editingLineIndex?.takeIf { it in blocks.indices }?.let { idx ->
        var lineDraft by remember(idx) { mutableStateOf(blocks[idx].displayText()) }
        AlertDialog(
            onDismissRequest = { editingLineIndex = null },
            title = { Text(stringResource(R.string.lyrics_edit_line)) },
            text = {
                OutlinedTextField(
                    value = lineDraft,
                    onValueChange = { lineDraft = it },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            dismissButton = {
                TextButton(onClick = { editingLineIndex = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (lineDraft.isBlank()) {
                            blocks.removeAt(idx)
                            selectedIndices = emptySet()
                            nextIndex = nextIndex.coerceIn(0, blocks.size)
                        } else {
                            blocks[idx] = blocks[idx].withTextReplaced(lineDraft)
                        }
                        editingLineIndex = null
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.lyrics_discard_changes)) },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.lyrics_keep_editing))
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.arc_dial_discard))
                }
            },
        )
    }

    Dialog(
        onDismissRequest = ::requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    // Consistent header across both Blocks and TXT modes so the switch never moves.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title.ifBlank { stringResource(R.string.lyrics_editor_title) },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val statsText = if (mode == LyricsEditorMode.BLOCKS) {
                                stringResource(R.string.lyrics_time_progress, timedCount, totalLines)
                            } else {
                                when (syncKind) {
                                    LyricsSyncKind.WORD_SYNCED -> stringResource(R.string.lyrics_editor_stats_word_synced, lineCount)
                                    LyricsSyncKind.LINE_SYNCED -> stringResource(R.string.lyrics_editor_stats_synced, lineCount)
                                    LyricsSyncKind.PLAIN -> stringResource(R.string.lyrics_editor_stats_plain, lineCount)
                                }
                            }
                            Text(
                                text = statsText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                switchMode(
                                    if (mode == LyricsEditorMode.BLOCKS) LyricsEditorMode.TEXT else LyricsEditorMode.BLOCKS,
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .width(76.dp)
                                .height(36.dp),
                        ) {
                            AnimatedContent(
                                targetState = mode,
                                transitionSpec = {
                                    val dir = if (targetState == LyricsEditorMode.TEXT) 1 else -1
                                    (slideInVertically(tween(180)) { dir * it / 2 } + fadeIn(tween(180))) togetherWith
                                        (slideOutVertically(tween(140)) { -dir * it / 2 } + fadeOut(tween(140)))
                                },
                                label = "lyricsModeToggle",
                            ) { currentMode ->
                                Text(
                                    text = stringResource(
                                        if (currentMode == LyricsEditorMode.BLOCKS) R.string.lyrics_mode_text else R.string.lyrics_mode_blocks,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        TextButton(
                            onClick = ::requestClose,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(stringResource(android.R.string.cancel))
                        }

                        Button(
                            onClick = {
                                onSave(currentSerializedLyrics())
                                onDismiss()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(stringResource(R.string.save))
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    LyricsPlaybackBar(
                        seekStepMs = 3_000L,
                        preciseClock = true,
                        showScrubber = true,
                        onPositionUpdate = { livePositionMs = it },
                    )

                    Spacer(Modifier.height(8.dp))

                    when (mode) {
                        LyricsEditorMode.BLOCKS -> {
                            if (blocks.isEmpty()) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = stringResource(R.string.lyrics_blocks_empty_hint),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        FilledTonalButton(onClick = { switchMode(LyricsEditorMode.TEXT) }) {
                                            Text(stringResource(R.string.lyrics_mode_text))
                                        }
                                    }
                                }
                            } else {
                                val inSelectionMode = selectedIndices.isNotEmpty()
                                if (inSelectionMode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lyrics_select_count, selectedIndices.size),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        CompactChip(
                                            label = stringResource(R.string.lyrics_select_before),
                                            onClick = {
                                                val anchor = selectedIndices.minOrNull() ?: return@CompactChip
                                                selectedIndices = (0..anchor).toSet()
                                            },
                                        )
                                        CompactChip(
                                            label = stringResource(R.string.lyrics_select_after),
                                            onClick = {
                                                val anchor = selectedIndices.maxOrNull() ?: return@CompactChip
                                                selectedIndices = (anchor..blocks.lastIndex).toSet()
                                            },
                                        )
                                        CompactChip(
                                            label = stringResource(R.string.lyrics_select_all),
                                            onClick = { selectedIndices = blocks.indices.toSet() },
                                        )
                                        IconButton(
                                            onClick = { selectedIndices = emptySet() },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.close),
                                                contentDescription = stringResource(R.string.close),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                } else if (timedCount > 0 || startOverBackup != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 4.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lyrics_effect_hold_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        TextButton(
                                            onClick = {
                                                val backup = startOverBackup
                                                if (backup != null) {
                                                    blocks.clear()
                                                    blocks.addAll(backup)
                                                    nextIndex = blocks.indexOfFirst { it.timeMs == null }.let { if (it >= 0) it else 0 }
                                                    startOverBackup = null
                                                } else {
                                                    startOverBackup = blocks.toList()
                                                    for (i in blocks.indices) {
                                                        if (!blocks[i].isBreak) blocks[i] = blocks[i].copy(timeMs = null)
                                                    }
                                                    blocks.removeAll { it.isBreak }
                                                    nextIndex = 0
                                                }
                                                lastStampedIndex = -1
                                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier.height(28.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.replay),
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(if (startOverBackup != null) R.string.undo else R.string.lyrics_time_restart),
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }

                                LazyColumn(
                                    state = listState,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                    itemsIndexed(blocks) { index, block ->
                                        val isSelected = index in selectedIndices
                                        val isNext = !inSelectionMode && index == nextIndex
                                        val isJustTimed = !inSelectionMode && index == lastStampedIndex
                                        val activeEffects = block.effects()
                                        val containerColor = when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                            isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            isJustTimed -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                        val border = when {
                                            isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                            isNext -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                            else -> null
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = containerColor,
                                            border = border,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .combinedClickable(
                                                    onClick = {
                                                        if (inSelectionMode) {
                                                            selectedIndices = if (isSelected) {
                                                                selectedIndices - index
                                                            } else {
                                                                selectedIndices + index
                                                            }
                                                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                        } else {
                                                            nextIndex = index
                                                            lastStampedIndex = -1
                                                            block.timeMs?.let { ts ->
                                                                val seekTarget = (ts - 1500L).coerceAtLeast(0L)
                                                                playerConnection?.seekTo(seekTarget)
                                                                livePositionMs = seekTarget
                                                            }
                                                        }
                                                    },
                                                    onLongClick = {
                                                        selectedIndices = if (isSelected) {
                                                            selectedIndices - index
                                                        } else {
                                                            selectedIndices + index
                                                        }
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                ),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                            ) {
                                                Text(
                                                    text = block.timeMs?.let { formatClockPrecise(it) } ?: "--:--.--",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontFeatureSettings = "tnum",
                                                        fontWeight = if (block.freshlyStamped) FontWeight.Bold else FontWeight.Normal,
                                                    ),
                                                    color = when {
                                                        block.timeMs != null && block.freshlyStamped -> MaterialTheme.colorScheme.primary
                                                        block.timeMs != null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.68f)
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                    },
                                                    modifier = Modifier.width(76.dp),
                                                )

                                                Spacer(Modifier.width(12.dp))

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (block.isBreak) {
                                                            stringResource(R.string.lyrics_time_instrumental)
                                                        } else {
                                                            block.displayText().ifBlank { block.text }
                                                        },
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = if (isNext || isSelected) FontWeight.Bold else FontWeight.Normal,
                                                            fontStyle = if (block.isBreak || LyricsEffect.BG in activeEffects) FontStyle.Italic else FontStyle.Normal,
                                                        ),
                                                        color = if (isNext || isSelected) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else if (block.isBreak) {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (activeEffects.isNotEmpty()) {
                                                        Spacer(Modifier.height(4.dp))
                                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            activeEffects.forEach { fx ->
                                                                Surface(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                                                ) {
                                                                    Text(
                                                                        text = effectShortName(fx),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }

                                                if (inSelectionMode) {
                                                    // Keep a fixed trailing slot across all rows so toggling a checkmark never wraps lyric text.
                                                    Spacer(Modifier.width(8.dp))
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier.size(20.dp),
                                                    ) {
                                                        if (isSelected) {
                                                            Icon(
                                                                painter = painterResource(R.drawable.check),
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(16.dp)
                                                                    .border(
                                                                        1.5.dp,
                                                                        MaterialTheme.colorScheme.outlineVariant,
                                                                        androidx.compose.foundation.shape.CircleShape,
                                                                    ),
                                                            )
                                                        }
                                                    }
                                                } else if (isNext) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.lyrics_sync_next_label),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimary,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                if (inSelectionMode) {
                                    // Batch operations for multi-selected blocks: delay shift + mass effects + edit single line.
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                            ) {
                                                EffectToolChip("-500ms", onClick = { shiftSelectedTimes(-500L) })
                                                EffectToolChip("-100ms", onClick = { shiftSelectedTimes(-100L) })
                                                EffectToolChip("+100ms", onClick = { shiftSelectedTimes(100L) })
                                                EffectToolChip("+500ms", onClick = { shiftSelectedTimes(500L) })
                                                val singleIdx = selectedIndices.singleOrNull()?.takeIf { it in blocks.indices && !blocks[it].isBreak }
                                                if (singleIdx != null) {
                                                    EffectToolChip(
                                                        label = stringResource(R.string.lyrics_edit_line),
                                                        accent = true,
                                                        onClick = { editingLineIndex = singleIdx },
                                                    )
                                                }
                                                EffectToolChip(
                                                    label = stringResource(R.string.lyrics_clear_times),
                                                    onClick = {
                                                        val toRemove = mutableListOf<Int>()
                                                        selectedIndices.sorted().forEach { idx ->
                                                            if (idx in blocks.indices) {
                                                                if (blocks[idx].isBreak) {
                                                                    toRemove += idx
                                                                } else {
                                                                    blocks[idx] = blocks[idx].copy(timeMs = null)
                                                                }
                                                            }
                                                        }
                                                        toRemove.asReversed().forEach { blocks.removeAt(it) }
                                                        if (toRemove.isNotEmpty()) {
                                                            selectedIndices = emptySet()
                                                            nextIndex = nextIndex.coerceIn(0, blocks.size)
                                                        }
                                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                    },
                                                )
                                            }

                                            val selectedNonBreaks = selectedIndices.filter { it in blocks.indices && !blocks[it].isBreak }
                                            if (selectedNonBreaks.isNotEmpty()) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                ) {
                                                    LyricsEffect.entries.forEach { fx ->
                                                        val allActive = selectedNonBreaks.all { fx in blocks[it].effects() }
                                                        EffectToolChip(
                                                            label = effectDisplayName(fx),
                                                            accent = allActive,
                                                            onClick = { toggleEffectOnSelection(fx) },
                                                        )
                                                    }
                                                    EffectToolChip(
                                                        label = stringResource(R.string.lyrics_clear_effects),
                                                        onClick = {
                                                            selectedNonBreaks.forEach { idx ->
                                                                blocks[idx] = blocks[idx].withEffectsCleared()
                                                            }
                                                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    val upcomingBlock = blocks.getOrNull(nextIndex)
                                    val isFinished = upcomingBlock == null

                                    Button(
                                        onClick = { if (!isFinished) stampNext() },
                                        enabled = !isFinished,
                                        shape = RoundedCornerShape(20.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                                        modifier = Modifier
                                            .tapBounce()
                                            .fillMaxWidth()
                                            .height(78.dp),
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = if (isFinished) {
                                                    stringResource(R.string.lyrics_time_done)
                                                } else {
                                                    stringResource(R.string.lyrics_time_tap_next)
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                            )
                                            if (upcomingBlock != null) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = if (upcomingBlock.isBreak) {
                                                        stringResource(R.string.lyrics_time_instrumental)
                                                    } else {
                                                        upcomingBlock.displayText().ifBlank { upcomingBlock.text }
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        OutlinedButton(
                                            onClick = ::undoLast,
                                            enabled = nextIndex > 0 || livePositionMs > 500L,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.undo),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = stringResource(R.string.lyrics_time_undo),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = ::insertBreak,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.add),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = stringResource(R.string.lyrics_time_break),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        val targetHasArmed = activeEffectTargetIndex()?.let {
                                            armedEffect in blocks[it].effects()
                                        } == true
                                        Surface(
                                            shape = RoundedCornerShape(22.dp),
                                            color = if (targetHasArmed) {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (targetHasArmed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                            modifier = Modifier
                                                .weight(1.15f)
                                                .height(44.dp)
                                                .clip(RoundedCornerShape(22.dp))
                                                .combinedClickable(
                                                    onClick = { applyArmedEffectToTarget() },
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        showEffectPicker = true
                                                    },
                                                ),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 10.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.tune),
                                                    contentDescription = null,
                                                    tint = if (targetHasArmed) {
                                                        MaterialTheme.colorScheme.onTertiaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = effectShortName(armedEffect),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (targetHasArmed) {
                                                        MaterialTheme.colorScheme.onTertiaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        LyricsEditorMode.TEXT -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            ) {
                                EffectToolChip(
                                    label = stringResource(R.string.lyrics_editor_stamp_time),
                                    accent = true,
                                    onClick = { applyTextEdit { t, c -> stampLineWithTime(t, c, livePositionMs) } },
                                )
                                EffectToolChip(
                                    label = stringResource(R.string.lyrics_editor_word_time),
                                    onClick = { applyTextEdit { t, c -> insertInlineTag(t, c, formatWordTimestamp(livePositionMs)) } },
                                )
                                LyricsEffect.entries.forEach { fx ->
                                    EffectToolChip(
                                        label = effectDisplayName(fx),
                                        onClick = { applyTextEdit { t, c -> toggleLineEffectTag(t, c, fx.tag) } },
                                    )
                                }
                                EffectToolChip(
                                    label = stringResource(R.string.lyrics_editor_effect_break),
                                    onClick = { applyTextEdit { t, c -> insertInstrumentalBreak(t, c, livePositionMs) } },
                                )
                                EffectToolChip(
                                    label = stringResource(R.string.lyrics_editor_strip_times),
                                    onClick = {
                                        val stripped = stripAllTimestamps(textValue.text)
                                        textValue = TextFieldValue(stripped, TextRange(0))
                                    },
                                )
                                FilterChip(
                                    selected = showEffectsGuide,
                                    onClick = { showEffectsGuide = !showEffectsGuide },
                                    label = { Text(stringResource(R.string.lyrics_editor_effects_guide)) },
                                )
                            }

                            AnimatedVisibility(visible = showEffectsGuide) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_time))
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_word))
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_shout))
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_bg))
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_agents))
                                        GuideLine(stringResource(R.string.lyrics_editor_guide_break))
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            OutlinedTextField(
                                value = textValue,
                                onValueChange = { textValue = it },
                                placeholder = { Text(stringResource(R.string.lyrics_editor_placeholder)) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 22.sp,
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun effectDisplayName(effect: LyricsEffect): String = when (effect) {
    LyricsEffect.SHOUT -> stringResource(R.string.lyrics_editor_effect_shout)
    LyricsEffect.BG -> stringResource(R.string.lyrics_editor_effect_bg)
    LyricsEffect.V1 -> stringResource(R.string.lyrics_editor_effect_v1)
    LyricsEffect.V2 -> stringResource(R.string.lyrics_editor_effect_v2)
    LyricsEffect.ALL -> stringResource(R.string.lyrics_editor_effect_all)
}

@Composable
private fun effectShortName(effect: LyricsEffect): String = when (effect) {
    LyricsEffect.SHOUT -> stringResource(R.string.lyrics_editor_effect_shout)
    LyricsEffect.BG -> stringResource(R.string.lyrics_editor_effect_bg)
    LyricsEffect.V1 -> "V1"
    LyricsEffect.V2 -> "V2"
    LyricsEffect.ALL -> stringResource(R.string.lyrics_editor_effect_all)
}

@Composable
private fun EffectPreviewCard(
    effect: LyricsEffect,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val onContainer = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val accentBar = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.height(78.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Box(
                contentAlignment = when (effect) {
                    LyricsEffect.V1 -> Alignment.CenterStart
                    LyricsEffect.V2 -> Alignment.CenterEnd
                    else -> Alignment.Center
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (effect) {
                    LyricsEffect.SHOUT -> {
                        Text(
                            text = "WAKE UP!",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                            ),
                            color = onContainer,
                            maxLines = 1,
                        )
                    }
                    LyricsEffect.BG -> {
                        Text(
                            text = "(yeah, oh)",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontStyle = FontStyle.Italic,
                            ),
                            color = onContainer.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                    LyricsEffect.V1 -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accentBar),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Lead",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = onContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    LyricsEffect.V2 -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Duet",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = onContainer,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accentBar),
                            )
                        }
                    }
                    LyricsEffect.ALL -> {
                        Text(
                            text = "Chorus",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = onContainer,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }

            Text(
                text = effectDisplayName(effect),
                style = MaterialTheme.typography.labelSmall,
                color = onContainer.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompactChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun EffectToolChip(
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun GuideLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

val LyricsProviderDisplayNames = mapOf(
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

/** Sources whose terms ask for a link next to the credit. */
val LyricsProviderLinks = mapOf("Lastwave" to "clashgram.org")

/**
 * Shared provider priority & enable/disable dialog, usable directly from the Lyrics Menu
 * as well as Settings -> Content.
 */
@Composable
fun LyricsSourcesDialog(
    onDismiss: () -> Unit,
) {
    val (enableZemer, onEnableZemerChange) = rememberPreference(key = EnableZemerKey, defaultValue = true)
    val (enableLastwave, onEnableLastwaveChange) = rememberPreference(key = EnableLastwaveKey, defaultValue = true)
    val (enableKugou, onEnableKugouChange) = rememberPreference(key = EnableKugouKey, defaultValue = true)
    val (enableLrclib, onEnableLrclibChange) = rememberPreference(key = EnableLrcLibKey, defaultValue = true)
    val (enableBetterLyrics, onEnableBetterLyricsChange) = rememberPreference(key = EnableBetterLyricsKey, defaultValue = true)
    val (enablePaxsenix, onEnablePaxsenixChange) = rememberPreference(key = EnablePaxsenixKey, defaultValue = true)
    val (enableLyricsPlus, onEnableLyricsPlusChange) = rememberPreference(key = EnableLyricsPlus, defaultValue = true)
    val (lyricsProviderOrder, onLyricsProviderOrderChange) = rememberPreference(
        key = LyricsProviderOrderKey,
        defaultValue = LyricsProviderRegistry.serializeProviderOrder(LyricsProviderRegistry.getDefaultProviderOrder()),
    )

    val providerSwitches = mapOf(
        "LrcLib" to (enableLrclib to onEnableLrclibChange),
        "KuGou" to (enableKugou to onEnableKugouChange),
        "BetterLyrics" to (enableBetterLyrics to onEnableBetterLyricsChange),
        "Paxsenix" to (enablePaxsenix to onEnablePaxsenixChange),
        "LyricsPlus" to (enableLyricsPlus to onEnableLyricsPlusChange),
        "Lastwave" to (enableLastwave to onEnableLastwaveChange),
        "Zemer" to (enableZemer to onEnableZemerChange),
    )

    val providerDescriptions = mapOf(
        "BetterLyrics" to stringResource(R.string.lyrics_provider_desc_better),
        "Lastwave" to stringResource(R.string.lyrics_provider_desc_lastwave),
        "LrcLib" to stringResource(R.string.lyrics_provider_desc_lrclib),
        "Paxsenix" to stringResource(R.string.lyrics_provider_desc_paxsenix),
        "KuGou" to stringResource(R.string.lyrics_provider_desc_kugou),
        "LyricsPlus" to stringResource(R.string.lyrics_provider_desc_lyricsplus),
        "Zemer" to stringResource(R.string.lyrics_provider_desc_zemer),
        "YouTubeSubtitle" to stringResource(R.string.lyrics_provider_desc_yt_sub),
        "YouTube" to stringResource(R.string.lyrics_provider_desc_yt),
    )

    val providerOrder = LyricsProviderRegistry.deserializeProviderOrder(lyricsProviderOrder)
    val lyricsIcon = painterResource(R.drawable.lyrics)
    val draggableItems = remember { mutableStateListOf<DraggableLyricsProviderItem>() }

    LaunchedEffect(providerOrder) {
        draggableItems.clear()
        draggableItems.addAll(
            providerOrder.filter { it in providerSwitches }.map {
                DraggableLyricsProviderItem(
                    id = it,
                    name = LyricsProviderDisplayNames[it] ?: it,
                    icon = lyricsIcon,
                    description = providerDescriptions[it],
                )
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.arc_lyrics_sources)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp),
            ) {
                Text(
                    stringResource(R.string.lyrics_provider_priority_desc),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DraggableLyricsProviderList(
                    items = draggableItems,
                    onItemsReordered = { items ->
                        // YouTube sources stay last: they are the unsynced fallback
                        onLyricsProviderOrderChange(
                            LyricsProviderRegistry.serializeProviderOrder(
                                items.map { it.id } + providerOrder.filter { it !in providerSwitches },
                            ),
                        )
                    },
                    trailing = { item ->
                        providerSwitches[item.id]?.let { (on, set) ->
                            ArcSwitch(checked = on, onCheckedChange = set)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
    )
}
