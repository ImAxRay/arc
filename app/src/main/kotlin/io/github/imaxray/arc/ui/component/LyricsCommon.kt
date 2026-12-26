/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.lyrics.LyricsEntry

sealed class LyricsListItem {
    data class Line(val index: Int, val entry: LyricsEntry) : LyricsListItem()
    data class Indicator(
        val afterLineIndex: Int,
        val gapMs: Long,
        val gapStartMs: Long,
        val gapEndMs: Long,
        val nextAgent: String?
    ) : LyricsListItem()
}

/**
 * Maps a raw [lines] index to the anchor item in [items]. Blank LRC separator lines with short gaps
 * are omitted from [items], so falling back to the preceding visible item keeps the scroll in place
 * instead of snapping back to index 0 (the top of the lyrics).
 */
internal fun resolveActiveLyricsListIndex(items: List<LyricsListItem>, lineIndex: Int): Int {
    if (items.isEmpty()) return 0
    val exact =
        items.indexOfFirst {
            (it is LyricsListItem.Line && it.index == lineIndex) ||
                (it is LyricsListItem.Indicator && it.afterLineIndex == lineIndex)
        }
    if (exact != -1) return exact
    val preceding =
        items.indexOfLast {
            when (it) {
                is LyricsListItem.Line -> it.index < lineIndex
                is LyricsListItem.Indicator -> it.afterLineIndex < lineIndex
            }
        }
    return preceding.coerceAtLeast(0)
}

/**
 * Returns `(startMs, endMs, nextListIndex)` for passive lyric drift from [activeListIndex] to the
 * next visible non-background item in [items], skipping blank lines omitted from [items].
 */
internal fun resolveLyricsDriftTarget(
    items: List<LyricsListItem>,
    activeListIndex: Int,
): Triple<Long, Long, Int>? {
    val current = items.getOrNull(activeListIndex) ?: return null
    val currentLineIndex = (current as? LyricsListItem.Line)?.index
    val startMs =
        when (current) {
            is LyricsListItem.Line -> current.entry.time
            is LyricsListItem.Indicator -> current.gapStartMs
        }
    val nextListIndex =
        (activeListIndex + 1 until items.size).firstOrNull { idx ->
            when (val item = items[idx]) {
                is LyricsListItem.Line -> !item.entry.isBackground
                is LyricsListItem.Indicator -> item.afterLineIndex != currentLineIndex
            }
        } ?: return null
    val endMs =
        when (val next = items[nextListIndex]) {
            is LyricsListItem.Line -> next.entry.time
            is LyricsListItem.Indicator -> next.gapStartMs
        }
    return Triple(startMs, endMs, nextListIndex)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IntervalIndicator(
    gapStartMs: Long,
    gapEndMs: Long,
    currentPositionMs: () -> Long,
    visible: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val alpha = remember { Animatable(0f) }
    val rowHeightPx = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            rowHeightPx.animateTo(1f, tween(200))
            alpha.animateTo(1f, tween(200))
        } else {
            alpha.animateTo(0f, tween(200))
            rowHeightPx.animateTo(0f, tween(200))
        }
    }

    val density = LocalDensity.current
    val targetHeightDp = 72.dp

    // read while drawing: the position changes every frame
    val progress = {
        if (gapEndMs > gapStartMs) {
            ((currentPositionMs() - gapStartMs).toFloat() / (gapEndMs - gapStartMs).toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    Box(
        modifier = modifier
            .height(targetHeightDp * rowHeightPx.value)
            .padding(top = 16.dp * rowHeightPx.value)
            .graphicsLayer {
                this.alpha = alpha.value
                this.clip = true
            },
        contentAlignment = Alignment.Center
    ) {
        CircularWavyProgressIndicator(
            progress = progress,
            modifier = Modifier
                .size(36.dp)
                .alpha(alpha.value),
            color = color,
            trackColor = color.copy(alpha = 0.2f),
        )
    }
}
