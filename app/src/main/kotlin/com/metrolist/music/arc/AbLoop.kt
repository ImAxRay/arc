package com.metrolist.music.arc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.R
import com.metrolist.music.utils.makeTimeString

const val MIN_AB_LOOP_MS = 500L

enum class LoopDot { A, B }

data class LoopSection(
    val mediaId: String,
    val pointAMs: Long,
    val pointBMs: Long? = null,
    val snapToBeat: Boolean = true,
    val isCapturingReverse: Boolean = false,
) {
    val startMs: Long
        get() = if (pointBMs != null) minOf(pointAMs, pointBMs) else pointAMs

    val endMs: Long?
        get() = pointBMs?.let { maxOf(pointAMs, it) }

    val isReversed: Boolean
        get() = pointBMs != null && pointBMs <= pointAMs - MIN_AB_LOOP_MS

    val isActive: Boolean
        get() = endMs != null && endMs!! >= startMs + MIN_AB_LOOP_MS
}

@Composable
fun abLoopLabel(loop: LoopSection?): String =
    when {
        loop == null -> stringResource(R.string.arc_ab_loop_off)
        loop.isCapturingReverse -> "Reversing…"
        loop.isReversed -> stringResource(R.string.arc_ab_loop_reversed, makeTimeString(loop.pointAMs), makeTimeString(loop.pointBMs!!))
        loop.pointBMs != null -> stringResource(R.string.arc_ab_loop_range, makeTimeString(loop.startMs), makeTimeString(loop.endMs!!))
        else -> stringResource(R.string.arc_ab_loop_a_only, makeTimeString(loop.pointAMs))
    }

fun formatPreciseTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val tenths = (safe % 1000L) / 100L
    return "${makeTimeString(safe)}.$tenths"
}

@Composable
fun AbLoopChip(
    loop: LoopSection,
    onTap: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg =
        if (loop.isReversed) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f)
        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
    val fg =
        if (loop.isReversed) MaterialTheme.colorScheme.onTertiaryContainer
        else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        contentColor = fg,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(onClick = onTap)
                .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        ) {
            Icon(
                painter = painterResource(if (loop.isReversed) R.drawable.replay else R.drawable.repeat_one),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = abLoopLabel(loop),
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = stringResource(R.string.arc_ab_loop_clear),
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onClear)
                    .padding(3.dp),
            )
        }
    }
}

/**
 * Floating "bag" of draggable A and B dots opened by holding the Repeat toggle.
 * Users can drag A or B straight onto the Arc progress line, tap to drop at the playhead,
 * nudge by ±50ms to align seamlessly with bars, or toggle beat-onset snapping.
 */
@Composable
fun AbLoopDotBag(
    visible: Boolean,
    loop: LoopSection?,
    selectedDot: LoopDot,
    onSelectDot: (LoopDot) -> Unit,
    onTapDot: (LoopDot) -> Unit,
    onDragStart: (LoopDot, Offset) -> Unit,
    onDragMove: (LoopDot, Offset) -> Unit,
    onDragEnd: (LoopDot, Offset) -> Unit,
    onNudge: (LoopDot, Long) -> Unit,
    onToggleBeatSnap: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // composed only while open, so it registers after the player's own Back and wins
    if (visible) BackHandler(onBack = onDismiss)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.88f),
        exit = fadeOut() + scaleOut(targetScale = 0.88f),
        modifier = modifier,
    ) {
        val snapOn = loop?.snapToBeat ?: true
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DraggableDotToken(
                        dot = LoopDot.A,
                        timeText = loop?.let { formatPreciseTime(it.pointAMs) },
                        active = loop != null,
                        selected = selectedDot == LoopDot.A,
                        color = MaterialTheme.colorScheme.primary,
                        onColor = MaterialTheme.colorScheme.onPrimary,
                        onTap = {
                            onSelectDot(LoopDot.A)
                            onTapDot(LoopDot.A)
                        },
                        onDragStart = { onSelectDot(LoopDot.A); onDragStart(LoopDot.A, it) },
                        onDragMove = { onDragMove(LoopDot.A, it) },
                        onDragEnd = { onDragEnd(LoopDot.A, it) },
                    )
                    DraggableDotToken(
                        dot = LoopDot.B,
                        timeText = loop?.pointBMs?.let(::formatPreciseTime),
                        active = loop?.pointBMs != null,
                        selected = selectedDot == LoopDot.B,
                        color = if (loop?.isReversed == true) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        onColor = if (loop?.isReversed == true) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSecondary,
                        onTap = {
                            onSelectDot(LoopDot.B)
                            onTapDot(LoopDot.B)
                        },
                        onDragStart = { onSelectDot(LoopDot.B); onDragStart(LoopDot.B, it) },
                        onDragMove = { onDragMove(LoopDot.B, it) },
                        onDragEnd = { onDragEnd(LoopDot.B, it) },
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (snapOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (snapOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onToggleBeatSnap),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.graphic_eq),
                                contentDescription = stringResource(R.string.arc_ab_loop_beat_snap),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (loop != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onClear),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.arc_ab_loop_clear),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onDismiss),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (loop != null) {
                    val hasSelected = selectedDot == LoopDot.A || loop.pointBMs != null
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NudgePill("-50ms", enabled = hasSelected) { onNudge(selectedDot, -50L) }
                        Text(
                            text = "${selectedDot.name} · ${if (snapOn) stringResource(R.string.arc_ab_loop_beat_snap) else "Free"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        NudgePill("+50ms", enabled = hasSelected) { onNudge(selectedDot, 50L) }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.arc_ab_loop_bag_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NudgePill(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (enabled) 1f else 0.4f),
        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.4f),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun DraggableDotToken(
    dot: LoopDot,
    timeText: String?,
    active: Boolean,
    selected: Boolean,
    color: Color,
    onColor: Color,
    onTap: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val latestTap by rememberUpdatedState(onTap)
    val latestStart by rememberUpdatedState(onDragStart)
    val latestMove by rememberUpdatedState(onDragMove)
    val latestEnd by rememberUpdatedState(onDragEnd)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .onGloballyPositioned { rootPos = it.positionInRoot() }
            .pointerInput(dot) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var dragging = false
                    var lastGlobal = rootPos + down.position
                    drag(down.id) { change ->
                        lastGlobal = rootPos + change.position
                        if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            latestStart(lastGlobal)
                        }
                        if (dragging) {
                            change.consume()
                            latestMove(lastGlobal)
                        }
                    }
                    if (dragging) {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        latestEnd(lastGlobal)
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        latestTap()
                    }
                }
            },
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) color else color.copy(alpha = 0.22f),
            contentColor = if (active) onColor else color,
            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = dot.name,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                )
            }
        }
        if (timeText != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun AbLoopDialog(
    durationMs: Long,
    currentPositionMs: Long,
    currentLoop: LoopSection?,
    onSetA: (Long) -> Unit,
    onSetB: (Long) -> Unit,
    onSetRange: (Long, Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(MIN_AB_LOOP_MS + 1000L)
    var aFrac by remember(currentLoop?.pointAMs, safeDuration) {
        mutableFloatStateOf(((currentLoop?.pointAMs ?: currentPositionMs).toFloat() / safeDuration).coerceIn(0f, 1f))
    }
    var bFrac by remember(currentLoop?.pointBMs, safeDuration) {
        val defaultEnd = currentLoop?.pointBMs ?: (currentPositionMs + 15_000L).coerceAtMost(safeDuration)
        mutableFloatStateOf((defaultEnd.toFloat() / safeDuration).coerceIn(0f, 1f))
    }
    val pointAMs = (aFrac * safeDuration).toLong().coerceIn(0L, safeDuration)
    val pointBMs = (bFrac * safeDuration).toLong().coerceIn(0L, safeDuration)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.arc_ab_loop)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.arc_ab_loop_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilledTonalButton(
                        onClick = { onSetA(currentPositionMs.coerceIn(0L, safeDuration)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.arc_ab_loop_set_a), maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            onSetB(currentPositionMs.coerceIn(0L, safeDuration))
                            onDismiss()
                        },
                        enabled = currentLoop != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.arc_ab_loop_set_b), maxLines = 1)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.arc_ab_loop_point_a), style = MaterialTheme.typography.labelMedium)
                    Text(formatPreciseTime(pointAMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                ArcSlider(
                    value = aFrac,
                    onValueChange = { aFrac = it },
                    valueRange = 0f..1f,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = if (pointBMs < pointAMs) "${stringResource(R.string.arc_ab_loop_point_b)} ↺" else stringResource(R.string.arc_ab_loop_point_b),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(formatPreciseTime(pointBMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                ArcSlider(
                    value = bFrac,
                    onValueChange = { bFrac = it },
                    valueRange = 0f..1f,
                )
                if (currentLoop != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            onClear()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.arc_ab_loop_clear))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSetRange(pointAMs, pointBMs)
                    onDismiss()
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
