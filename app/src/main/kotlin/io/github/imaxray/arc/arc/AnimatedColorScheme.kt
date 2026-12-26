package io.github.imaxray.arc.arc

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

private const val THEME_FADE_MS = 500

private val labels =
    listOf(
        "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "inversePrimary",
        "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
        "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer",
        "background", "onBackground", "surface", "onSurface", "surfaceVariant", "onSurfaceVariant", "surfaceTint",
        "outline", "outlineVariant",
        "surfaceContainerLowest", "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest",
    )

private fun ColorScheme.slots() =
    listOf(
        primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary,
        secondary, onSecondary, secondaryContainer, onSecondaryContainer,
        tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
        background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, surfaceTint,
        outline, outlineVariant,
        surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest,
    )

private fun ColorScheme.withSlots(c: List<Color>) =
    copy(
        primary = c[0], onPrimary = c[1], primaryContainer = c[2], onPrimaryContainer = c[3], inversePrimary = c[4],
        secondary = c[5], onSecondary = c[6], secondaryContainer = c[7], onSecondaryContainer = c[8],
        tertiary = c[9], onTertiary = c[10], tertiaryContainer = c[11], onTertiaryContainer = c[12],
        background = c[13], onBackground = c[14], surface = c[15], onSurface = c[16], surfaceVariant = c[17],
        onSurfaceVariant = c[18], surfaceTint = c[19], outline = c[20], outlineVariant = c[21],
        surfaceContainerLowest = c[22], surfaceContainerLow = c[23], surfaceContainer = c[24],
        surfaceContainerHigh = c[25], surfaceContainerHighest = c[26],
    )

@Composable
private fun Color.animated(label: String, fade: Boolean): Color {
    val color by animateColorAsState(this, if (fade) tween(THEME_FADE_MS) else snap(), label = label)
    return color
}

/**
 * The theme follows the playing song's cover, which changes every color on screen at once. Fading
 * between schemes makes that, and the jump from the default colors at startup, gentle instead of a flash.
 * Every frame of a fade recomposes the whole app, so without [fade] (the full player covers the app) it switches at once.
 * The same scheme object is handed out until a colour really changes: a new one, even with equal colours, recomposes
 * everything that reads the theme.
 */
@Composable
fun ColorScheme.animated(fade: Boolean = true): ColorScheme {
    // always the same animations, so opening the player doesn't tear 27 of them down and build them again
    val targets = slots()
    val animatedColors = targets.mapIndexed { i, color -> color.animated(labels[i], fade) }
    // a snap still lands a frame late, which would hand out a half-new scheme first and recompose everything twice
    val colors = if (fade) animatedColors else targets
    val held = remember { arrayOfNulls<Pair<List<Color>, ColorScheme>>(1) }
    // by value: the system's own dynamic scheme is a new object on every call
    val key = colors + listOf(error, onError, errorContainer, onErrorContainer, inverseSurface, inverseOnSurface, scrim, surfaceBright, surfaceDim)
    held[0]?.takeIf { it.first == key }?.let { return it.second }
    return withSlots(colors).also { held[0] = key to it }
}
