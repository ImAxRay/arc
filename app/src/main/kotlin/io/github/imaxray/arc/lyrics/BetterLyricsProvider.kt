/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.lyrics

import android.content.Context
import io.github.imaxray.arc.betterlyrics.BetterLyrics
import io.github.imaxray.arc.constants.EnableBetterLyricsKey
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.get

object BetterLyricsProvider : LyricsProvider {
    override val name = "BetterLyrics"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableBetterLyricsKey] ?: true

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = BetterLyrics.getLyrics(title, artist, duration, album)
}
