/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.theme

import io.github.imaxray.arc.arc.ArcPalette
import io.github.imaxray.arc.arc.animated
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.materialkolor.score.Score

val DefaultThemeColor = Color(0xFFED5564)

/** The seed the app's theme was built from, so the player can build the dark version of the same theme. */
val LocalThemeColor = staticCompositionLocalOf { DefaultThemeColor }

@Composable
fun MetrolistTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    themeColor: Color = DefaultThemeColor,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // Determine if system dynamic colors should be used (Android S+ and default theme color)
    val useSystemDynamicColor = (themeColor == DefaultThemeColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)

    // Select the appropriate color scheme generation method
    val baseColorScheme = if (useSystemDynamicColor) {
        // Use standard Material 3 dynamic color functions for system wallpaper colors
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        // Use materialKolor only when a specific seed color is provided
        val seed = if (themeColor == DefaultThemeColor) ArcPalette.Signal else themeColor
        rememberDynamicColorScheme(
            seedColor = seed,
            isDark = darkTheme,
            specVersion = ColorSpec.SpecVersion.SPEC_2025,
            style = if (seed == MonochromeThemeColor) PaletteStyle.Monochrome else PaletteStyle.TonalSpot
        )
    }

    // Dark surfaces stay on calm neutral Arc Ink (#121316) / Chalk (#F3F2EE) so album art supplies the color.
    // The player and the widget bring their own coverGround.
    val colorScheme = remember(baseColorScheme, pureBlack, darkTheme, themeColor) {
        when {
            darkTheme && pureBlack -> baseColorScheme.arcInkSurfaces(themeColor).pureBlack(true)
            darkTheme -> baseColorScheme.arcInkSurfaces(themeColor)
            else -> baseColorScheme
        }
    }

    // Use standard MaterialTheme instead of MaterialExpressiveTheme
    MaterialTheme(colorScheme = colorScheme.animated(fade = !io.github.imaxray.arc.arc.ArcLineSignals.playerExpanded)) {
        CompositionLocalProvider(LocalThemeColor provides themeColor, content = content)
    }
}

/** The seed for a cover with no colour to speak of; the theme then goes greyscale to match it. */
val MonochromeThemeColor = Color(0xFF7F7F7F)

fun Bitmap.extractThemeColor(): Color {
    val ranked =
        Palette.from(this)
            .maximumColorCount(8)
            .generate()
            .rankedColors(1, NO_THEME_COLOR)
            .first()
    // Scoring drops colourless swatches, so a black and white cover would fall back to the default red, which also means "follow the wallpaper".
    return if (ranked == NO_THEME_COLOR) MonochromeThemeColor else Color(ranked)
}

private const val NO_THEME_COLOR = 0

internal fun Palette.rankedColors(
    desiredColorCount: Int,
    fallbackColor: Int,
): List<Int> = Score.score(
    swatches.associate { it.rgb to it.population },
    desiredColorCount,
    fallbackColor,
    true,
)

private fun ColorScheme.arcInkSurfaces(seed: Color): ColorScheme =
    copy(
        primary = if (seed == ArcPalette.Signal) ArcPalette.Signal else primary,
        onPrimary = if (seed == ArcPalette.Signal) ArcPalette.Ink else onPrimary,
        background = ArcPalette.Ink,
        onBackground = ArcPalette.Chalk,
        surface = ArcPalette.Ink,
        onSurface = ArcPalette.Chalk,
        surfaceVariant = ArcPalette.InkElevated,
        onSurfaceVariant = ArcPalette.ChalkMuted,
        surfaceDim = Color(0xFF0E0F12),
        surfaceBright = ArcPalette.InkHighest,
        surfaceContainerLowest = Color(0xFF0E0F12),
        surfaceContainerLow = Color(0xFF15161A),
        surfaceContainer = ArcPalette.InkSurface,
        surfaceContainerHigh = ArcPalette.InkElevated,
        surfaceContainerHighest = ArcPalette.InkHighest,
        outline = ArcPalette.InkOutline,
        outlineVariant = Color(0xFF23262F),
    )

fun ColorScheme.pureBlack(apply: Boolean) =
    if (apply) copy(
        surface = Color.Black,
        background = Color.Black
    ) else this

val ColorSaver = object : Saver<Color, Int> {
    override fun restore(value: Int): Color = Color(value)
    override fun SaverScope.save(value: Color): Int = value.toArgb()
}
