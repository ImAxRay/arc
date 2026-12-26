package io.github.imaxray.arc.arc

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey

/** How the player lays itself out, picked from its window alone, so tablets, foldables and split screen share it. */
enum class PlayerShape {
    /** A phone held upright: the cover or record above or behind the controls. */
    TALL,

    /** Nearly as wide as tall, or wider: the cover or record on one half, everything else on the other. */
    SIDE_BY_SIDE,

    /** Split screen and other stubby windows: the small corner controls, so the cover keeps some room. */
    SHORT,
}

internal fun playerShape(width: Dp, height: Dp): PlayerShape =
    when {
        width >= height * 0.8f && width >= 560.dp -> PlayerShape.SIDE_BY_SIDE
        height < width * 1.5f -> PlayerShape.SHORT
        else -> PlayerShape.TALL
    }

/** How wide the player docked beside browsing is, or 0 where there is no room for both. */
internal fun playerDockWidth(width: Dp, height: Dp): Dp =
    if (width >= 840.dp && height >= 560.dp && width > height) (width * 0.36f).coerceIn(340.dp, 460.dp) else 0.dp

/** Pulling the finger away from the docked player's line slows it down, for finding an exact spot. */
internal fun scrubSpeed(away: Dp): Float =
    when {
        away < 80.dp -> 1f
        away < 180.dp -> 0.5f
        away < 300.dp -> 0.25f
        else -> 0.1f
    }

/** On (the default), wide windows keep the player open beside whatever is being browsed, in place of the mini player. */
val ArcPlayerDockKey = booleanPreferencesKey("arcPlayerDock")

/**
 * Tablets sit further from the eyes than phones, so the player's text and buttons grow on them. Each half of an open
 * foldable is only as wide as a phone, so there they stay as they are.
 */
internal fun playerScale(width: Dp, height: Dp): Float {
    val room = if (playerShape(width, height) == PlayerShape.SIDE_BY_SIDE) width / 2 else width
    return if (room >= 560.dp && height >= 600.dp) 1.25f else 1f
}

@Composable
internal fun ScaledForTablets(scale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val scaled = remember(density, scale) { Density(density.density * scale, density.fontScale) }
    CompositionLocalProvider(LocalDensity provides scaled, content = content)
}
