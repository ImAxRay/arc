/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.BottomSheetState
import com.metrolist.music.ui.component.Lyrics
import kotlin.math.max

/** The player on a wide screen: cover or lyrics on the left, the controls' space on the right. */
@Composable
internal fun LandscapePlayer(
    state: BottomSheetState,
    showInlineLyrics: Boolean,
    mediaMetadata: State<MediaMetadata?>,
    progress: PlayerProgress,
    isListenTogetherGuest: Boolean,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val verticalPadding =
        max(
            WindowInsets.systemBars.getTop(density),
            WindowInsets.systemBars.getBottom(density),
        )
    val verticalPaddingDp = with(density) { verticalPadding.toDp() }
    val verticalWindowInsets = WindowInsets(left = 0.dp, top = verticalPaddingDp, right = 0.dp, bottom = verticalPaddingDp)

    Row(
        modifier =
            Modifier
                .windowInsetsPadding(
                    WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).add(verticalWindowInsets),
                ).padding(bottom = 24.dp)
                .fillMaxSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .nestedScroll(state.preUpPostDownNestedScrollConnection),
        ) {
            val sliderPositionProvider = remember(progress) { { progress.sliderPosition } }
            val isExpandedProvider = remember(state) { { state.isExpanded } }
            AnimatedContent(
                targetState = showInlineLyrics,
                label = "Lyrics",
                transitionSpec = { fadeIn() togetherWith fadeOut() },
            ) { showLyrics ->
                if (showLyrics) {
                    InlineLyricsView(
                        mediaMetadata = mediaMetadata.value,
                        showLyrics = showLyrics,
                        sliderPositionProvider = sliderPositionProvider,
                    )
                } else {
                    Thumbnail(
                        sliderPositionProvider = sliderPositionProvider,
                        modifier = Modifier.animateContentSize(),
                        isPlayerExpanded = isExpandedProvider,
                        isLandscape = true,
                        isListenTogetherGuest = isListenTogetherGuest,
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .weight(if (showInlineLyrics) 0.65f else 1f, false)
                    .animateContentSize()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
        ) {
            Spacer(Modifier.weight(1f))

            if (mediaMetadata.value != null) controls()

            Spacer(Modifier.weight(1f))
        }
    }
}
