package io.github.imaxray.arc.arc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Arc's brand palette.
 * Home & Library stay on calm Ink / Liquid surfaces so album art supplies the color;
 * coverGround is only for the player and the widget.
 */
object ArcPalette {
    val Signal = Color(0xFFFF5A26)
    val Ink = Color(0xFF121316)
    val InkSurface = Color(0xFF17191D)
    val InkElevated = Color(0xFF1E2026)
    val InkHighest = Color(0xFF262932)
    val InkOutline = Color(0xFF343844)
    val Chalk = Color(0xFFF3F2EE)
    val ChalkMuted = Color(0xFFA2A6B0)
    val Rec = Color(0xFFFF3B30)
}

/**
 * The type scale: six text styles.
 * System fonts only, so the app and its widgets look alike.
 */
object ArcType {
    /** Empty / no-song states, On-the-Go headers, VolumeKnob, Triage deck totals (56-64 sp). */
    val DisplayHero =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Light,
            fontSize = 60.sp,
            lineHeight = 60.sp,
            letterSpacing = (-0.03).em,
            fontFeatureSettings = "tnum",
        )

    /** ArcListHeader counts, widget counter, LengthFilter, NewSongs count (40-44 sp). */
    val SectionNumeral =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Light,
            fontSize = 42.sp,
            lineHeight = 44.sp,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum",
        )

    /** Home's greeting and the name at the top of a list page (30 sp). */
    val PageTitle =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            letterSpacing = (-0.015).em,
        )

    /** Now Playing title, widget title, sheet headers (18-20 sp). */
    val Title =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 19.sp,
            lineHeight = 23.sp,
            letterSpacing = (-0.015).em,
        )

    /** List row titles (15 sp). */
    val RowTitle =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            letterSpacing = (-0.015).em,
        )

    /** Artist subtitles, lyrics, settings descriptions (13-14 sp). */
    val Body =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.em,
        )

    /** Single shared uppercase micro label across the whole app (replaces 10 scattered spacings). */
    val CapsLabel =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.12.em,
        )

    /** Timestamps, bitrate / FLAC, BPM, Studio takes & dB (monospace tabular numerals). */
    val Telemetry =
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.06.em,
            fontFeatureSettings = "tnum",
        )
}
