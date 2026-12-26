package io.github.imaxray.arc.arc

import io.github.imaxray.arc.arc.snippet.ArcSnippetKeepKey
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import io.github.imaxray.arc.R
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.net.toUri
import io.github.imaxray.arc.BuildConfig
import io.github.imaxray.arc.LocalChangelogState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.imaxray.arc.constants.AudioNormalizationKey
import io.github.imaxray.arc.constants.AudioQualityDownloadKey
import io.github.imaxray.arc.constants.AudioQualityKey
import io.github.imaxray.arc.constants.AudioQualityMobileKey
import io.github.imaxray.arc.constants.CrossfadeDurationKey
import io.github.imaxray.arc.constants.CrossfadeEnabledKey
import io.github.imaxray.arc.constants.CrossfadeKeepAlbumsGaplessKey
import io.github.imaxray.arc.constants.ArcUsbBitPerfectKey
import io.github.imaxray.arc.constants.ArcWidgetSmallProgressKey
import io.github.imaxray.arc.constants.ArcWidgetStyleKey
import io.github.imaxray.arc.constants.DarkModeKey
import io.github.imaxray.arc.constants.HistoryDuration
import io.github.imaxray.arc.constants.KeepScreenOn
import io.github.imaxray.arc.constants.PauseOnMute
import io.github.imaxray.arc.constants.ResumeOnBluetoothConnectKey
import io.github.imaxray.arc.constants.SkipSilenceKey
import io.github.imaxray.arc.constants.StopMusicOnTaskClearKey
import io.github.imaxray.arc.constants.VarispeedKey
import io.github.imaxray.arc.constants.AddToPlaylistPositionKey
import io.github.imaxray.arc.constants.AiProviderKey
import io.github.imaxray.arc.constants.AiSystemPromptKey
import io.github.imaxray.arc.constants.AndroidAutoSectionsOrderKey
import io.github.imaxray.arc.constants.AndroidAutoTargetPlaylistKey
import io.github.imaxray.arc.constants.AndroidAutoYouTubePlaylistsKey
import io.github.imaxray.arc.constants.ArcRepeatOnePersistsKey
import io.github.imaxray.arc.constants.AutoDownloadOnLikeKey
import io.github.imaxray.arc.constants.AutoLoadMoreKey
import io.github.imaxray.arc.constants.AutoRadioQueueKey
import io.github.imaxray.arc.constants.AutoSkipNextOnErrorKey
import io.github.imaxray.arc.constants.CheckForUpdatesKey
import io.github.imaxray.arc.constants.ContentCountryKey
import io.github.imaxray.arc.constants.ContentLanguageKey
import io.github.imaxray.arc.constants.DeeplApiKey
import io.github.imaxray.arc.constants.DeeplFormalityKey
import io.github.imaxray.arc.constants.DefaultOpenTabKey
import io.github.imaxray.arc.constants.DensityScaleKey
import io.github.imaxray.arc.constants.DisableScreenshotKey
import io.github.imaxray.arc.constants.DiscordActivityNameKey
import io.github.imaxray.arc.constants.DiscordActivityTypeKey
import io.github.imaxray.arc.constants.DiscordAdvancedModeKey
import io.github.imaxray.arc.constants.DiscordButton1EnabledKey
import io.github.imaxray.arc.constants.DiscordButton1LabelKey
import io.github.imaxray.arc.constants.DiscordButton1UrlKey
import io.github.imaxray.arc.constants.DiscordButton2EnabledKey
import io.github.imaxray.arc.constants.DiscordButton2LabelKey
import io.github.imaxray.arc.constants.DiscordButton2UrlKey
import io.github.imaxray.arc.constants.DiscordDetailsTemplateKey
import io.github.imaxray.arc.constants.DiscordStateTemplateKey
import io.github.imaxray.arc.constants.DiscordUserStatusKey
import io.github.imaxray.arc.constants.DynamicThemeKey
import io.github.imaxray.arc.constants.EnableBetterLyricsKey
import io.github.imaxray.arc.constants.EnableDiscordRPCKey
import io.github.imaxray.arc.constants.EnableDynamicIconKey
import io.github.imaxray.arc.constants.EnableGoogleCastKey
import io.github.imaxray.arc.constants.EnableHighRefreshRateKey
import io.github.imaxray.arc.constants.EnableKugouKey
import io.github.imaxray.arc.constants.EnableLastFMScrobblingKey
import io.github.imaxray.arc.constants.EnableLrcLibKey
import io.github.imaxray.arc.constants.EnableLastwaveKey
import io.github.imaxray.arc.constants.EnableLyricsPlus
import io.github.imaxray.arc.constants.EnablePaxsenixKey
import io.github.imaxray.arc.constants.EnableZemerKey
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HideYoutubeShortsKey
import io.github.imaxray.arc.constants.LastFMUseNowPlaying
import io.github.imaxray.arc.constants.LastFMUseSendLikes
import io.github.imaxray.arc.constants.ListenTogetherAutoApprovalKey
import io.github.imaxray.arc.constants.ListenTogetherAutoApproveSuggestionsKey
import io.github.imaxray.arc.constants.ListenTogetherInTopBarKey
import io.github.imaxray.arc.constants.ListenTogetherServerUrlKey
import io.github.imaxray.arc.constants.ListenTogetherSyncVolumeKey
import io.github.imaxray.arc.constants.ListenTogetherUsernameKey
import io.github.imaxray.arc.constants.LoudnessLevelKey
import io.github.imaxray.arc.constants.LyricsProviderOrderKey
import io.github.imaxray.arc.constants.LyricsRomanizeAsMainKey
import io.github.imaxray.arc.constants.LyricsRomanizeCyrillicByLineKey
import io.github.imaxray.arc.constants.LyricsRomanizeList
import io.github.imaxray.arc.constants.MaxImageCacheSizeKey
import io.github.imaxray.arc.constants.MaxSongCacheSizeKey
import io.github.imaxray.arc.constants.OpenRouterApiKey
import io.github.imaxray.arc.constants.OpenRouterBaseUrlKey
import io.github.imaxray.arc.constants.OpenRouterModelKey
import io.github.imaxray.arc.constants.PauseListenHistoryKey
import io.github.imaxray.arc.constants.PauseSearchHistoryKey
import io.github.imaxray.arc.constants.PersistentShuffleAcrossQueuesKey
import io.github.imaxray.arc.constants.PreventDuplicateTracksInQueueKey
import io.github.imaxray.arc.constants.ProxyEnabledKey
import io.github.imaxray.arc.constants.ProxyPasswordKey
import io.github.imaxray.arc.constants.ProxyTypeKey
import io.github.imaxray.arc.constants.ProxyUrlKey
import io.github.imaxray.arc.constants.ProxyUsernameKey
import io.github.imaxray.arc.constants.PureBlackKey
import io.github.imaxray.arc.constants.ScrobbleDelayPercentKey
import io.github.imaxray.arc.constants.ScrobbleDelaySecondsKey
import io.github.imaxray.arc.constants.ScrobbleMinSongDurationKey
import io.github.imaxray.arc.constants.SelectedThemeColorKey
import io.github.imaxray.arc.constants.ShowCachedPlaylistKey
import io.github.imaxray.arc.constants.ShowDownloadedPlaylistKey
import io.github.imaxray.arc.constants.ShowLikedPlaylistKey
import io.github.imaxray.arc.constants.ShowMostStatsPlaylistsKey
import io.github.imaxray.arc.constants.ShowTopPlaylistKey
import io.github.imaxray.arc.constants.ShowUploadedPlaylistKey
import io.github.imaxray.arc.constants.ShufflePlaylistFirstKey
import io.github.imaxray.arc.constants.SimilarContent
import io.github.imaxray.arc.constants.SkipSilenceInstantKey
import io.github.imaxray.arc.constants.SleepTimerCustomDaysKey
import io.github.imaxray.arc.constants.SleepTimerDayTimesKey
import io.github.imaxray.arc.constants.SleepTimerEnabledKey
import io.github.imaxray.arc.constants.SleepTimerEndTimeKey
import io.github.imaxray.arc.constants.SleepTimerFadeOutKey
import io.github.imaxray.arc.constants.SleepTimerRepeatKey
import io.github.imaxray.arc.constants.SleepTimerStartTimeKey
import io.github.imaxray.arc.constants.SleepTimerStopAfterCurrentSongKey
import io.github.imaxray.arc.constants.TopSize
import io.github.imaxray.arc.constants.TranslateLanguageKey
import io.github.imaxray.arc.constants.TranslateModeKey
import io.github.imaxray.arc.constants.UpdateNotificationsEnabledKey
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.rememberPreference

private enum class SettingsAction { SUPPORTED_LINKS, CHANGELOG }

/** [keywords]: other words people search for this row by, comma separated. [debug] rows also come up for "debug". */
private class SettingsEntry(
    val title: Int,
    val route: String,
    val section: Int,
    val keywords: Int? = null,
    val debug: Boolean = false,
    val visible: () -> Boolean = { true },
    val action: SettingsAction? = null,
)

private val ANDROID_12_OR_LATER: () -> Boolean = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
private val DISCORD_ENABLED: () -> Boolean = { BuildConfig.DISCORD_APP_ID != 0L }

internal fun openSupportedLinksSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
            "package:${context.packageName}".toUri(),
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.open_app_settings_error, Toast.LENGTH_LONG).show()
    }
}

private data class ResolvedSettingsEntry(
    val title: String,
    val section: String,
    val route: String,
    val keywords: List<String>,
    val action: SettingsAction?,
)

private val WHITESPACE = Regex("\\s+")

/** Every whitespace-separated word must match somewhere in the title, section name, or keywords. */
internal fun matchesSettingsQuery(query: String, title: String, section: String, keywords: List<String>): Boolean {
    val words = query.trim().split(WHITESPACE).filter { it.isNotEmpty() }
    if (words.isEmpty()) return false
    return words.all { word ->
        title.contains(word, ignoreCase = true) ||
            section.contains(word, ignoreCase = true) ||
            keywords.any { it.contains(word, ignoreCase = true) }
    }
}

/** Direct title matches rank ahead of section-only and keyword-only hits. */
internal fun settingsSearchRank(query: String, title: String): Int {
    val trimmed = query.trim()
    if (title.equals(trimmed, ignoreCase = true)) return 0
    if (title.contains(trimmed, ignoreCase = true)) return 1
    val words = trimmed.split(WHITESPACE).filter { it.isNotEmpty() }
    if (words.isNotEmpty() && words.all { title.contains(it, ignoreCase = true) }) return 2
    return 3
}

private val RecentSettingsKey = stringPreferencesKey("arcRecentSettings")
private const val RECENT_SETTINGS = 3
private const val RECENT_FOR_MS = 3L * 24 * 60 * 60 * 1000

/** Stored "key@millis" entries younger than three days, newest first; old keys-only entries have no time and drop out. */
internal fun freshRecent(stored: String, now: Long): List<Pair<String, Long>> =
    stored.split(',').mapNotNull { entry ->
        val time = entry.substringAfter('@', "").toLongOrNull() ?: return@mapNotNull null
        (entry.substringBefore('@') to time).takeIf { now - time < RECENT_FOR_MS }
    }

private val LOOKS = R.string.appearance

// Preference key → the row that changes it. Only these count as "recently changed"; the rest of the
// store also holds things like volume and the queue, which change all the time. One change can write
// several keys (a visual mode, an AI provider): the first one here is the one that counts.
private val TRACKED_SETTINGS: Map<String, Int> =
    mapOf(
        ArcVisualModeKey.name to R.string.arc_visual_mode,
        AudioQualityKey.name to R.string.arc_quality_wifi,
        AudioQualityMobileKey.name to R.string.arc_quality_mobile,
        AudioQualityDownloadKey.name to R.string.arc_quality_download,
        CrossfadeEnabledKey.name to R.string.crossfade,
        CrossfadeDurationKey.name to R.string.crossfade,
        CrossfadeKeepAlbumsGaplessKey.name to R.string.arc_crossfade_keep_albums_gapless,
        ArcUsbBitPerfectKey.name to R.string.arc_usb_bit_perfect,
        SkipSilenceKey.name to R.string.skip_silence,
        SkipSilenceInstantKey.name to R.string.skip_silence,
        ArcSkipOfftopicKey.name to R.string.arc_skip_offtopic,
        ArcMusicVideosKey.name to R.string.arc_music_videos,
        ArcVideoQualityWifiKey.name to R.string.arc_video_quality_wifi,
        ArcVideoQualityMobileKey.name to R.string.arc_video_quality_mobile,
        ArcRadioSongsOnlyKey.name to R.string.arc_radio_songs_only,
        ArcVideoButtonKey.name to R.string.arc_video_button,
        ArcSearchVideosKey.name to R.string.arc_search_videos,
        AudioNormalizationKey.name to R.string.arc_even_loudness,
        LoudnessLevelKey.name to R.string.arc_even_loudness,
        VarispeedKey.name to R.string.arc_varispeed,
        EnableGoogleCastKey.name to R.string.google_cast,
        StopMusicOnTaskClearKey.name to R.string.stop_music_on_task_clear,
        PauseOnMute.name to R.string.pause_music_when_media_is_muted,
        ResumeOnBluetoothConnectKey.name to R.string.resume_on_bluetooth_connect,
        KeepScreenOn.name to R.string.arc_keep_screen_on,
        PlayHoldActionKey.name to R.string.arc_hold_play,
        ArcSnippetKeepKey.name to R.string.arc_snippet_keep,
        ArcStartupSongKey.name to R.string.startup_song,
        AutoLoadMoreKey.name to R.string.arc_queue_keep_going,
        SimilarContent.name to R.string.arc_queue_keep_going,
        AutoRadioQueueKey.name to R.string.arc_queue_radio,
        AutoSkipNextOnErrorKey.name to R.string.arc_skip_unplayable,
        PersistentShuffleAcrossQueuesKey.name to R.string.arc_shuffle_keep,
        ShufflePlaylistFirstKey.name to R.string.arc_shuffle_playlist_first,
        ArcRepeatOnePersistsKey.name to R.string.arc_repeat_one_persists,
        PreventDuplicateTracksInQueueKey.name to R.string.arc_no_duplicates,
        SleepTimerEnabledKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerRepeatKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerStartTimeKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerEndTimeKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerCustomDaysKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerDayTimesKey.name to R.string.enable_automatic_sleeptimer,
        SleepTimerStopAfterCurrentSongKey.name to R.string.sleep_timer_stop_after_current_song_title,
        SleepTimerFadeOutKey.name to R.string.sleep_timer_fade_out_title,
        AndroidAutoSectionsOrderKey.name to R.string.arc_android_auto_tabs,
        AndroidAutoTargetPlaylistKey.name to R.string.android_auto_target_playlist,
        AndroidAutoYouTubePlaylistsKey.name to R.string.android_auto_youtube_playlists,
        DarkModeKey.name to R.string.theme_mode,
        PureBlackKey.name to R.string.theme_mode,
        DynamicThemeKey.name to R.string.color_palette,
        SelectedThemeColorKey.name to R.string.color_palette,
        DensityScaleKey.name to R.string.display_density,
        EnableDynamicIconKey.name to R.string.enable_dynamic_icon,
        ArcHomeWaterStyleKey.name to R.string.arc_home_water,
        ArcCornerStyleKey.name to R.string.arc_corner_style,
        ArcLiquidMotionKey.name to R.string.arc_liquid_motion,
        ArcPressGlowKey.name to R.string.arc_press_glow,
        ArcMotionCoversKey.name to R.string.arc_motion_covers,
        ArcMotionCoversMobileKey.name to R.string.arc_motion_covers_mobile,
        EnableHighRefreshRateKey.name to R.string.enable_high_refresh_rate,
        ArcCoverReflectionKey.name to R.string.arc_cover_reflection,
        ArcPlayerDockKey.name to R.string.arc_player_dock,
        ArcAudioDetailsKey.name to R.string.arc_audio_details,
        ArcWidgetStyleKey.name to R.string.arc_widget_style,
        ArcWidgetSmallProgressKey.name to R.string.arc_widget_small_progress,
        SpeedDialRowsKey.name to R.string.arc_speed_dial_rows,
        ArcTintedDialKey.name to R.string.arc_tinted_dial,
        ListenTogetherInTopBarKey.name to R.string.listen_together_in_top_bar,
        DefaultOpenTabKey.name to R.string.default_open_tab,
        ArcNewSwipeStackKey.name to R.string.arc_new_swipe_stack,
        SearchMicKey.name to R.string.arc_search_mic,
        AddToPlaylistPositionKey.name to R.string.arc_add_songs_to,
        ShowLikedPlaylistKey.name to R.string.auto_playlists,
        ShowDownloadedPlaylistKey.name to R.string.auto_playlists,
        ShowTopPlaylistKey.name to R.string.auto_playlists,
        ShowCachedPlaylistKey.name to R.string.auto_playlists,
        ShowUploadedPlaylistKey.name to R.string.auto_playlists,
        ShowMostStatsPlaylistsKey.name to R.string.auto_playlists,
        TopSize.name to R.string.top_length,
        LyricsProviderOrderKey.name to R.string.arc_lyrics_sources,
        EnableBetterLyricsKey.name to R.string.arc_lyrics_sources,
        EnableLastwaveKey.name to R.string.arc_lyrics_sources,
        EnableKugouKey.name to R.string.arc_lyrics_sources,
        EnableLrcLibKey.name to R.string.arc_lyrics_sources,
        EnableLyricsPlus.name to R.string.arc_lyrics_sources,
        EnablePaxsenixKey.name to R.string.arc_lyrics_sources,
        EnableZemerKey.name to R.string.arc_lyrics_sources,
        LyricsRomanizeList.name to R.string.romanize_languages,
        LyricsRomanizeAsMainKey.name to R.string.lyrics_romanize_as_main,
        LyricsRomanizeCyrillicByLineKey.name to R.string.line_by_line_option_title,
        AiProviderKey.name to R.string.ai_provider,
        OpenRouterApiKey.name to R.string.ai_api_key,
        DeeplApiKey.name to R.string.ai_api_key,
        OpenRouterBaseUrlKey.name to R.string.ai_base_url,
        OpenRouterModelKey.name to R.string.ai_model,
        DeeplFormalityKey.name to R.string.ai_deepl_formality,
        TranslateModeKey.name to R.string.ai_translation_mode,
        TranslateLanguageKey.name to R.string.ai_target_language,
        AiSystemPromptKey.name to R.string.ai_system_prompt,
        ContentLanguageKey.name to R.string.content_language,
        ContentCountryKey.name to R.string.content_country,
        HideExplicitKey.name to R.string.hide_explicit,
        HideVideoSongsKey.name to R.string.arc_videos,
        HideYoutubeShortsKey.name to R.string.arc_videos,
        ProxyEnabledKey.name to R.string.proxy,
        ProxyTypeKey.name to R.string.proxy,
        ProxyUrlKey.name to R.string.proxy,
        ProxyUsernameKey.name to R.string.proxy,
        ProxyPasswordKey.name to R.string.proxy,
        ArcAddonsOnKey.name to R.string.arc_addons_on,
        ArcAddonsOnlyKey.name to R.string.arc_addons_only,
        ArcAddonNotesKey.name to R.string.arc_addon_notes,
        ArcAddonHistoryKey.name to R.string.arc_addon_history,
        ArcDownloadsAtKey.name to R.string.arc_source_order,
        ArcUntitledOnKey.name to R.string.arc_untitled_switch,
        EnableDiscordRPCKey.name to R.string.enable_discord_rpc,
        DiscordAdvancedModeKey.name to R.string.discord_advanced_mode,
        DiscordActivityTypeKey.name to R.string.discord_activity_type,
        DiscordActivityNameKey.name to R.string.discord_activity_name,
        DiscordStateTemplateKey.name to R.string.discord_state,
        DiscordDetailsTemplateKey.name to R.string.discord_details,
        DiscordButton1EnabledKey.name to R.string.discord_enable_button_1,
        DiscordButton1LabelKey.name to R.string.discord_enable_button_1,
        DiscordButton1UrlKey.name to R.string.discord_enable_button_1,
        DiscordButton2EnabledKey.name to R.string.discord_enable_button_2,
        DiscordButton2LabelKey.name to R.string.discord_enable_button_2,
        DiscordButton2UrlKey.name to R.string.discord_enable_button_2,
        DiscordUserStatusKey.name to R.string.discord_status,
        EnableLastFMScrobblingKey.name to R.string.enable_scrobbling,
        LastFMUseNowPlaying.name to R.string.lastfm_now_playing,
        LastFMUseSendLikes.name to R.string.last_fm_send_likes,
        ScrobbleMinSongDurationKey.name to R.string.scrobble_min_track_duration,
        ScrobbleDelayPercentKey.name to R.string.scrobble_delay_percent,
        ScrobbleDelaySecondsKey.name to R.string.scrobble_delay_minutes,
        ListenTogetherUsernameKey.name to R.string.listen_together_username,
        ListenTogetherServerUrlKey.name to R.string.listen_together_server_url,
        ListenTogetherAutoApprovalKey.name to R.string.listen_together_auto_approval_joins,
        ListenTogetherAutoApproveSuggestionsKey.name to R.string.listen_together_auto_approval_suggestions,
        ListenTogetherSyncVolumeKey.name to R.string.listen_together_sync_volume,
        PauseListenHistoryKey.name to R.string.arc_save_listen_history,
        PauseSearchHistoryKey.name to R.string.arc_save_search_history,
        HistoryDuration.name to R.string.arc_history_duration,
        DisableScreenshotKey.name to R.string.disable_screenshot,
        ArcLearnUsageKey.name to R.string.arc_usage_learn,
        AutoDownloadOnLikeKey.name to R.string.arc_download_liked,
        MaxSongCacheSizeKey.name to R.string.arc_storage_song_cache,
        MaxImageCacheSizeKey.name to R.string.arc_storage_image_cache,
        CheckForUpdatesKey.name to R.string.check_for_updates,
        UpdateNotificationsEnabledKey.name to R.string.update_notifications,
    )

private val SETTINGS_BY_TITLE by lazy { SETTINGS_INDEX.associateBy { it.title } }

/** The page the row called [title] is on. */
internal fun settingsRoute(title: Int): String = SETTINGS_BY_TITLE.getValue(title).route

/**
 * Watches the preference store and remembers which tracked settings changed last, wherever they
 * were changed from, so the settings home can offer them first.
 */
suspend fun trackRecentSettings(context: Context) {
    var before: Map<String, Any>? = null
    context.dataStore.data.collect { prefs ->
        val now = prefs.asMap().mapKeys { it.key.name }
        val previous = before
        before = now
        if (previous == null) return@collect
        val changed = TRACKED_SETTINGS.keys.firstOrNull { previous[it] != now[it] } ?: return@collect
        context.dataStore.edit { store ->
            val now = System.currentTimeMillis()
            val recent = listOf(changed to now) + freshRecent(store[RecentSettingsKey].orEmpty(), now)
            store[RecentSettingsKey] = recent.distinctBy { TRACKED_SETTINGS[it.first] }.take(RECENT_SETTINGS).joinToString(",") { "${it.first}@${it.second}" }
        }
    }
}

/** The last few settings the user changed, at the top of the settings home. */
@Composable
fun RecentSettings(navController: NavController) {
    val recent by rememberPreference(RecentSettingsKey, "")
    val entries = remember(recent) { freshRecent(recent, System.currentTimeMillis()).mapNotNull { SETTINGS_BY_TITLE[TRACKED_SETTINGS[it.first]] } }
    if (entries.isEmpty()) return
    Text(
        stringResource(R.string.arc_recent_settings).uppercase(),
        style = ArcType.CapsLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
    )
    val context = LocalContext.current
    entries.forEach { entry ->
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        SettingsHighlight.pending = context.getString(entry.title)
                        navController.navigate(entry.route)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(stringResource(entry.title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(entry.section), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 12.dp))
}

/** Search box for the settings home screen. Returns true while a search is showing, so the normal list can hide. */
@Composable
fun ArcSettingsSearch(navController: NavController): Boolean {
    val context = LocalContext.current
    val showChangelog = LocalChangelogState.current
    var query by rememberSaveable { mutableStateOf("") }
    val entries = remember {
        SETTINGS_INDEX.filter { it.visible() }.map { entry ->
            val keywords = listOfNotNull(entry.keywords, R.string.arc_debug_keywords.takeIf { entry.debug })
                .flatMap { context.getString(it).split(',').map(String::trim) }
            ResolvedSettingsEntry(
                title = context.getString(entry.title),
                section = context.getString(entry.section),
                route = entry.route,
                keywords = keywords,
                action = entry.action,
            )
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(R.string.settings_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.search), null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) { Icon(painterResource(R.drawable.close), null) }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    )
    val trimmed = query.trim()
    if (trimmed.equals("aks", ignoreCase = true)) androidx.compose.runtime.LaunchedEffect(Unit) { SettingsBalloons.shots++ }
    if (trimmed.isEmpty()) return false
    entries
        .filter { matchesSettingsQuery(trimmed, it.title, it.section, it.keywords) }
        .sortedBy { settingsSearchRank(trimmed, it.title) }
        .forEach { entry ->
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (entry.action) {
                                SettingsAction.SUPPORTED_LINKS -> openSupportedLinksSettings(context)
                                SettingsAction.CHANGELOG -> showChangelog.value = true
                                null -> {
                                    SettingsHighlight.pending = entry.title
                                    navController.navigate(entry.route)
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                Text(entry.section, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    return true
}

// Built from the titles in ui/screens/settings. SettingsSearchIndexTest fails when a settings row is missing here.
private val SETTINGS_INDEX = listOf(
    SettingsEntry(R.string.ai_lyrics_translation, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_provider_help, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_translation_mode, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_api_key, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_base_url, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_model, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_system_prompt, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_provider, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_deepl_formality, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_target_language, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.ai_setup_guide, "settings/ai", R.string.ai_lyrics_translation),
    SettingsEntry(R.string.arc_settings_sound, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.android_auto_target_playlist, "settings/android_auto", R.string.android_auto),
    SettingsEntry(R.string.android_auto_youtube_playlists, "settings/android_auto", R.string.android_auto),
    SettingsEntry(R.string.android_auto, "settings/android_auto", R.string.android_auto),
    SettingsEntry(R.string.arc_android_auto_tabs, "settings/android_auto", R.string.android_auto),
    SettingsEntry(R.string.arc_android_auto_browsing, "settings/android_auto", R.string.android_auto),
    SettingsEntry(R.string.appearance, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.arc_search_mic, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_motion_covers, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_untitled, "settings/untitled", R.string.arc_settings_sources),
    SettingsEntry(R.string.arc_motion_covers_mobile, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_widget_style, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_widget_small_progress, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_reset_hints, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.enable_high_refresh_rate, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.enable_dynamic_icon, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.theme, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.default_open_tab, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.default_lib_chips, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.listen_together_in_top_bar, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.display_density, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.auto_playlists, "settings/library", R.string.arc_settings_library, R.string.arc_auto_playlists_keywords),
    SettingsEntry(R.string.backup_restore, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.action_backup, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.action_restore, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.arc_back_up, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.arc_import_playlists, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.arc_import_playlist_file, "settings/backup_restore", R.string.backup_restore, R.string.arc_import_playlist_file_keywords),
    SettingsEntry(R.string.arc_spotify_import, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.arc_spotify_export, "settings/backup_restore", R.string.backup_restore, R.string.arc_spotify_export_keywords),
    SettingsEntry(R.string.restore_confirm_title, "settings/backup_restore", R.string.backup_restore),
    SettingsEntry(R.string.arc_lyrics_sources, "settings/lyrics", R.string.lyrics, R.string.arc_lyrics_sources_keywords),
    SettingsEntry(R.string.top_length, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_new_swipe_stack, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.content_language, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.content_country, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.hide_explicit, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.arc_videos, "settings/region", R.string.arc_settings_region, R.string.arc_videos_keywords),
    SettingsEntry(R.string.arc_add_songs_to, "settings/library", R.string.arc_settings_library, R.string.arc_add_songs_to_keywords),
    SettingsEntry(R.string.lyrics_romanization, "settings/content/romanization", R.string.lyrics),
    SettingsEntry(R.string.arc_language, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.arc_filters, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.arc_network, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.playlists, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.proxy, "settings/region", R.string.arc_settings_region, R.string.arc_proxy_keywords),
    SettingsEntry(R.string.lyrics, "settings/lyrics", R.string.lyrics),
    SettingsEntry(R.string.crossfade, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_crossfade_keep_albums_gapless, "settings/sound", R.string.arc_settings_sound, R.string.arc_crossfade_keep_albums_gapless_keywords),
    SettingsEntry(R.string.arc_usb_bit_perfect, "settings/sound", R.string.arc_settings_sound, R.string.arc_usb_bit_perfect_keywords),
    SettingsEntry(R.string.skip_silence, "settings/sound", R.string.arc_settings_sound, R.string.arc_silence_keywords),
    SettingsEntry(R.string.arc_even_loudness, "settings/sound", R.string.arc_settings_sound, R.string.arc_even_loudness_keywords),
    SettingsEntry(R.string.arc_varispeed, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.google_cast, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.enable_automatic_sleeptimer, "settings/queue", R.string.arc_settings_queue, R.string.arc_sleep_auto_keywords),
    SettingsEntry(R.string.sleep_timer_stop_after_current_song_title, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.sleep_timer_fade_out_title, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.startup_song, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_hold_play, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_queue_keep_going, "settings/queue", R.string.arc_settings_queue, R.string.arc_queue_keep_going_keywords),
    SettingsEntry(R.string.arc_queue_radio, "settings/queue", R.string.arc_settings_queue, R.string.auto_radio_queue),
    SettingsEntry(R.string.arc_download_liked, "settings/storage", R.string.storage, R.string.auto_download_on_like),
    SettingsEntry(R.string.arc_shuffle_keep, "settings/queue", R.string.arc_settings_queue, R.string.arc_shuffle_keep_keywords),
    SettingsEntry(R.string.arc_shuffle_playlist_first, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_shuffle_repeat, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_repeat_one_persists, "settings/queue", R.string.arc_settings_queue, R.string.arc_repeat_one_keywords),
    SettingsEntry(R.string.arc_no_duplicates, "settings/queue", R.string.arc_settings_queue, R.string.prevent_duplicate_tracks_in_queue),
    SettingsEntry(R.string.arc_skip_unplayable, "settings/queue", R.string.arc_settings_queue, R.string.auto_skip_next_on_error),
    SettingsEntry(R.string.stop_music_on_task_clear, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.pause_music_when_media_is_muted, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.resume_on_bluetooth_connect, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_keep_screen_on, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_sound_quality, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_sound_between, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_sound_loudness, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_sound_controls, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.sleep_timer, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.queue, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_queue_starting, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_queue_ends, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_sound_while_playing, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.privacy, "settings/privacy", R.string.privacy),
    SettingsEntry(R.string.arc_save_listen_history, "settings/privacy", R.string.privacy, R.string.arc_save_history_keywords),
    SettingsEntry(R.string.arc_clear_history, "settings/privacy", R.string.privacy, R.string.arc_clear_history_keywords),
    SettingsEntry(R.string.arc_history_duration, "settings/privacy", R.string.privacy),
    SettingsEntry(R.string.arc_save_search_history, "settings/privacy", R.string.privacy, R.string.arc_save_history_keywords),
    SettingsEntry(R.string.disable_screenshot, "settings/privacy", R.string.privacy),
    SettingsEntry(R.string.arc_privacy_screen, "settings/privacy", R.string.privacy),
    SettingsEntry(R.string.arc_usage, "settings/privacy", R.string.privacy, R.string.arc_usage_keywords),
    SettingsEntry(R.string.arc_usage_learn, "settings/privacy", R.string.privacy, R.string.arc_usage_keywords),
    SettingsEntry(R.string.arc_usage_export, "settings/privacy", R.string.privacy, R.string.arc_usage_keywords, debug = true),
    SettingsEntry(R.string.arc_usage_forget, "settings/privacy", R.string.privacy, R.string.arc_usage_keywords),
    SettingsEntry(R.string.lyrics_romanize_as_main, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.line_by_line_option_title, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.lyrics_romanize_title, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.arc_romanize_what, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.arc_romanize_how, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.storage, "settings/storage", R.string.storage),
    SettingsEntry(R.string.downloaded_songs, "settings/storage", R.string.storage, R.string.clear_all_downloads),
    SettingsEntry(R.string.arc_storage_song_cache, "settings/storage", R.string.storage, R.string.arc_storage_cache_keywords),
    SettingsEntry(R.string.arc_storage_image_cache, "settings/storage", R.string.storage, R.string.arc_storage_cache_keywords),
    SettingsEntry(R.string.theme_colors, "settings/appearance/theme", R.string.appearance),
    SettingsEntry(R.string.theme_mode, "settings/appearance/theme", R.string.appearance, R.string.arc_theme_mode_keywords),
    SettingsEntry(R.string.color_palette, "settings/appearance/theme", R.string.appearance, R.string.arc_color_palette_keywords),
    SettingsEntry(R.string.default_links, "settings", R.string.arc_settings_app, R.string.arc_default_links_keywords, visible = ANDROID_12_OR_LATER, action = SettingsAction.SUPPORTED_LINKS),
    SettingsEntry(R.string.changelog, "settings", R.string.arc_settings_app, R.string.arc_changelog_keywords, action = SettingsAction.CHANGELOG),
    SettingsEntry(R.string.updater, "settings/updater", R.string.updater),
    SettingsEntry(R.string.check_for_updates, "settings/updater", R.string.updater),
    SettingsEntry(R.string.update_notifications, "settings/updater", R.string.updater),
    SettingsEntry(R.string.arc_updater_this_version, "settings/updater", R.string.updater),
    SettingsEntry(R.string.arc_updater_automatic, "settings/updater", R.string.updater),
    SettingsEntry(R.string.check_for_updates_button, "settings/updater", R.string.updater),
    SettingsEntry(R.string.discord_integration, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.enable_discord_rpc, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_advanced_mode, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_activity_type, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_activity_name, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_state, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_details, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_enable_button_1, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_enable_button_2, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_status, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.options, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_presence, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.discord_buttons, "settings/integrations/discord", R.string.discord_integration, visible = DISCORD_ENABLED),
    SettingsEntry(R.string.integrations, "settings/integrations", R.string.integrations),
    SettingsEntry(R.string.general, "settings/integrations", R.string.integrations),
    SettingsEntry(R.string.lastfm_integration, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.login, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.enable_scrobbling, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.lastfm_now_playing, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.last_fm_send_likes, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.scrobble_min_track_duration, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.scrobble_delay_percent, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.scrobble_delay_minutes, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.account, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.arc_scrobbling, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.arc_scrobble_counts, "settings/integrations/lastfm", R.string.lastfm_integration),
    SettingsEntry(R.string.listen_together_username, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_create_room, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_join_room, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_blocked_users, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_server_url, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_auto_approval_joins, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_auto_approval_suggestions, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_sync_volume, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_view_logs, "settings/integrations/listen_together", R.string.integrations, debug = true),
    SettingsEntry(R.string.listen_together, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_logs, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.listen_together_choose_server, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.settings, "settings/integrations/listen_together", R.string.integrations),
    SettingsEntry(R.string.arc_settings_look, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.arc_home_water, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_corner_style, "settings/appearance", LOOKS),
    SettingsEntry(R.string.arc_liquid_motion, "settings/appearance", LOOKS, R.string.arc_tilt_covers_keywords),
    SettingsEntry(R.string.arc_visual_mode, "settings/appearance", LOOKS, R.string.arc_visual_mode_keywords),
    SettingsEntry(R.string.arc_press_glow, "settings/appearance", LOOKS),
    SettingsEntry(R.string.home, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_speed_dial_rows, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_tinted_dial, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_cover_reflection, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.arc_player_dock, "settings/appearance", R.string.appearance),
    SettingsEntry(R.string.arc_audio_details, "settings/appearance", R.string.appearance, R.string.arc_audio_details_keywords, debug = true),
    SettingsEntry(R.string.arc_settings_library_search, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.equalizer, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_quality_wifi, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_quality_mobile, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_quality_download, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_snippet_keep, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_snippets, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_drive, "settings/drive", R.string.arc_settings_sources),
    SettingsEntry(R.string.arc_addons, "settings/addons", R.string.arc_settings_sources),
    SettingsEntry(R.string.arc_japanese_dictionary, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.romanize_languages, "settings/content/romanization", R.string.lyrics_romanization),
    SettingsEntry(R.string.arc_settings_library, "settings/library", R.string.arc_settings_library),
    SettingsEntry(R.string.arc_settings_queue, "settings/queue", R.string.arc_settings_queue),
    SettingsEntry(R.string.arc_settings_region, "settings/region", R.string.arc_settings_region),
    SettingsEntry(R.string.arc_skip_offtopic, "settings/sound", R.string.arc_settings_sound, R.string.arc_skip_offtopic_keywords),
    SettingsEntry(R.string.arc_music_videos, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_video_quality_wifi, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_video_quality_mobile, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_radio_songs_only, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_search_videos, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_video_button, "settings/sound", R.string.arc_settings_sound),
    SettingsEntry(R.string.arc_download_existing_liked, "settings/storage", R.string.storage),
    SettingsEntry(R.string.arc_addons_on, "settings/addons", R.string.arc_addons),
    SettingsEntry(R.string.arc_addons_only, "settings/addons", R.string.arc_addons, debug = true),
    SettingsEntry(R.string.arc_addon_notes, "settings/addons", R.string.arc_addons, debug = true),
    SettingsEntry(R.string.arc_addon_history, "settings/addons", R.string.arc_addons, debug = true),
    SettingsEntry(R.string.arc_addons_share, "settings/addons", R.string.arc_addons),
    SettingsEntry(R.string.arc_addons_import, "settings/addons", R.string.arc_addons),
    SettingsEntry(R.string.arc_source_order, "settings/addons", R.string.arc_addons, R.string.arc_source_order_keywords),
    SettingsEntry(R.string.arc_drive_pick, "settings/drive", R.string.arc_drive),
    SettingsEntry(R.string.arc_drive_pick_more, "settings/drive", R.string.arc_drive),
    SettingsEntry(R.string.arc_drive_whole_folders, "settings/drive", R.string.arc_drive, debug = true),
    SettingsEntry(R.string.arc_drive_sync, "settings/drive", R.string.arc_drive),
    SettingsEntry(R.string.arc_drive_sign_out, "settings/drive", R.string.arc_drive),
    SettingsEntry(R.string.arc_untitled_switch, "settings/untitled", R.string.arc_untitled),
    SettingsEntry(R.string.arc_untitled_sync, "settings/untitled", R.string.arc_untitled),
    SettingsEntry(R.string.arc_untitled_sign_in, "settings/untitled", R.string.arc_untitled),
    SettingsEntry(R.string.arc_untitled_sign_out, "settings/untitled", R.string.arc_untitled),
)

/** Typing the author's name into settings search sends up the lyrics' balloons. */
object SettingsBalloons {
    var shots by mutableStateOf(-1)
}
