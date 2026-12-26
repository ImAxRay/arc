/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.LocalPanelLeft
import io.github.imaxray.arc.ui.utils.isScrollingUp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

@Composable
fun BoxScope.HideOnScrollFAB(
    visible: Boolean = true,
    lazyListState: LazyListState,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    onRecognitionClick: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible && lazyListState.isScrollingUp(),
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
        modifier =
        Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp)
        ) {
            if (onRecognitionClick != null) {
                SmallFloatingActionButton(
                    onClick = onRecognitionClick,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.mic),
                        contentDescription = stringResource(R.string.recognize_music),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            FloatingActionButton(
                onClick = onClick,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                )
            }
        }
    }
}

/**
 * Back to top: a circle in the bottom corner above the mini player, once a list is scrolled down. [raised] puts it
 * above a floating button in the same corner.
 */
@Composable
fun BoxScope.ScrollToTopButton(state: LazyListState, visible: Boolean = true, raised: Boolean = false) {
    val scrolledDown by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 3 } }
    ToTopCircle(visible && scrolledDown, raised) {
        // A long jump would take seconds to animate, so it lands near the top first.
        if (state.firstVisibleItemIndex > 12) state.scrollToItem(6)
        state.animateScrollToItem(0)
    }
}

@Composable
fun BoxScope.ScrollToTopButton(state: LazyGridState, visible: Boolean = true) {
    val scrolledDown by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 3 } }
    ToTopCircle(visible && scrolledDown, raised = false) {
        if (state.firstVisibleItemIndex > 24) state.scrollToItem(12)
        state.animateScrollToItem(0)
    }
}

@Composable
private fun BoxScope.ToTopCircle(visible: Boolean, raised: Boolean, toTop: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    val onLeft = LocalPanelLeft.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.6f),
        exit = fadeOut() + scaleOut(targetScale = 0.6f),
        modifier =
            Modifier
                .align(if (onLeft) Alignment.BottomStart else Alignment.BottomEnd)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                // the floating button it steps over stays on the end side
                .padding(horizontal = 12.dp)
                .padding(bottom = if (raised && !onLeft) 88.dp else 12.dp),
    ) {
        FilledIconButton(
            onClick = { scope.launch { toTop() } },
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_upward),
                contentDescription = stringResource(R.string.arc_scroll_to_top),
            )
        }
    }
}
