package com.metrolist.music.arc

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.res.painterResource
import com.metrolist.music.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.music.ui.component.isRouteSelected
import com.metrolist.music.ui.screens.Screens

val CapsuleNavHeight = 48.dp

/** The app's navigation as a floating capsule on the thumb's side, under the mini player. */
@Composable
fun CapsuleNav(
    items: List<Screens>,
    currentRoute: String?,
    onItemClick: (Screens, Boolean) -> Unit,
    onSearchLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    navOnLeft: Boolean = false,
    library: LibraryHold? = null,
) {
    val colors = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val newSongs by NewSongs.entries.collectAsStateWithLifecycle()
    val unread = remember(newSongs) { NewSongs.dotted(newSongs) }
    CapsuleRow(
        buttons =
            items.map { screen ->
                val active = isRouteSelected(currentRoute, screen.route, items)
                val icon = if (active) screen.iconIdActive else screen.iconIdInactive
                CapsuleButton(
                    icon = icon,
                    onClick = { onItemClick(screen, active) },
                    onLongClick =
                        when {
                            screen == Screens.Search -> onSearchLongClick
                            screen == Screens.Library && library != null -> { { library.hold(scope, context, unread, towardRight = !navOnLeft) } }
                            else -> null
                        },
                    active = active,
                    content =
                        if (screen == Screens.Library && library != null) {
                            { LibraryIcon(icon, active, unread, library) }
                        } else if (screen == Screens.Search) {
                            {
                                androidx.compose.material3.Icon(
                                    painterResource(icon),
                                    null,
                                    tint = if (active) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(24.dp),
                                )
                                // the bubble is its own window, so it would sit over the search screen
                                if (!active && currentRoute?.startsWith("search") != true) SearchHoldHint(tailAtEnd = !navOnLeft)
                            }
                        } else {
                            null
                        },
                )
            },
        color = colors.onSurfaceVariant,
        size = CapsuleNavHeight,
        touchHeight = CapsuleNavHeight + 8.dp,
        modifier = modifier,
    )
}

/**
 * The whole bottom line under the mini player. The nav sits on the chosen side, and the empty side
 * is one wide zone that sends the panels over to it. Owning the full width also stops taps there
 * reaching the mini player's sheet underneath.
 */
@Composable
fun CapsuleNavBar(
    items: List<Screens>,
    currentRoute: String?,
    onItemClick: (Screens, Boolean) -> Unit,
    onSearchLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var onLeft by com.metrolist.music.utils.rememberPreference(ArcPanelLeftKey, false)
    val library = remember { LibraryHold() }
    val side = animatedPanelSide(onLeft)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(CapsuleNavHeight + 8.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.GestureThresholdActivate)
                    onLeft = !onLeft
                }.onGloballyPositioned { library.bar = it.positionInRoot() to it.size.width.toFloat() },
    ) {
        androidx.compose.material3.Icon(
            painterResource(if (onLeft) R.drawable.arrow_forward else R.drawable.arrow_back),
            null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.align(BiasAlignment(-1f + 2f * side, 0f)).padding(horizontal = 18.dp).size(18.dp),
        )
        CapsuleNav(
            items = items,
            currentRoute = currentRoute,
            onItemClick = onItemClick,
            onSearchLongClick = {
                ArcHints.searchHold = false
                onSearchLongClick()
            },
            navOnLeft = onLeft,
            library = library,
            modifier = Modifier.align(BiasAlignment(1f - 2f * side, 0f)),
        )
        FlungDot(library)
    }
}

/**
 * Holding the Library button counts every new song as seen. It spins and throws its dot at the screen's edge, where the
 * dot splashes; hold it five times in a row and it spins on by itself for a while.
 */
class LibraryHold {
    val spin = Animatable(0f)
    val fling = Animatable(1f)
    var bar = Offset.Zero to 0f
    var dot by mutableStateOf(Offset.Zero)
    var towardRight by mutableStateOf(true)
    private var holds = 0
    private var last = 0L

    fun hold(scope: CoroutineScope, context: Context, unread: Boolean, towardRight: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        holds = if (now - last < 4000) holds + 1 else 1
        last = now
        val big = holds >= 5
        if (big) holds = 0
        scope.launch {
            if (big) {
                spin.animateTo(spin.value + 360f * 4, tween(2200, easing = CubicBezierEasing(0.15f, 0.9f, 0.25f, 1f)))
            } else {
                spin.animateTo(spin.value + 360f, spring(dampingRatio = 0.5f, stiffness = 140f))
            }
        }
        if (!unread) return
        this.towardRight = towardRight
        scope.launch {
            fling.snapTo(0f)
            fling.animateTo(1f, tween(760, easing = LinearEasing))
        }
        scope.launch(Dispatchers.IO) { NewSongs.readAll(context) }
    }
}

@Composable
private fun LibraryIcon(icon: Int, active: Boolean, unread: Boolean, hold: LibraryHold) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(24.dp)) {
        androidx.compose.material3.Icon(
            painterResource(icon),
            null,
            tint = if (active) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = hold.spin.value },
        )
        if (unread && hold.fling.value >= 1f) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-2).dp)
                    .size(7.dp)
                    .background(colors.primary, CircleShape),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 3.dp, y = (-2).dp)
                .size(7.dp)
                .onGloballyPositioned { hold.dot = it.positionInRoot() },
        )
    }
}

/** The dot on its way from the Library button to the screen's edge, drawn over the whole nav line so nothing clips it. */
@Composable
private fun FlungDot(hold: LibraryHold) {
    val f = hold.fling.value
    if (f >= 1f) return
    val color = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val (origin, width) = hold.bar
        val r = 3.5.dp.toPx()
        val start = hold.dot - origin + Offset(r, r)
        val endX = if (hold.towardRight) width - r else r
        val travel = (f / 0.62f).coerceAtMost(1f)
        val eased = 1f - (1f - travel) * (1f - travel)
        val x = start.x + (endX - start.x) * eased
        val y = start.y - kotlin.math.sin(travel * Math.PI).toFloat() * 26.dp.toPx()
        if (f < 0.62f) {
            drawCircle(color, r, Offset(x, y))
        } else {
            val p = (f - 0.62f) / 0.38f
            val fade = 1f - p
            // squashed against the edge, then a ring and a few drops spreading from where it hit
            drawOval(color.copy(alpha = fade), topLeft = Offset(x - r * (1f - 0.5f * p), y - r * (1f + 1.4f * p)), size = Size(r * 2f * (1f - 0.5f * p), r * 2f * (1f + 1.4f * p)))
            drawCircle(color.copy(alpha = 0.7f * fade), r * (1f + 4f * p), Offset(x, y), style = Stroke(1.5.dp.toPx()))
            val back = if (hold.towardRight) -1f else 1f
            listOf(-0.9f, -0.3f, 0.4f, 1f).forEach { a ->
                val reach = 14.dp.toPx() * p * (1.2f - abs(a) * 0.3f)
                drawCircle(color.copy(alpha = fade), r * 0.45f, Offset(x + back * cos(a) * reach, y + sin(a) * reach))
            }
        }
    }
}
