package io.github.imaxray.arc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.ArcSlider
import io.github.imaxray.arc.arc.tapBounce
import io.github.imaxray.arc.lyrics.formatClockPrecise
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

/**
 * Compact inline playback control bar so users can pause, resume, nudge back/forward,
 * or scrub the current track directly from the lyrics menu, offset sync sheet, timer, or editor.
 */
@Composable
fun LyricsPlaybackBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    seekStepMs: Long = 3_000L,
    preciseClock: Boolean = false,
    showScrubber: Boolean = false,
    onPositionUpdate: ((Long) -> Unit)? = null,
    trailingAction: (@Composable (positionMs: Long) -> Unit)? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()
    val castHandler = playerConnection.service.castConnectionHandler
    val isCasting by castHandler?.isCasting?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }

    var positionMs by remember { mutableLongStateOf(runCatching { playerConnection.player.currentPosition }.getOrDefault(0L)) }
    var durationMs by remember { mutableLongStateOf(runCatching { playerConnection.player.duration }.getOrDefault(C.TIME_UNSET)) }
    var scrubbingPosition by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(playerConnection, isPlaying) {
        while (isActive) {
            val pos = runCatching { playerConnection.player.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
            val dur = runCatching { playerConnection.player.duration }.getOrDefault(C.TIME_UNSET)
            positionMs = pos
            durationMs = dur
            onPositionUpdate?.invoke(pos)
            delay(if (isPlaying) 50L else 220L)
        }
    }

    val displayedPos = scrubbingPosition ?: positionMs
    val stepSeconds = (seekStepMs / 1000L).coerceAtLeast(1L)

    fun seekBy(deltaMs: Long) {
        if (isGuest) return
        val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (positionMs + deltaMs).coerceIn(0L, maxDur)
        playerConnection.seekTo(target)
        positionMs = target
        onPositionUpdate?.invoke(target)
    }

    fun togglePlay() {
        when {
            isGuest -> playerConnection.toggleMute()
            isCasting -> if (isPlaying) castHandler?.pause() else castHandler?.play()
            playbackState == Player.STATE_ENDED -> {
                playerConnection.player.seekTo(0, 0)
                playerConnection.player.playWhenReady = true
            }
            else -> playerConnection.togglePlayPause()
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    val clockText = buildString {
                        append(if (preciseClock) formatClockPrecise(displayedPos) else formatClockShort(displayedPos))
                        if (durationMs > 0L) {
                            append(" / ")
                            append(formatClockShort(durationMs))
                        }
                    }
                    Text(
                        text = clockText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!isGuest) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .tapBounce()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { seekBy(-seekStepMs) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = "-${stepSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    FilledIconButton(
                        onClick = ::togglePlay,
                        modifier = Modifier
                            .tapBounce()
                            .size(40.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                            contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (!isGuest) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .tapBounce()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { seekBy(seekStepMs) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = "+${stepSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    if (trailingAction != null) {
                        Spacer(Modifier.width(2.dp))
                        trailingAction(displayedPos)
                    }
                }
            }

            if (showScrubber && durationMs > 0L && !isGuest) {
                Spacer(Modifier.height(2.dp))
                ArcSlider(
                    value = displayedPos.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = { scrubbingPosition = it.toLong() },
                    onValueChangeFinished = {
                        scrubbingPosition?.let { target ->
                            playerConnection.seekTo(target)
                            positionMs = target
                            onPositionUpdate?.invoke(target)
                        }
                        scrubbingPosition = null
                    },
                    valueRange = 0f..durationMs.toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun formatClockShort(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
