package io.github.imaxray.arc.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.DialGlyph
import io.github.imaxray.arc.arc.SearchMicKey
import io.github.imaxray.arc.arc.SpeedDialRowChoices
import io.github.imaxray.arc.arc.SpeedDialRowsKey
import io.github.imaxray.arc.arc.switchItem
import io.github.imaxray.arc.constants.ChipSortTypeKey
import io.github.imaxray.arc.constants.DefaultOpenTabKey
import io.github.imaxray.arc.constants.LibraryFilter
import io.github.imaxray.arc.constants.ListenTogetherInTopBarKey
import io.github.imaxray.arc.ui.component.EnumDialog
import io.github.imaxray.arc.ui.component.Material3SettingsGroup
import io.github.imaxray.arc.ui.component.Material3SettingsItem
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference

/** What Home shows and how the app opens, at the top of the Home and library page. */
@Composable
internal fun HomeSettings() {
    val (defaultOpenTab, onDefaultOpenTabChange) =
        rememberEnumPreference(
            DefaultOpenTabKey,
            defaultValue = NavigationTab.HOME,
        )

    val (speedDialRows, onSpeedDialRowsChange) = rememberPreference(SpeedDialRowsKey, defaultValue = 3)
    val (tintedDial, onTintedDialChange) = rememberPreference(io.github.imaxray.arc.arc.ArcTintedDialKey, defaultValue = false)
    val (swipeStack, onSwipeStackChange) = rememberPreference(io.github.imaxray.arc.arc.ArcNewSwipeStackKey, defaultValue = true)
    var showSpeedDialRowsDialog by rememberSaveable { mutableStateOf(false) }
    if (showSpeedDialRowsDialog) {
        EnumDialog(
            onDismiss = { showSpeedDialRowsDialog = false },
            onSelect = {
                onSpeedDialRowsChange(it)
                showSpeedDialRowsDialog = false
            },
            title = stringResource(R.string.arc_speed_dial_rows),
            current = speedDialRows,
            values = SpeedDialRowChoices,
            valueText = { pluralStringResource(R.plurals.arc_speed_dial_rows_value, it, it) },
        )
    }
    val (listenTogetherInTopBar, onListenTogetherInTopBarChange) =
        rememberPreference(
            ListenTogetherInTopBarKey,
            defaultValue = true,
        )

    var showDefaultOpenTabDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showDefaultOpenTabDialog) {
        EnumDialog(
            onDismiss = { showDefaultOpenTabDialog = false },
            onSelect = {
                onDefaultOpenTabChange(it)
                showDefaultOpenTabDialog = false
            },
            title = stringResource(R.string.default_open_tab),
            current = defaultOpenTab,
            values = NavigationTab.values().toList(),
            valueText = {
                when (it) {
                    NavigationTab.HOME -> stringResource(R.string.home)
                    NavigationTab.SEARCH -> stringResource(R.string.search)
                    NavigationTab.LIBRARY -> stringResource(R.string.filter_library)
                }
            },
        )
    }

    Material3SettingsGroup(
        title = stringResource(R.string.home),
        icon = R.drawable.home_outlined,
        items =
            listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.grid_view),
                    title = { Text(stringResource(R.string.arc_speed_dial_rows)) },
                    description = { Text(pluralStringResource(R.plurals.arc_speed_dial_rows_value, speedDialRows, speedDialRows)) },
                    trailingContent = { DialGlyph(speedDialRows) },
                    onClick = { showSpeedDialRowsDialog = true },
                ),
                switchItem(R.drawable.palette, R.string.arc_tinted_dial, R.string.arc_tinted_dial_desc, tintedDial, onTintedDialChange).copy(newId = "tinted_dial"),
                switchItem(R.drawable.group_outlined, R.string.listen_together_in_top_bar, R.string.listen_together_in_top_bar_desc, listenTogetherInTopBar, onListenTogetherInTopBarChange),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.nav_bar),
                    title = { Text(stringResource(R.string.default_open_tab)) },
                    description = {
                        Text(
                            when (defaultOpenTab) {
                                NavigationTab.HOME -> stringResource(R.string.home)
                                NavigationTab.SEARCH -> stringResource(R.string.search)
                                NavigationTab.LIBRARY -> stringResource(R.string.filter_library)
                            },
                        )
                    },
                    onClick = { showDefaultOpenTabDialog = true },
                ),
                switchItem(R.drawable.swipe, R.string.arc_new_swipe_stack, R.string.arc_new_swipe_stack_desc, swipeStack, onSwipeStackChange),
            ),
    )

    Spacer(modifier = Modifier.height(27.dp))
}

/** How Library opens and what the search bar shows. */
@Composable
internal fun LibrarySearchSettings() {
    val (defaultChip, onDefaultChipChange) =
        rememberEnumPreference(
            key = ChipSortTypeKey,
            defaultValue = LibraryFilter.LIBRARY,
        )

    val (searchMic, onSearchMicChange) = rememberPreference(SearchMicKey, defaultValue = true)
    var showDefaultChipDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showDefaultChipDialog) {
        EnumDialog(
            onDismiss = { showDefaultChipDialog = false },
            onSelect = {
                onDefaultChipChange(it)
                showDefaultChipDialog = false
            },
            title = stringResource(R.string.default_lib_chips),
            current = defaultChip,
            values = LibraryFilter.values().toList(),
            valueText = {
                when (it) {
                    LibraryFilter.SONGS -> stringResource(R.string.songs)
                    LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                    LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                    LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                    LibraryFilter.PODCASTS -> stringResource(R.string.filter_podcasts)
                    LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
                }
            },
        )
    }

    Material3SettingsGroup(
        title = stringResource(R.string.arc_settings_library_search),
        icon = R.drawable.library_music,
        items =
            listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.tab),
                    title = { Text(stringResource(R.string.default_lib_chips)) },
                    description = {
                        Text(
                            when (defaultChip) {
                                LibraryFilter.SONGS -> stringResource(R.string.songs)
                                LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                                LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                                LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                                LibraryFilter.PODCASTS -> stringResource(R.string.filter_podcasts)
                                LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
                            },
                        )
                    },
                    onClick = { showDefaultChipDialog = true },
                ),
                switchItem(R.drawable.arc_recognize, R.string.arc_search_mic, R.string.arc_search_mic_desc, searchMic, onSearchMicChange),
            ),
    )

    Spacer(modifier = Modifier.height(27.dp))
}
