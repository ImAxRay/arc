package io.github.imaxray.arc.arc

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import io.github.imaxray.arc.R

val CapsuleSize = 44.dp
val CapsuleGap = 8.dp
val TopBarEndPadding = 12.dp
val TopBarTopPadding = 4.dp

class CapsuleButton(
    @DrawableRes val icon: Int? = null,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val tint: Color? = null,
    val iconModifier: Modifier = Modifier,
    val content: (@Composable () -> Unit)? = null,
    val hint: (@Composable BoxScope.() -> Unit)? = null,
    /** False for a button whose action buzzes on its own, such as the heart, so a finger just landing on it doesn't. */
    val tickOnPress: Boolean = true,
)

/**
 * The app's button style: a row of bare icons, the active one marked with a dot beneath it.
 * Hit areas next to each other touch, with the icon spacing unchanged.
 */
@Composable
fun CapsuleRow(
    buttons: List<CapsuleButton>,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = CapsuleSize,
    touchHeight: Dp = size + 8.dp,
    /** One dot for the row that slides to the active button (tabs), instead of a dot under each active one. */
    slidingDot: Boolean = false,
) {
    val halfGap = CapsuleGap / 2
    Box(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            buttons.forEachIndexed { index, button ->
                val isFirst = index == 0
                val isLast = index == buttons.lastIndex
                val extraStart = if (isFirst) 0.dp else halfGap
                val extraEnd = if (isLast) 0.dp else halfGap
                CapsulePiece(
                    button = button,
                    color = color,
                    sizing = Modifier.size(width = size + extraStart + extraEnd, height = touchHeight),
                    contentPaddingStart = extraStart,
                    contentPaddingEnd = extraEnd,
                    showDot = !slidingDot,
                    highlightWidth = size + CapsuleGap,
                )
            }
        }
        val active = buttons.indexOfFirst { it.active }
        if (slidingDot && active >= 0) {
            val still = rememberVisualsStill()
            val at = remember { Animatable(active.toFloat()) }
            LaunchedEffect(active, still) { if (still) at.snapTo(active.toFloat()) else at.animateTo(active.toFloat(), ArcMotion.snappy()) }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(((size + CapsuleGap) * at.value + size / 2 - 2.dp).roundToPx(), 0) }
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .background(color, CircleShape),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CapsulePiece(
    button: CapsuleButton,
    color: Color,
    sizing: Modifier,
    contentPaddingStart: Dp = 0.dp,
    contentPaddingEnd: Dp = 0.dp,
    showDot: Boolean = true,
    highlightWidth: Dp,
) {
    val tint = button.tint ?: if (button.active) color else color.copy(alpha = 0.6f)
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .tapBounce(tick = button.tickOnPress)
                .then(sizing)
                .alpha(if (button.enabled) 1f else 0.35f)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = button.enabled,
                    onClick = button.onClick,
                    onLongClick =
                        button.onLongClick?.let { hold ->
                            {
                                hold()
                            }
                        },
                )
                .padding(start = contentPaddingStart, end = contentPaddingEnd),
    ) {
        // Every button's press highlight has one size and sits centred on its icon, though the end buttons' hit areas are narrower.
        Box(
            Modifier
                .fillMaxHeight()
                .requiredWidth(highlightWidth)
                .clip(RoundedCornerShape(14.dp))
                .indication(interaction, LocalIndication.current),
        )
        val custom = button.content
        when {
            custom != null -> custom()
            button.icon != null -> Icon(painterResource(button.icon), null, tint = tint, modifier = button.iconModifier.size(24.dp))
        }
        button.hint?.invoke(this)
        if (button.active && showDot) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .background(color, CircleShape),
            )
        }
    }
}

val ArcPanelLeftKey = androidx.datastore.preferences.core.booleanPreferencesKey("arcPanelLeft")

/** [ArcPanelLeftKey] without a preference read in every list row: the controls, sliders and floating buttons sit on the start side. */
val LocalPanelLeft = androidx.compose.runtime.compositionLocalOf { false }

/** The menu, lyrics, repeat and shuffle, in the same order in every player layout, with shuffle nearest the corner controls. */
fun playerExtras(
    shuffled: Boolean,
    repeatMode: Int,
    lyricsOpen: Boolean,
    canControl: Boolean,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onRepeatHold: (() -> Unit)? = null,
    abLoopActive: Boolean = false,
    onLyrics: () -> Unit,
    onLyricsMenu: () -> Unit,
    onMenu: () -> Unit,
    outputIcon: Int,
    onOutput: () -> Unit,
): List<CapsuleButton> =
    listOf(
        CapsuleButton(R.drawable.more_vert, onMenu),
        CapsuleButton(outputIcon, onOutput),
        CapsuleButton(R.drawable.lyrics, onLyrics, onLongClick = onLyricsMenu, active = lyricsOpen, hint = {
                LyricsHoldHint()
                BundledLyricsHint(lyricsOpen, onLyrics)
            },
        ),
        CapsuleButton(
            if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat,
            onRepeat,
            onLongClick = onRepeatHold,
            active = repeatMode != Player.REPEAT_MODE_OFF || abLoopActive,
            enabled = canControl,
        ),
        CapsuleButton(R.drawable.shuffle, onShuffle, active = shuffled, enabled = canControl),
    )
