package io.github.imaxray.arc.playback

enum class PlaybackSource { ADDONS, DOWNLOADS, YOUTUBE }

object SourceOrder {
    /**
     * Where a song plays from. Downloads sits in the add-on list: the first [downloadsAt] add-ons are asked before a
     * downloaded song's file is used, every add-on before YouTube. YouTube is always last, since it shares the
     * download's cache key. Offline, add-ons are not asked, only their already cached audio is used.
     * [addonMatches] gets how many add-ons from the top it may ask (null: all) and is only called when needed.
     */
    fun pick(
        strictOnly: Boolean,
        downloaded: Boolean,
        downloadsAt: Int,
        addonCached: Boolean,
        online: Boolean,
        addonMatches: (limit: Int?) -> Boolean,
    ): PlaybackSource =
        when {
            strictOnly -> PlaybackSource.ADDONS
            downloaded -> if (downloadsAt > 0 && online && addonMatches(downloadsAt)) PlaybackSource.ADDONS else PlaybackSource.DOWNLOADS
            addonCached || (online && addonMatches(null)) -> PlaybackSource.ADDONS
            else -> PlaybackSource.YOUTUBE
        }
}
